package app.arsumind.android.providers

import java.util.Base64
import app.arsumind.android.core.network.ErrorNormalizer
import app.arsumind.android.core.network.SseParser
import app.arsumind.android.core.security.HostValidationResult
import app.arsumind.android.core.security.HostValidator
import app.arsumind.android.domain.ApiErrorKind
import app.arsumind.android.domain.ChatTurnMessage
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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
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
import java.util.concurrent.ConcurrentHashMap

/**
 * Native Google Gemini API adapter.
 * - Sends API key via `x-goog-api-key` header (NEVER in query string so URLs never leak keys!)
 * - Lists generateContent-capable models and filters out embeddings
 * - Streams SSE via `:streamGenerateContent?alt=sse`
 * - Supports multimodal inlineData image attachments
 */
class GeminiAdapter(
    private val client: OkHttpClient,
    private val allowTestHttp: Boolean = false
) : ProviderAdapter {

    private val json = Json { ignoreUnknownKeys = true }
    private val activeCalls = ConcurrentHashMap<String, Call>()
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    override fun validateConfig(config: AdapterConfig): Result<String> {
        val url = config.baseUrl.ifBlank { ProviderType.GEMINI.defaultBaseUrl }.trimEnd('/')
        if (allowTestHttp && (url.startsWith("http://127.0.0.1") || url.startsWith("http://localhost"))) {
            return Result.success(url)
        }
        return when (val res = HostValidator.validateHttpsBaseUrl(url)) {
            is HostValidationResult.Valid -> Result.success(res.endpoint.normalizedBaseUrl)
            is HostValidationResult.Invalid -> Result.failure(IllegalArgumentException(res.reason))
        }
    }

    override suspend fun testAuth(config: AdapterConfig, apiKey: String): AuthTestResult = withContext(Dispatchers.IO) {
        val trimmed = apiKey.trim()
        if (trimmed.isEmpty()) {
            return@withContext AuthTestResult(
                status = CredentialStatus.REJECTED,
                error = NormalizedApiError(ApiErrorKind.UNAUTHORIZED_401, safeMessage = "API key cannot be empty.")
            )
        }
        val res = listModels(config, trimmed)
        res.fold(
            onSuccess = { models ->
                AuthTestResult(
                    status = CredentialStatus.KEY_ACCEPTED,
                    models = models,
                    note = "Gemini models listed (${models.size}). Verify project billing tier in Google AI Studio."
                )
            },
            onFailure = { err ->
                val norm = (err as? ApiFailureException)?.error ?: ErrorNormalizer.fromException(err)
                val status = when (norm.kind) {
                    ApiErrorKind.UNAUTHORIZED_401 -> CredentialStatus.REJECTED
                    ApiErrorKind.FORBIDDEN_403 -> CredentialStatus.ACCESS_DENIED
                    ApiErrorKind.RATE_LIMITED_429 -> CredentialStatus.RATE_LIMITED
                    ApiErrorKind.OFFLINE, ApiErrorKind.TIMEOUT -> CredentialStatus.NETWORK_ERROR
                    ApiErrorKind.SERVER_5XX -> CredentialStatus.SERVER_ERROR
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
            .header("x-goog-api-key", apiKey)
            .get()
        HostValidator.sanitizeCustomHeaders(config.customHeaders).forEach { (k, v) ->
            reqBuilder.header(k, v)
        }
        val req = reqBuilder.build()

        try {
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        ApiFailureException(ErrorNormalizer.fromHttpStatus(resp.code, body, resp.headers))
                    )
                }
                val root = json.parseToJsonElement(body) as? JsonObject ?: return@withContext Result.success(emptyList())
                val arr = root["models"] as? JsonArray ?: JsonArray(emptyList())
                val now = System.currentTimeMillis()
                val models = arr.mapNotNull { elem ->
                    val obj = elem as? JsonObject ?: return@mapNotNull null
                    val rawName = (obj["name"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                    val id = rawName.removePrefix("models/")
                    val methods = (obj["supportedGenerationMethods"] as? JsonArray)
                        ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()
                    if (!methods.contains("generateContent")) return@mapNotNull null

                    val displayName = (obj["displayName"] as? JsonPrimitive)?.contentOrNull ?: id
                    val ctx = (obj["inputTokenLimit"] as? JsonPrimitive)?.intOrNull ?: 1_000_000
                    DiscoveredModel(
                        modelId = id,
                        displayName = displayName,
                        contextLimit = ctx,
                        capabilities = getCapabilities(ProviderType.GEMINI, id),
                        costEvidence = classifyCost(config, id, config.providerId, null, now)
                    )
                }
                Result.success(models)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(ApiFailureException(ErrorNormalizer.fromException(e)))
        }
    }

    override fun getCapabilities(providerType: ProviderType, modelId: String): ModelCapabilities {
        val lower = modelId.lowercase()
        val isEmbedding = lower.contains("embed") || lower.contains("aqa")
        val vision = !isEmbedding && (lower.contains("gemini-1.5") || lower.contains("gemini-2") || lower.contains("gemini-2.5") || lower.contains("vision"))
        return ModelCapabilities(
            supportsText = !isEmbedding,
            supportsVision = vision,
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
        // Project billing tier cannot be reliably inferred from API key alone; keep conservative!
        return CostEvidence(
            id = "ev_gemini_${modelId.hashCode()}",
            providerId = config.providerId,
            modelId = modelId,
            accountScope = accountScope,
            route = config.baseUrl,
            source = "gemini_tier_verification_required",
            checkedAtMillis = nowMillis,
            expiresAtMillis = nowMillis + Constants.MAX_EVIDENCE_AGE_MS,
            status = CostStatus.LIMITED_FREE,
            hardStopVerified = false,
            hasPaidExtrasRisk = false,
            notes = "Verify your Google AI Studio project has no paid billing enabled."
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

                val cleanModel = request.modelId.removePrefix("models/")
                val payload = buildGeminiPayload(request)
                val reqBuilder = Request.Builder()
                    .url("$baseUrl/models/$cleanModel:streamGenerateContent?alt=sse")
                    .header("x-goog-api-key", request.apiKey)
                    .header("Accept", "text/event-stream")
                    .header("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody(jsonMedia))
                HostValidator.sanitizeCustomHeaders(request.config.customHeaders).forEach { (k, v) ->
                    reqBuilder.header(k, v)
                }
                val req = reqBuilder.build()

                val call = client.newCall(req)
                callRef.set(call)
                activeCalls[request.attemptId] = call
                val startedAt = System.currentTimeMillis()
                var firstTokenAt: Long? = null
                var finishReason = "STOP"
                var sawTerminalReason = false
                var emittedFailure = false

                call.execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val snippet = runCatching { resp.body?.string()?.take(2048) }.getOrNull()
                        emittedFailure = true
                        trySend(StreamEvent.Failure(ErrorNormalizer.fromHttpStatus(resp.code, snippet, resp.headers)))
                        return@use
                    }

                    trySend(StreamEvent.Start(cleanModel, baseUrl))
                    val input = resp.body?.byteStream() ?: run {
                        emittedFailure = true
                        trySend(StreamEvent.Failure(NormalizedApiError(ApiErrorKind.INCOMPLETE_STREAM, safeMessage = "Empty stream body.")))
                        return@use
                    }

                    SseParser.parseStream(
                        input = input,
                        onEvent = { evt ->
                            if (call.isCanceled() || !isActive) return@parseStream false
                            val data = evt.data.trim()
                            if (data.isEmpty()) return@parseStream true
                            val root = runCatching { json.parseToJsonElement(data) as? JsonObject }.getOrNull()
                                ?: return@parseStream true

                            (root["error"] as? JsonObject)?.let { errObj ->
                                val msg = (errObj["message"] as? JsonPrimitive)?.contentOrNull
                                emittedFailure = true
                                trySend(
                                    StreamEvent.Failure(
                                        NormalizedApiError(ApiErrorKind.SERVER_5XX, safeMessage = msg ?: "Gemini stream error")
                                    )
                                )
                                return@parseStream false
                            }

                            ((root["candidates"] as? JsonArray)?.firstOrNull() as? JsonObject)?.let { cand ->
                                (cand["finishReason"] as? JsonPrimitive)?.contentOrNull?.let { fr ->
                                    if (fr != "null" && fr.isNotBlank()) {
                                        finishReason = fr
                                        sawTerminalReason = true
                                    }
                                    if (fr == "SAFETY" || fr == "PROHIBITED_CONTENT" || fr == "RECITATION") {
                                        emittedFailure = true
                                        trySend(
                                            StreamEvent.Failure(
                                                NormalizedApiError(ApiErrorKind.SAFETY_REFUSAL, safeMessage = "Gemini stopped generation ($fr).")
                                            )
                                        )
                                        return@parseStream false
                                    }
                                }
                                val parts = (cand["content"] as? JsonObject)?.get("parts") as? JsonArray
                                parts?.forEach { p ->
                                    val text = ((p as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull
                                    if (!text.isNullOrEmpty()) {
                                        if (firstTokenAt == null) firstTokenAt = System.currentTimeMillis()
                                        trySend(StreamEvent.Delta(text))
                                    }
                                }
                            }

                            (root["usageMetadata"] as? JsonObject)?.let { um ->
                                val prompt = (um["promptTokenCount"] as? JsonPrimitive)?.intOrNull
                                val comp = (um["candidatesTokenCount"] as? JsonPrimitive)?.intOrNull
                                val total = (um["totalTokenCount"] as? JsonPrimitive)?.intOrNull
                                if (prompt != null || comp != null || total != null) {
                                    trySend(StreamEvent.Usage(TokenUsage(prompt, comp, total, null, UsageSource.PROVIDER)))
                                }
                            }
                            true
                        },
                        onIncompleteEof = {
                            if (!sawTerminalReason && !emittedFailure && !call.isCanceled() && isActive) {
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
                        }
                    )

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
                    trySend(StreamEvent.Failure(ErrorNormalizer.fromException(e)))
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

    override fun cancel(attemptId: String) {
        activeCalls.remove(attemptId)?.cancel()
    }

    override fun normalizeError(httpCode: Int?, message: String?): NormalizedApiError =
        if (httpCode != null) ErrorNormalizer.fromHttpStatus(httpCode, message, null)
        else NormalizedApiError(ApiErrorKind.UNKNOWN, safeMessage = message ?: "Unknown Gemini error")

    override fun parseUsage(rawJson: String): TokenUsage {
        val obj = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull()
            ?: return TokenUsage(source = UsageSource.UNKNOWN)
        val um = obj["usageMetadata"]?.jsonObject ?: obj
        val prompt = um["promptTokenCount"]?.jsonPrimitive?.intOrNull
        val comp = um["candidatesTokenCount"]?.jsonPrimitive?.intOrNull
        val total = um["totalTokenCount"]?.jsonPrimitive?.intOrNull
        return if (prompt != null || comp != null || total != null) {
            TokenUsage(prompt, comp, total, null, UsageSource.PROVIDER)
        } else {
            TokenUsage(source = UsageSource.UNKNOWN)
        }
    }

    private fun buildGeminiPayload(request: StreamChatRequest): JsonObject {
        val systemText = request.messages
            .filter { it.role == MessageRole.SYSTEM }
            .joinToString("\n\n") { it.content }
        val nonSystem = mutableListOf<ChatTurnMessage>()
        request.messages
            .filter { it.role != MessageRole.SYSTEM && (it.content.isNotBlank() || it.attachments.isNotEmpty()) }
            .forEach { msg ->
                if (nonSystem.isEmpty() && msg.role == MessageRole.ASSISTANT) return@forEach
                val last = nonSystem.lastOrNull()
                if (last != null && last.role == msg.role) {
                    val combinedText = listOf(last.content, msg.content).filter { it.isNotBlank() }.joinToString("\n\n")
                    nonSystem[nonSystem.lastIndex] = last.copy(
                        content = combinedText,
                        attachments = last.attachments + msg.attachments
                    )
                } else {
                    nonSystem.add(msg)
                }
            }

        return buildJsonObject {
            if (systemText.isNotBlank()) {
                put("systemInstruction", buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", systemText) })
                    })
                })
            }
            put("contents", buildJsonArray {
                nonSystem.forEach { msg ->
                    add(buildJsonObject {
                        put("role", if (msg.role == MessageRole.ASSISTANT) "model" else "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", msg.content) })
                            msg.attachments.forEach { att ->
                                val bytes = request.loadAttachmentBytes(att)
                                if (bytes != null) {
                                    add(buildJsonObject {
                                        put("inlineData", buildJsonObject {
                                            put("mimeType", att.mimeType)
                                            put("data", Base64.getEncoder().encodeToString(bytes))
                                        })
                                    })
                                }
                            }
                        })
                    })
                }
            })
            put("generationConfig", buildJsonObject {
                put("maxOutputTokens", request.maxOutputTokens)
                put("temperature", request.temperature)
            })
        }
    }
}
