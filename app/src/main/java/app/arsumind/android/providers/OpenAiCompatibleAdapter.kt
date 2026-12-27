package app.arsumind.android.providers

import java.util.Base64
import app.arsumind.android.core.network.ErrorNormalizer
import app.arsumind.android.core.network.SseParser
import app.arsumind.android.core.security.HostValidator
import app.arsumind.android.core.security.HostValidationResult
import app.arsumind.android.domain.ApiErrorKind
import app.arsumind.android.domain.Constants
import app.arsumind.android.domain.CostEvidence
import app.arsumind.android.domain.CostStatus
import app.arsumind.android.domain.CredentialStatus
import app.arsumind.android.domain.MessageRole
import app.arsumind.android.domain.ModelCapabilities
import app.arsumind.android.domain.NormalizedApiError
import app.arsumind.android.domain.ProviderType
import app.arsumind.android.domain.StreamEvent
import app.arsumind.android.domain.TokenUsage
import app.arsumind.android.domain.UsageSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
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
        val baseUrl = validateConfig(config).getOrElse {
            return@withContext AuthTestResult(
                status = CredentialStatus.REJECTED,
                error = NormalizedApiError(ApiErrorKind.INVALID_INPUT_400, safeMessage = it.message ?: "Invalid endpoint URL")
            )
        }
        val modelsRes = listModels(config.copy(baseUrl = baseUrl), apiKey)
        modelsRes.fold(
            onSuccess = { models ->
                // Note: OpenRouter /models is public so list success alone does NOT prove key validity!
                if (config.providerType == ProviderType.OPENROUTER) {
                    val keyCheck = runCatching {
                        val req = Request.Builder()
                            .url("$baseUrl/auth/key")
                            .header("Authorization", "Bearer $apiKey")
                            .get()
                            .build()
                        client.newCall(req).execute().use { resp -> resp.code }
                    }.getOrNull()

                    return@fold when (keyCheck) {
                        in 200..299 -> AuthTestResult(
                            status = CredentialStatus.KEY_ACCEPTED,
                            models = models,
                            note = "Key accepted via OpenRouter /auth/key."
                        )
                        401 -> AuthTestResult(
                            status = CredentialStatus.REJECTED,
                            models = models,
                            error = ErrorNormalizer.fromHttpStatus(401, null, null),
                            note = "Model list is public, but OpenRouter rejected your API key."
                        )
                        403 -> AuthTestResult(
                            status = CredentialStatus.ACCESS_DENIED,
                            models = models,
                            error = ErrorNormalizer.fromHttpStatus(403, null, null)
                        )
                        else -> AuthTestResult(
                            status = CredentialStatus.LIST_LOADED_KEY_UNVERIFIED,
                            models = models,
                            note = "List loaded, key unverified."
                        )
                    }
                }
                AuthTestResult(
                    status = CredentialStatus.KEY_ACCEPTED,
                    models = models,
                    note = "Models listed (${models.size}). Run generation test to verify inference."
                )
            },
            onFailure = { err ->
                val norm = (err as? ApiFailureException)?.error ?: ErrorNormalizer.fromException(err)
                val status = when (norm.kind) {
                    ApiErrorKind.UNAUTHORIZED_401 -> CredentialStatus.REJECTED
                    ApiErrorKind.FORBIDDEN_403 -> CredentialStatus.ACCESS_DENIED
                    else -> CredentialStatus.UNVERIFIED
                }
                AuthTestResult(status = status, error = norm)
            }
        )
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
                        CostHint(
                            promptPricePerToken = p["prompt"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                                ?: p["prompt"]?.jsonPrimitive?.doubleOrNull,
                            completionPricePerToken = p["completion"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                                ?: p["completion"]?.jsonPrimitive?.doubleOrNull,
                            imagePrice = p["image"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                                ?: p["image"]?.jsonPrimitive?.doubleOrNull,
                            requestPrice = p["request"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                                ?: p["request"]?.jsonPrimitive?.doubleOrNull,
                            source = "provider_models_api"
                        )
                    }
                    // OpenRouter architecture.modality can indicate vision support
                    val modality = obj["architecture"]?.jsonObject?.get("modality")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val finalCaps = if (modality.contains("image", ignoreCase = true)) {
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
        } catch (e: Exception) {
            Result.failure(ApiFailureException(ErrorNormalizer.fromException(e)))
        }
    }

    override fun getCapabilities(providerType: ProviderType, modelId: String): ModelCapabilities {
        val lower = modelId.lowercase()
        val isEmbedding = lower.contains("embed") || lower.contains("whisper") || lower.contains("tts") || lower.contains("moderation") || lower.contains("rerank")
        val vision = lower.contains("vision") ||
            lower.contains("vl") ||
            lower.contains("llava") ||
            lower.contains("pixtral") ||
            lower.contains("llama-4-scout") ||
            lower.contains("llama-4-maverick") ||
            lower.contains("llama-3.2-11b-vision") ||
            lower.contains("llama-3.2-90b-vision") ||
            lower.contains("gemma-3") ||
            lower.contains("gemini") ||
            lower.contains("gpt-4o")
        return ModelCapabilities(
            supportsText = !isEmbedding,
            supportsVision = vision && !isEmbedding,
            supportsStreaming = !isEmbedding,
            supportsSystemRole = true,
            isEmbeddingOnly = isEmbedding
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
                val extraCharge = (rawPricingHint?.imagePrice ?: 0.0) > 0.0 ||
                    (rawPricingHint?.requestPrice ?: 0.0) > 0.0
                when {
                    extraCharge -> ProviderCostClassification(
                        CostStatus.PAID,
                        hardStopVerified = false,
                        hasPaidExtrasRisk = true,
                        notes = "OpenRouter reports non-zero image/request charges."
                    )
                    isFreeSuffix && (rawPricingHint == null || hasZeroPrices) -> ProviderCostClassification(
                        CostStatus.VERIFIED_FREE,
                        hardStopVerified = true,
                        hasPaidExtrasRisk = false,
                        notes = "Explicit OpenRouter free ID/router. Downstream routing disclosure applies."
                    )
                    hasZeroPrices -> ProviderCostClassification(
                        CostStatus.VERIFIED_FREE,
                        hardStopVerified = true,
                        hasPaidExtrasRisk = false,
                        notes = "Zero prompt and completion pricing reported by OpenRouter."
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

            ProviderType.GROQ -> ProviderCostClassification(
                // Groq free tier enforces hard rate limits (429) on free accounts; still conservative unless explicitly verified
                status = CostStatus.LIMITED_FREE,
                hardStopVerified = false,
                hasPaidExtrasRisk = false,
                notes = "Verify Groq account tier (free vs Developer billing) before allowing under Strict Free."
            )

            ProviderType.NVIDIA_NIM -> ProviderCostClassification(
                status = CostStatus.LIMITED_FREE,
                hardStopVerified = false,
                hasPaidExtrasRisk = false,
                notes = "NVIDIA NIM trial credits are limited, not always-free."
            )

            ProviderType.DEEPSEEK -> ProviderCostClassification(
                status = CostStatus.UNKNOWN,
                hardStopVerified = false,
                hasPaidExtrasRisk = false,
                notes = "No verified free route evidence; blocked under Strict Free."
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
        val baseUrl = validateConfig(request.config).getOrElse {
            trySend(StreamEvent.Failure(NormalizedApiError(ApiErrorKind.INVALID_INPUT_400, safeMessage = it.message ?: "Invalid URL")))
            close()
            return@callbackFlow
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
        activeCalls[request.attemptId] = call
        val startedAt = System.currentTimeMillis()
        var firstTokenAt: Long? = null
        var finishReason = "stop"
        var sawDone = false

        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    val snippet = runCatching { resp.body?.string()?.take(2048) }.getOrNull()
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
                    trySend(StreamEvent.Failure(NormalizedApiError(ApiErrorKind.INCOMPLETE_STREAM, safeMessage = "Empty response body.")))
                    return@use
                }

                SseParser.parseStream(
                    input = input,
                    onEvent = { evt ->
                        if (call.isCanceled()) return@parseStream false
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
                            val deltaContent = choice["delta"]?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
                            if (!deltaContent.isNullOrEmpty()) {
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
                        if (!sawDone && !call.isCanceled()) {
                            trySend(
                                StreamEvent.Failure(
                                    NormalizedApiError(
                                        ApiErrorKind.INCOMPLETE_STREAM,
                                        safeMessage = "Connection ended before completion marker."
                                    )
                                )
                            )
                        }
                    }
                )

                if (!call.isCanceled()) {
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
        } catch (e: Exception) {
            if (!call.isCanceled()) {
                trySend(StreamEvent.Failure(ErrorNormalizer.fromException(e, cancelledByUser = false)))
            }
        } finally {
            activeCalls.remove(request.attemptId)
            close()
        }

        awaitClose {
            cancel(request.attemptId)
        }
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

    private fun buildChatPayload(request: StreamChatRequest): JsonObject = buildJsonObject {
        // Explicit single model ID only. NEVER attach fallback arrays or paid routing flags!
        put("model", request.modelId)
        put("stream", true)
        put("max_tokens", request.maxOutputTokens)
        put("temperature", request.temperature)
        put("messages", buildJsonArray {
            request.messages.forEach { msg ->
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
