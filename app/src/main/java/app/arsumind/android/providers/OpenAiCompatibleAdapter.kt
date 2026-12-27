package app.arsumind.android.providers

import java.util.Base64
import app.arsumind.android.core.network.ErrorNormalizer
import app.arsumind.android.core.network.SseParser
import app.arsumind.android.core.security.HostValidator
import app.arsumind.android.core.security.HostValidationResult
import app.arsumind.android.domain.ApiErrorKind
import app.arsumind.android.domain.ChatTurnMessage
import app.arsumind.android.domain.Constants
import app.arsumind.android.domain.CostEvidence
import app.arsumind.android.domain.CostStatus
import app.arsumind.android.domain.CredentialStatus
import app.arsumind.android.domain.MessageRole
import app.arsumind.android.domain.ModelCapabilities
import app.arsumind.android.domain.ModelCapabilityCategory
import app.arsumind.android.domain.NormalizedApiError
import app.arsumind.android.domain.ProviderType
import app.arsumind.android.domain.StreamEvent
import app.arsumind.android.domain.TokenUsage
import app.arsumind.android.domain.UsageSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * OpenAI-compatible adapter serving OpenRouter, Groq, NVIDIA NIM, DeepSeek, and Custom HTTPS.
 * Strictly enforces:
 * - No automatic redirects
 * - Never sends paid fallback arrays (OpenRouter `models`/`route` fallback lists prohibited)
 * - Per-provider conservative cost evidence classification
 * - Exact SSE chunk-boundary parsing & instant call cancellation
 */
class OpenAiCompatibleAdapter(
    private val client: OkHttpClient,
    private val allowTestHttp: Boolean = false
) : ProviderAdapter {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val activeCalls = ConcurrentHashMap<String, Call>()
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    override fun validateConfig(config: AdapterConfig): Result<String> {
        val url = config.baseUrl.ifBlank { config.providerType.defaultBaseUrl }.trimEnd('/')
        if (allowTestHttp && (url.startsWith("http://127.0.0.1") || url.startsWith("http://localhost"))) {
            return Result.success(url)
        }
        return when (val res = HostValidator.validateHttpsBaseUrl(url)) {
            is HostValidationResult.Valid -> Result.success(res.endpoint.normalizedBaseUrl)
            is HostValidationResult.Invalid -> Result.failure(IllegalArgumentException(res.reason))
        }
    }

    override suspend fun testAuth(config: AdapterConfig, apiKey: String): AuthTestResult = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            return@withContext AuthTestResult(
                status = CredentialStatus.REJECTED,
                error = NormalizedApiError(ApiErrorKind.UNAUTHORIZED_401, safeMessage = "API key cannot be empty.")
            )
        }
        val baseUrl = validateConfig(config).getOrElse {
            return@withContext AuthTestResult(
                status = CredentialStatus.REJECTED,
                error = NormalizedApiError(ApiErrorKind.INVALID_INPUT_400, safeMessage = it.message ?: "Invalid endpoint URL")
            )
        }
        val modelsRes = listModels(config.copy(baseUrl = baseUrl), trimmedKey)
        modelsRes.fold(
            onSuccess = { models ->
                // Note: OpenRouter /models is public so list success alone does NOT prove key validity!
                if (config.providerType == ProviderType.OPENROUTER) {
                    return@fold verifyOpenRouterKey(baseUrl, trimmedKey, models)
                }
                val note = if (config.providerType.isCustom) {
                    "Models listed (${models.size}). If this endpoint exposes a public /models list, run a chat turn to verify auth."
                } else {
                    "Models listed (${models.size}). Key accepted by /models endpoint."
                }
                val status = if (config.providerType.isCustom) {
                    CredentialStatus.LIST_LOADED_KEY_UNVERIFIED
                } else {
                    CredentialStatus.KEY_ACCEPTED
                }
                AuthTestResult(
                    status = status,
                    models = models,
                    note = note
                )
            },
            onFailure = { err ->
                val norm = (err as? ApiFailureException)?.error ?: ErrorNormalizer.fromException(err)
                AuthTestResult(status = statusForError(norm), error = norm)
            }
        )
    }

    private fun verifyOpenRouterKey(
        baseUrl: String,
        apiKey: String,
        models: List<DiscoveredModel>
    ): AuthTestResult {
        val req = Request.Builder()
            .url("$baseUrl/auth/key")
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", "application/json")
            .header("X-Title", "ARSU Mind")
            .get()
            .build()
        return try {
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    val keyInfoNote = parseOpenRouterKeyInfo(body)
                    AuthTestResult(
                        status = CredentialStatus.KEY_ACCEPTED,
                        models = models,
                        note = buildString {
                            append("Key accepted via OpenRouter /auth/key · ${models.size} models")
                            if (keyInfoNote.isNotBlank()) append(" · $keyInfoNote")
                        }
                    )
                } else {
                    val norm = ErrorNormalizer.fromHttpStatus(resp.code, body, resp.headers)
                    val note = when (resp.code) {
                        401 -> "Model list is public (${models.size}), but OpenRouter rejected this API key."
                        403 -> "Access denied by OpenRouter /auth/key."
                        429 -> "Rate limited by OpenRouter while verifying key."
                        in 500..599 -> "OpenRouter server error while verifying key (${resp.code})."
                        else -> "Model list loaded (${models.size}), key unverified (HTTP ${resp.code})."
                    }
                    AuthTestResult(
                        status = statusForError(norm, defaultForUnknown = CredentialStatus.LIST_LOADED_KEY_UNVERIFIED),
                        models = models,
                        error = norm,
                        note = note
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val norm = ErrorNormalizer.fromException(e)
            AuthTestResult(
                status = statusForError(norm, defaultForUnknown = CredentialStatus.LIST_LOADED_KEY_UNVERIFIED),
                models = models,
                error = norm,
                note = "Model list loaded (${models.size}), but /auth/key failed: ${norm.safeMessage}"
            )
        }
    }

    private fun parseOpenRouterKeyInfo(body: String): String {
        if (body.isBlank()) return ""
        return runCatching {
            val data = json.parseToJsonElement(body).jsonObject["data"]?.jsonObject ?: return ""
            val parts = mutableListOf<String>()
            data["is_free_tier"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()?.let { free ->
                parts.add(if (free) "free tier" else "paid tier enabled")
            }
            val remaining = data["limit_remaining"]?.jsonPrimitive?.doubleOrNull
            if (remaining != null) {
                parts.add("remaining: ${"%.4f".format(remaining)}")
            }
            parts.joinToString(", ")
        }.getOrDefault("")
    }

    private fun statusForError(
        norm: NormalizedApiError,
        defaultForUnknown: CredentialStatus = CredentialStatus.UNVERIFIED
    ): CredentialStatus = when (norm.kind) {
        ApiErrorKind.UNAUTHORIZED_401 -> CredentialStatus.REJECTED
        ApiErrorKind.FORBIDDEN_403 -> CredentialStatus.ACCESS_DENIED
        ApiErrorKind.RATE_LIMITED_429 -> CredentialStatus.RATE_LIMITED
        ApiErrorKind.OFFLINE, ApiErrorKind.TIMEOUT -> CredentialStatus.NETWORK_ERROR
        ApiErrorKind.SERVER_5XX -> CredentialStatus.SERVER_ERROR
        else -> defaultForUnknown
    }

    override suspend fun listModels(
        config: AdapterConfig,
        apiKey: String
    ): Result<List<DiscoveredModel>> = withContext(Dispatchers.IO) {
        val baseUrl = validateConfig(config).getOrElse { return@withContext Result.failure(it) }
        val reqBuilder = Request.Builder()
            .url("$baseUrl/models")
            .header("Authorization", "Bearer $apiKey")
            .get()

        HostValidator.sanitizeCustomHeaders(config.customHeaders).forEach { (k, v) ->
            reqBuilder.header(k, v)
        }

        try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        ApiFailureException(ErrorNormalizer.fromHttpStatus(resp.code, body, resp.headers))
                    )
                }
                val root = json.parseToJsonElement(body).jsonObject
                val data = root["data"]?.jsonArray ?: JsonArray(emptyList())
                val now = System.currentTimeMillis()
                val discovered = data.mapNotNull { elem ->
                    val obj = elem.jsonObject
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                    val caps = getCapabilities(config.providerType, id)
                    if (caps.isEmbeddingOnly) return@mapNotNull null

                    val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: id
                    val ctx = obj["context_length"]?.jsonPrimitive?.intOrNull
                        ?: obj["max_model_len"]?.jsonPrimitive?.intOrNull
                        ?: defaultContextLimit(config.providerType, id)

                    val pricingObj = obj["pricing"]?.jsonObject
                    val hint = pricingObj?.let { p ->
                        val extraKeys = listOf(
                            "image", "image_output", "image_token",
                            "audio", "audio_output", "input_audio_cache",
                            "request", "web_search", "internal_reasoning",
                            "input_cache_read", "input_cache_write", "input_cache_write_1h"
                        )
                        val promptP = p["prompt"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                            ?: p["prompt"]?.jsonPrimitive?.doubleOrNull
                        val completionP = p["completion"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                            ?: p["completion"]?.jsonPrimitive?.doubleOrNull
                        val extraVals = extraKeys.mapNotNull { k ->
                            val prim = p[k]?.jsonPrimitive
                            prim?.contentOrNull?.toDoubleOrNull() ?: prim?.doubleOrNull
                        }
                        val hasNegative = (promptP != null && promptP < 0.0) ||
                            (completionP != null && completionP < 0.0) ||
                            extraVals.any { it < 0.0 }
                        val hasExtras = extraVals.any { it > 0.0 }
                        CostHint(
                            promptPricePerToken = promptP,
                            completionPricePerToken = completionP,
                            imagePrice = p["image"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                                ?: p["image"]?.jsonPrimitive?.doubleOrNull,
                            requestPrice = p["request"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                                ?: p["request"]?.jsonPrimitive?.doubleOrNull,
                            hasPaidExtras = hasExtras,
                            hasNegativePrice = hasNegative,
                            source = "provider_models_api"
                        )
                    }
                    // Only check INPUT side of architecture.modality (e.g. "text+image->text"), NOT output side ("text->text+image")!
                    val modality = obj["architecture"]?.jsonObject?.get("modality")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val inputModality = modality.substringBefore("->")
                    val finalCaps = if (inputModality.contains("image", ignoreCase = true)) {
                        caps.copy(supportsVision = true)
                    } else {
                        caps
                    }

                    DiscoveredModel(
                        modelId = id,
                        displayName = name,
                        contextLimit = ctx,
                        capabilities = finalCaps,
                        costEvidence = classifyCost(
                            config = config,
                            modelId = id,
                            accountScope = config.providerId,
                            rawPricingHint = hint,
                            nowMillis = now
                        )
                    )
                }
                Result.success(discovered)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(ApiFailureException(ErrorNormalizer.fromException(e)))
        }
    }

    override fun getCapabilities(providerType: ProviderType, modelId: String): ModelCapabilities {
        val lower = modelId.lowercase()
        val categories = mutableSetOf<ModelCapabilityCategory>()
        val isEmbedding = lower.contains("embed") || lower.contains("bge-") || lower.contains("e5-") || lower.contains("nv-embed")
        val isRerank = lower.contains("rerank")
        val isModeration = lower.contains("moderation") || lower.contains("guard") || lower.contains("safety") || lower.contains("shieldgemma")
        val isStt = lower.contains("whisper") || lower.contains("asr") || lower.contains("parakeet") || lower.contains("stt")
        val isTts = lower.contains("tts") || lower.contains("fastpitch") || lower.contains("hifigan") || lower.contains("kokoro")
        val isImageGen = lower.contains("flux") || lower.contains("stable-diffusion") || lower.contains("sdxl") || lower.contains("dall-e") || lower.contains("imagen") || lower.contains("edify")
        val isOcr = lower.contains("ocr") || lower.contains("paddle") || lower.contains("got-") || lower.contains("trocr")
        val isVideo = lower.contains("video") || lower.contains("sora") || lower.contains("veo") || lower.contains("cosmos")
        val isAudio = lower.contains("audio") || lower.contains("lyria") || lower.contains("music")

        if (isEmbedding) categories.add(ModelCapabilityCategory.EMBEDDINGS)
        if (isRerank) categories.add(ModelCapabilityCategory.RERANKING)
        if (isModeration) categories.add(ModelCapabilityCategory.MODERATION)
        if (isStt) categories.add(ModelCapabilityCategory.SPEECH_TO_TEXT)
        if (isTts) categories.add(ModelCapabilityCategory.TEXT_TO_SPEECH)
        if (isImageGen) categories.add(ModelCapabilityCategory.IMAGE_GENERATION)
        if (isOcr) categories.add(ModelCapabilityCategory.OCR)
        if (isVideo) categories.add(ModelCapabilityCategory.VIDEO)
        if (isAudio) categories.add(ModelCapabilityCategory.AUDIO)

        val nonChatOnly = isEmbedding || isRerank || isModeration || isStt || isTts || isImageGen || isVideo
        val isVision = !nonChatOnly && (
            lower.contains("vision") ||
                lower.contains("-vl") ||
                lower.contains("_vl") ||
                lower.contains("vl-") ||
                lower.contains("vlm") ||
                lower.contains("llava") ||
                lower.contains("pixtral") ||
                lower.contains("neva") ||
                lower.contains("vila") ||
                lower.contains("llama-4-scout") ||
                lower.contains("llama-4-maverick") ||
                lower.contains("llama-3.2-11b-vision") ||
                lower.contains("llama-3.2-90b-vision") ||
                lower.contains("gemma-3") ||
                lower.contains("gemini") ||
                lower.contains("gpt-4o") ||
                lower.contains("gpt-4.1") ||
                lower.contains("qwen2.5-vl") ||
                lower.contains("qwen3-vl") ||
                lower.contains("paligemma")
            )
        val isReasoning = !nonChatOnly && (
            lower.contains("r1") ||
                lower.contains("reason") ||
                lower.contains("think") ||
                lower.contains("o1") ||
                lower.contains("o3") ||
                lower.contains("qwq") ||
                lower.contains("nemotron") ||
                lower.contains("magistral")
            )
        val isCoding = !nonChatOnly && (
            lower.contains("coder") ||
                lower.contains("code") ||
                lower.contains("codestral") ||
                lower.contains("starcoder") ||
                lower.contains("devstral") ||
                lower.contains("deepseek")
            )
        val isTranslation = !nonChatOnly && (lower.contains("translate") || lower.contains("nllb") || lower.contains("riva"))

        if (!nonChatOnly) {
            categories.add(ModelCapabilityCategory.CHAT)
            if (isVision) categories.add(ModelCapabilityCategory.VISION)
            if (isReasoning) categories.add(ModelCapabilityCategory.REASONING)
            if (isCoding) categories.add(ModelCapabilityCategory.CODING)
            if (isTranslation) categories.add(ModelCapabilityCategory.TRANSLATION)
        }
        if (categories.isEmpty()) categories.add(ModelCapabilityCategory.SPECIALIZED)

        val supportsTools = !nonChatOnly && (
            lower.contains("llama-3") || lower.contains("llama-4") ||
                lower.contains("gpt-") || lower.contains("mistral") ||
                lower.contains("qwen") || lower.contains("nemotron") ||
                lower.contains("gemini") || lower.contains("claude") ||
                lower.contains("deepseek")
            )

        return ModelCapabilities(
            supportsText = !nonChatOnly,
            supportsVision = isVision,
            supportsStreaming = !nonChatOnly,
            supportsSystemRole = true,
            isEmbeddingOnly = nonChatOnly,
            supportsReasoning = isReasoning,
            supportsCoding = isCoding,
            supportsStructuredOutput = !nonChatOnly,
            supportsToolCalling = supportsTools,
            categories = categories
        )
    }

    override fun classifyCost(
        config: AdapterConfig,
        modelId: String,
        accountScope: String,
        rawPricingHint: CostHint?,
        nowMillis: Long
    ): CostEvidence {
        val classification = when (config.providerType) {
            ProviderType.OPENROUTER -> {
                val isFreeSuffix = modelId.endsWith(":free") || modelId == "openrouter/free"
                val hasZeroPrices = rawPricingHint != null &&
                    rawPricingHint.promptPricePerToken == 0.0 &&
                    rawPricingHint.completionPricePerToken == 0.0
                val extraCharge = (rawPricingHint?.hasPaidExtras == true) ||
                    (rawPricingHint?.imagePrice ?: 0.0) > 0.0 ||
                    (rawPricingHint?.requestPrice ?: 0.0) > 0.0
                when {
                    rawPricingHint?.hasNegativePrice == true -> ProviderCostClassification(
                        CostStatus.UNKNOWN,
                        hardStopVerified = false,
                        hasPaidExtrasRisk = true,
                        notes = "Dynamic/variable pricing reported by OpenRouter (-1). Blocked under Strict Free."
                    )
                    extraCharge -> ProviderCostClassification(
                        CostStatus.PAID,
                        hardStopVerified = false,
                        hasPaidExtrasRisk = true,
                        notes = "OpenRouter reports non-zero extra feature charges (request/image/audio/search/reasoning/cache)."
                    )
                    hasZeroPrices -> ProviderCostClassification(
                        CostStatus.VERIFIED_FREE,
                        hardStopVerified = true,
                        hasPaidExtrasRisk = false,
                        notes = "Zero prompt, completion, and extra pricing reported by OpenRouter."
                    )
                    isFreeSuffix && rawPricingHint == null -> ProviderCostClassification(
                        CostStatus.VERIFIED_FREE,
                        hardStopVerified = true,
                        hasPaidExtrasRisk = false,
                        notes = "Explicit OpenRouter free ID/router. Downstream routing disclosure applies."
                    )
                    rawPricingHint != null && ((rawPricingHint.promptPricePerToken ?: 0.0) > 0.0 || (rawPricingHint.completionPricePerToken ?: 0.0) > 0.0) -> ProviderCostClassification(
                        CostStatus.PAID,
                        hardStopVerified = false,
                        hasPaidExtrasRisk = false,
                        notes = "OpenRouter reports paid token pricing."
                    )
                    else -> ProviderCostClassification(
                        CostStatus.UNKNOWN,
                        hardStopVerified = false,
                        hasPaidExtrasRisk = false,
                        notes = "Pricing evidence unavailable for OpenRouter model."
                    )
                }
            }

            ProviderType.NVIDIA_NIM -> ProviderCostClassification(
                status = CostStatus.LIMITED_FREE,
                hardStopVerified = false,
                hasPaidExtrasRisk = false,
                notes = "NVIDIA NIM developer quota is limited/rate-limited. Use 'Review Access' to approve for your account."
            )

            ProviderType.GROQ -> ProviderCostClassification(
                status = CostStatus.LIMITED_FREE,
                hardStopVerified = false,
                hasPaidExtrasRisk = false,
                notes = "Groq free developer tier enforces rate limits (429). Approve Limited Free access for your account."
            )

            ProviderType.CEREBRAS -> ProviderCostClassification(
                status = CostStatus.LIMITED_FREE,
                hardStopVerified = false,
                hasPaidExtrasRisk = false,
                notes = "Cerebras free tier has daily/RPM caps. Approve Limited Free access for your account."
            )

            ProviderType.MISTRAL -> ProviderCostClassification(
                status = CostStatus.LIMITED_FREE,
                hardStopVerified = false,
                hasPaidExtrasRisk = false,
                notes = "Mistral Experiment plan is rate-limited. Verify billing settings before enabling."
            )

            ProviderType.HUGGINGFACE -> ProviderCostClassification(
                status = CostStatus.LIMITED_FREE,
                hardStopVerified = false,
                hasPaidExtrasRisk = false,
                notes = "Hugging Face Router provides limited free monthly credits."
            )

            ProviderType.GITHUB_MODELS -> ProviderCostClassification(
                status = CostStatus.LIMITED_FREE,
                hardStopVerified = false,
                hasPaidExtrasRisk = false,
                notes = "GitHub Models offers rate-limited developer prototyping quota."
            )

            ProviderType.TOGETHER -> ProviderCostClassification(
                status = CostStatus.LIMITED_FREE,
                hardStopVerified = false,
                hasPaidExtrasRisk = false,
                notes = "Together AI provides limited trial/free models; verify billing on account."
            )

            ProviderType.OPENAI, ProviderType.ANTHROPIC -> ProviderCostClassification(
                status = CostStatus.PAID,
                hardStopVerified = false,
                hasPaidExtrasRisk = false,
                notes = "Pay-per-use API. Disabled by default under Strict Free Mode."
            )

            ProviderType.OLLAMA -> ProviderCostClassification(
                status = CostStatus.LOCAL,
                hardStopVerified = true,
                hasPaidExtrasRisk = false,
                notes = "Self-hosted local Ollama instance."
            )

            ProviderType.DEEPSEEK -> ProviderCostClassification(
                status = CostStatus.UNKNOWN,
                hardStopVerified = false,
                hasPaidExtrasRisk = false,
                notes = "No verified free route evidence; pricing approval required."
            )

            ProviderType.CUSTOM -> ProviderCostClassification(
                status = CostStatus.UNKNOWN,
                hardStopVerified = false,
                hasPaidExtrasRisk = false,
                notes = "Custom endpoint cost must be verified before allowing under Strict Free."
            )

            ProviderType.GEMINI -> ProviderCostClassification(
                status = CostStatus.UNKNOWN,
                hardStopVerified = false,
                hasPaidExtrasRisk = false,
                notes = "Use native GeminiAdapter for Gemini endpoints."
            )

            ProviderType.FAKE -> ProviderCostClassification(
                status = CostStatus.LOCAL,
                hardStopVerified = true,
                hasPaidExtrasRisk = false,
                notes = "Local demo only."
            )
        }

        return CostEvidence(
            id = "ev_${config.providerId}_${modelId.hashCode()}",
            providerId = config.providerId,
            modelId = modelId,
            accountScope = accountScope,
            route = config.baseUrl,
            source = rawPricingHint?.source ?: "adapter_policy_default",
            checkedAtMillis = nowMillis,
            expiresAtMillis = nowMillis + Constants.MAX_EVIDENCE_AGE_MS,
            status = classification.status,
            hardStopVerified = classification.hardStopVerified,
            hasPaidExtrasRisk = classification.hasPaidExtrasRisk,
            notes = classification.notes
        )
    }

    override fun streamChat(request: StreamChatRequest): Flow<StreamEvent> = callbackFlow {
        val callRef = AtomicReference<Call?>(null)
        val worker = launch(Dispatchers.IO) {
            try {
                val baseUrl = validateConfig(request.config).getOrElse {
                    trySend(StreamEvent.Failure(NormalizedApiError(ApiErrorKind.INVALID_INPUT_400, safeMessage = it.message ?: "Invalid URL")))
                    return@launch
                }

                val payload = buildChatPayload(request)
                val reqBuilder = Request.Builder()
                    .url("$baseUrl/chat/completions")
                    .header("Authorization", "Bearer ${request.apiKey}")
                    .header("Accept", "text/event-stream")
                    .header("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody(jsonMedia))

                if (request.config.providerType == ProviderType.OPENROUTER) {
                    reqBuilder.header("X-Title", "ARSU Mind")
                }
                HostValidator.sanitizeCustomHeaders(request.config.customHeaders).forEach { (k, v) ->
                    reqBuilder.header(k, v)
                }

                val call = client.newCall(reqBuilder.build())
                callRef.set(call)
                activeCalls[request.attemptId] = call
                val startedAt = System.currentTimeMillis()
                var firstTokenAt: Long? = null
                var finishReason = "stop"
                var sawDone = false
                var emittedFailure = false
                var emittedAnyContent = false
                var sawIncompleteEof = false
                val reasoningBuf = StringBuilder()

                call.execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val snippet = runCatching { resp.body?.string()?.take(2048) }.getOrNull()
                        emittedFailure = true
                        trySend(StreamEvent.Failure(ErrorNormalizer.fromHttpStatus(resp.code, snippet, resp.headers)))
                        return@use
                    }

                    val rateSnap = ErrorNormalizer.parseRateLimitHeaders(request.config.quotaGroup, resp.headers)
                    if (rateSnap != null) {
                        trySend(StreamEvent.Usage(TokenUsage(source = UsageSource.UNKNOWN), rateSnap))
                    }

                    trySend(StreamEvent.Start(request.modelId, baseUrl))

                    val input = resp.body?.byteStream()
                    if (input == null) {
                        sawIncompleteEof = true
                        return@use
                    }

                    SseParser.parseStream(
                        input = input,
                        onEvent = { evt ->
                            if (call.isCanceled() || !isActive) return@parseStream false
                            val data = evt.data.trim()
                            if (data == "[DONE]") {
                                sawDone = true
                                return@parseStream false
                            }
                            if (data.isEmpty()) return@parseStream true
                            val parsed = runCatching { json.parseToJsonElement(data).jsonObject }.getOrNull()
                                ?: return@parseStream true

                            // Mid-stream error payload check (e.g. OpenRouter SSE error object)
                            parsed["error"]?.let { errElem ->
                                val msg = if (errElem is JsonObject) {
                                    errElem["message"]?.jsonPrimitive?.contentOrNull
                                } else {
                                    errElem.jsonPrimitive.contentOrNull
                                }
                                emittedFailure = true
                                trySend(
                                    StreamEvent.Failure(
                                        NormalizedApiError(ApiErrorKind.SERVER_5XX, safeMessage = msg ?: "Stream error")
                                    )
                                )
                                return@parseStream false
                            }

                            parsed["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.let { choice ->
                                choice["finish_reason"]?.jsonPrimitive?.contentOrNull?.let { fr ->
                                    if (fr != "null" && fr.isNotBlank()) finishReason = fr
                                    if (fr == "content_filter") {
                                        emittedFailure = true
                                        trySend(
                                            StreamEvent.Failure(
                                                NormalizedApiError(
                                                    ApiErrorKind.SAFETY_REFUSAL,
                                                    safeMessage = "Provider safety filter stopped generation."
                                                )
                                            )
                                        )
                                        return@parseStream false
                                    }
                                }
                                val deltaObj = choice["delta"]?.jsonObject
                                val deltaContent = deltaObj?.get("content")?.jsonPrimitive?.contentOrNull
                                val deltaReasoning = deltaObj?.get("reasoning_content")?.jsonPrimitive?.contentOrNull
                                    ?: deltaObj?.get("reasoning")?.jsonPrimitive?.contentOrNull
                                if (!deltaReasoning.isNullOrEmpty()) {
                                    reasoningBuf.append(deltaReasoning)
                                }
                                if (!deltaContent.isNullOrEmpty()) {
                                    emittedAnyContent = true
                                    if (firstTokenAt == null) firstTokenAt = System.currentTimeMillis()
                                    trySend(StreamEvent.Delta(deltaContent))
                                }
                            }

                            parsed["usage"]?.jsonObject?.let { usageObj ->
                                val u = parseUsageObject(usageObj)
                                trySend(StreamEvent.Usage(u))
                            }
                            true
                        },
                        onIncompleteEof = {
                            if (!sawDone && !emittedFailure && !call.isCanceled() && isActive) {
                                sawIncompleteEof = true
                            }
                        }
                    )

                    // If stream produced no answer content (or dropped before first token), try non-streaming fallback ONCE on same model.
                    if (!call.isCanceled() && isActive && !emittedFailure && !emittedAnyContent) {
                        val fallbackText = tryNonStreamingFallback(baseUrl, request, callRef)
                        if (!fallbackText.isNullOrBlank()) {
                            emittedAnyContent = true
                            if (firstTokenAt == null) firstTokenAt = System.currentTimeMillis()
                            trySend(StreamEvent.Delta(fallbackText))
                            sawIncompleteEof = false
                        } else if (reasoningBuf.isNotEmpty()) {
                            // Last resort: reasoning model returned thinking text only (e.g., tight token limit).
                            emittedAnyContent = true
                            if (firstTokenAt == null) firstTokenAt = System.currentTimeMillis()
                            trySend(StreamEvent.Delta(reasoningBuf.toString()))
                            sawIncompleteEof = false
                        }
                    }

                    if (sawIncompleteEof && !emittedFailure && !call.isCanceled() && isActive) {
                        emittedFailure = true
                        trySend(
                            StreamEvent.Failure(
                                NormalizedApiError(
                                    ApiErrorKind.INCOMPLETE_STREAM,
                                    safeMessage = "Connection ended before completion marker."
                                )
                            )
                        )
                    }

                    if (!call.isCanceled() && isActive && !emittedFailure) {
                        val now = System.currentTimeMillis()
                        trySend(
                            StreamEvent.Finish(
                                finishReason = finishReason,
                                latencyMs = now - startedAt,
                                firstTokenMs = firstTokenAt?.let { it - startedAt }
                            )
                        )
                    }
                }
            } catch (e: CancellationException) {
                callRef.get()?.cancel()
                throw e
            } catch (e: Exception) {
                if (callRef.get()?.isCanceled() != true && isActive) {
                    trySend(StreamEvent.Failure(ErrorNormalizer.fromException(e, cancelledByUser = false)))
                }
            } finally {
                activeCalls.remove(request.attemptId)
                close()
            }
        }

        awaitClose {
            callRef.get()?.cancel()
            cancel(request.attemptId)
            worker.cancel()
        }
    }.buffer(Channel.UNLIMITED).flowOn(Dispatchers.IO)

    /** Safe non-streaming fallback for free NVIDIA NIM / OpenRouter routes that buffer or stall on SSE. */
    private fun tryNonStreamingFallback(
        baseUrl: String,
        request: StreamChatRequest,
        callRef: AtomicReference<Call?>
    ): String? {
        return runCatching {
            val payload = buildChatPayload(request, stream = false)
            val reqBuilder = Request.Builder()
                .url("$baseUrl/chat/completions")
                .header("Authorization", "Bearer ${request.apiKey}")
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(jsonMedia))
            if (request.config.providerType == ProviderType.OPENROUTER) {
                reqBuilder.header("X-Title", "ARSU Mind")
            }
            HostValidator.sanitizeCustomHeaders(request.config.customHeaders).forEach { (k, v) ->
                reqBuilder.header(k, v)
            }
            val fallbackCall = client.newCall(reqBuilder.build())
            callRef.set(fallbackCall)
            activeCalls[request.attemptId] = fallbackCall
            fallbackCall.execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val raw = resp.body?.string() ?: return@use null
                val root = json.parseToJsonElement(raw).jsonObject
                val msg = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("message")?.jsonObject
                    ?: return@use null
                msg["content"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: msg["reasoning_content"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: msg["reasoning"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    override fun cancel(attemptId: String) {
        activeCalls.remove(attemptId)?.cancel()
    }

    override fun normalizeError(httpCode: Int?, message: String?): NormalizedApiError =
        if (httpCode != null) ErrorNormalizer.fromHttpStatus(httpCode, message, null)
        else NormalizedApiError(ApiErrorKind.UNKNOWN, safeMessage = message ?: "Unknown error")

    override fun parseUsage(rawJson: String): TokenUsage {
        val obj = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull()
            ?: return TokenUsage(source = UsageSource.UNKNOWN)
        val usageObj = obj["usage"]?.jsonObject ?: obj
        return parseUsageObject(usageObj)
    }

    private fun parseUsageObject(usageObj: JsonObject): TokenUsage {
        val prompt = usageObj["prompt_tokens"]?.jsonPrimitive?.intOrNull
        val completion = usageObj["completion_tokens"]?.jsonPrimitive?.intOrNull
        val total = usageObj["total_tokens"]?.jsonPrimitive?.intOrNull
        val cost = usageObj["cost"]?.jsonPrimitive?.doubleOrNull
        return if (prompt != null || completion != null || total != null) {
            TokenUsage(prompt, completion, total, cost, UsageSource.PROVIDER)
        } else {
            TokenUsage(source = UsageSource.UNKNOWN)
        }
    }

    private fun buildChatPayload(request: StreamChatRequest, stream: Boolean = true): JsonObject = buildJsonObject {
        // Explicit single model ID only. NEVER attach fallback arrays or paid routing flags!
        put("model", request.modelId)
        put("stream", stream)
        put("max_tokens", request.maxOutputTokens)
        val lowerModel = request.modelId.lowercase()
        val isFixedTempReasoning = lowerModel.contains("/o1") || lowerModel.startsWith("o1") ||
            lowerModel.contains("/o3") || lowerModel.startsWith("o3") ||
            lowerModel.contains("deepseek-r1") || lowerModel.contains("r1-")
        if (!isFixedTempReasoning) {
            put("temperature", request.temperature)
        }

        val normalized = mutableListOf<ChatTurnMessage>()
        request.messages.forEach { msg ->
            if (msg.role != MessageRole.SYSTEM && msg.content.isBlank() && msg.attachments.isEmpty()) {
                return@forEach
            }
            val last = normalized.lastOrNull()
            if (last != null && last.role == msg.role && msg.role != MessageRole.SYSTEM &&
                last.attachments.isEmpty() && msg.attachments.isEmpty()
            ) {
                normalized[normalized.lastIndex] = last.copy(content = "${last.content}\n\n${msg.content}")
            } else {
                normalized.add(msg)
            }
        }

        put("messages", buildJsonArray {
            normalized.forEach { msg ->
                add(buildJsonObject {
                    put("role", when (msg.role) {
                        MessageRole.SYSTEM -> "system"
                        MessageRole.USER -> "user"
                        MessageRole.ASSISTANT -> "assistant"
                    })
                    if (msg.attachments.isEmpty()) {
                        put("content", msg.content)
                    } else {
                        put("content", buildJsonArray {
                            add(buildJsonObject {
                                put("type", "text")
                                put("text", msg.content)
                            })
                            msg.attachments.forEach { att ->
                                val bytes = request.loadAttachmentBytes(att)
                                if (bytes != null) {
                                    val b64 = Base64.getEncoder().encodeToString(bytes)
                                    add(buildJsonObject {
                                        put("type", "image_url")
                                        put("image_url", buildJsonObject {
                                            put("url", "data:${att.mimeType};base64,$b64")
                                        })
                                    })
                                }
                            }
                        })
                    }
                })
            }
        })
        if (request.config.providerType == ProviderType.GROQ || request.config.providerType == ProviderType.OPENROUTER) {
            put("stream_options", buildJsonObject { put("include_usage", true) })
        }
    }

    private fun defaultContextLimit(type: ProviderType, modelId: String): Int {
        val lower = modelId.lowercase()
        return when {
            lower.contains("128k") -> 128_000
            lower.contains("gemini") -> 1_000_000
            type == ProviderType.DEEPSEEK -> 64_000
            else -> 32_768
        }
    }
}

class ApiFailureException(val error: NormalizedApiError) : Exception(error.safeMessage)
