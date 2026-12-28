package app.arsumind.android.providers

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
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference

/**
 * Dedicated Anthropic Claude Messages API adapter.
 * Uses `x-api-key` + `anthropic-version: 2023-06-01` and Anthropic SSE events
 * (`content_block_delta`, `message_delta`, `message_start`).
 * All network I/O runs strictly on Dispatchers.IO.
 */
class AnthropicAdapter(
    private val client: OkHttpClient,
    private val allowTestHttp: Boolean = false
) : ProviderAdapter {

    private val json = Json { ignoreUnknownKeys = true }
    private val activeCalls = ConcurrentHashMap<String, Call>()
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    override fun validateConfig(config: AdapterConfig): Result<String> {
        val url = config.baseUrl.ifBlank { ProviderType.ANTHROPIC.defaultBaseUrl }.trimEnd('/')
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
        listModels(config, trimmed).fold(
            onSuccess = { models ->
                AuthTestResult(
                    status = CredentialStatus.KEY_ACCEPTED,
                    models = models,
                    note = "Anthropic key accepted · ${models.size} Claude models discovered."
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
            .header("x-api-key", apiKey.trim())
            .header("anthropic-version", ANTHROPIC_VERSION)
            .header("Accept", "application/json")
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
                val arr = root["data"] as? JsonArray ?: JsonArray(emptyList())
                val now = System.currentTimeMillis()
                val models = arr.mapNotNull { elem ->
                    val obj = elem as? JsonObject ?: return@mapNotNull null
                    val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val display = (obj["display_name"] as? JsonPrimitive)?.contentOrNull ?: id
                    DiscoveredModel(
                        modelId = id,
                        displayName = display,
                        contextLimit = 200_000,
                        capabilities = getCapabilities(ProviderType.ANTHROPIC, id),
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

    override fun getCapabilities(providerType: ProviderType, modelId: String): ModelCapabilities =
        ModelCapabilities(
            supportsText = true,
            supportsVision = true,
            supportsStreaming = true,
            supportsSystemRole = true,
            isEmbeddingOnly = false,
            supportsReasoning = modelId.contains("opus", ignoreCase = true) || modelId.contains("sonnet", ignoreCase = true),
            supportsCoding = true,
            supportsStructuredOutput = true,
            supportsToolCalling = true,
            categories = setOf(
                ModelCapabilityCategory.CHAT,
                ModelCapabilityCategory.VISION,
                ModelCapabilityCategory.CODING,
                ModelCapabilityCategory.REASONING
            )
        )

    override fun classifyCost(
        config: AdapterConfig,
        modelId: String,
        accountScope: String,
        rawPricingHint: CostHint?,
        nowMillis: Long
    ): CostEvidence = CostEvidence(
        id = "ev_anthropic_${modelId.hashCode()}",
        providerId = config.providerId,
        modelId = modelId,
        accountScope = accountScope,
        route = config.baseUrl,
        source = "anthropic_paid_api",
        checkedAtMillis = nowMillis,
        expiresAtMillis = nowMillis + Constants.MAX_EVIDENCE_AGE_MS,
        status = CostStatus.PAID,
        hardStopVerified = false,
        hasPaidExtrasRisk = false,
        notes = "Anthropic API is pay-per-use; disabled under Strict Free Mode."
    )

    override fun streamChat(request: StreamChatRequest): Flow<StreamEvent> = callbackFlow {
        val callRef = AtomicReference<Call?>(null)
        val worker = launch(Dispatchers.IO) {
            try {
                val baseUrl = validateConfig(request.config).getOrElse {
                    trySend(StreamEvent.Failure(NormalizedApiError(ApiErrorKind.INVALID_INPUT_400, safeMessage = it.message ?: "Invalid URL")))
                    return@launch
                }
                val payload = buildAnthropicPayload(request)
                val reqBuilder = Request.Builder()
                    .url("$baseUrl/messages")
                    .header("x-api-key", request.apiKey.trim())
                    .header("anthropic-version", ANTHROPIC_VERSION)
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
                var finishReason = "end_turn"
                var emittedFailure = false
                var sawMessageStop = false
                var inputTokens: Int? = null
                var outputTokens: Int? = null

                call.execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val snippet = runCatching { resp.body?.string()?.take(2048) }.getOrNull()
                        emittedFailure = true
                        trySend(StreamEvent.Failure(ErrorNormalizer.fromHttpStatus(resp.code, snippet, resp.headers)))
                        return@use
                    }
                    trySend(StreamEvent.Start(request.modelId, baseUrl))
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
                            val type = (root["type"] as? JsonPrimitive)?.contentOrNull ?: evt.event
                            when (type) {
                                "error" -> {
                                    val msg = ((root["error"] as? JsonObject)?.get("message") as? JsonPrimitive)?.contentOrNull
                                    emittedFailure = true
                                    trySend(StreamEvent.Failure(NormalizedApiError(ApiErrorKind.SERVER_5XX, safeMessage = msg ?: "Anthropic stream error")))
                                    return@parseStream false
                                }
                                "message_start" -> {
                                    inputTokens = (((root["message"] as? JsonObject)?.get("usage") as? JsonObject)?.get("input_tokens") as? JsonPrimitive)?.intOrNull
                                }
                                "content_block_delta" -> {
                                    val text = ((root["delta"] as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull
                                    if (!text.isNullOrEmpty()) {
                                        if (firstTokenAt == null) firstTokenAt = System.currentTimeMillis()
                                        trySend(StreamEvent.Delta(text))
                                    }
                                }
                                "message_delta" -> {
                                    ((root["delta"] as? JsonObject)?.get("stop_reason") as? JsonPrimitive)?.contentOrNull?.let { finishReason = it }
                                    outputTokens = ((root["usage"] as? JsonObject)?.get("output_tokens") as? JsonPrimitive)?.intOrNull ?: outputTokens
                                }
                                "message_stop" -> {
                                    sawMessageStop = true
                                    if (inputTokens != null || outputTokens != null) {
                                        val total = (inputTokens ?: 0) + (outputTokens ?: 0)
                                        trySend(StreamEvent.Usage(TokenUsage(inputTokens, outputTokens, total, null, UsageSource.PROVIDER)))
                                    }
                                    return@parseStream false
                                }
                            }
                            true
                        },
                        onIncompleteEof = {
                            if (!sawMessageStop && !emittedFailure && !call.isCanceled() && isActive) {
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
                        trySend(StreamEvent.Finish(finishReason, now - startedAt, firstTokenAt?.let { it - startedAt }))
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
        else NormalizedApiError(ApiErrorKind.UNKNOWN, safeMessage = message ?: "Unknown Anthropic error")

    override fun parseUsage(rawJson: String): TokenUsage {
        val obj = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull()
            ?: return TokenUsage(source = UsageSource.UNKNOWN)
        val u = obj["usage"]?.jsonObject ?: obj
        val input = u["input_tokens"]?.jsonPrimitive?.intOrNull
        val output = u["output_tokens"]?.jsonPrimitive?.intOrNull
        return if (input != null || output != null) {
            TokenUsage(input, output, (input ?: 0) + (output ?: 0), null, UsageSource.PROVIDER)
        } else TokenUsage(source = UsageSource.UNKNOWN)
    }

    private fun buildAnthropicPayload(request: StreamChatRequest): JsonObject {
        val systemText = request.messages.filter { it.role == MessageRole.SYSTEM }.joinToString("\n\n") { it.content }
        // Anthropic requires first message to be `user` and strictly alternating `user`/`assistant` roles.
        val merged = mutableListOf<ChatTurnMessage>()
        request.messages
            .filter { it.role != MessageRole.SYSTEM && (it.content.isNotBlank() || it.attachments.isNotEmpty()) }
            .forEach { msg ->
                if (merged.isEmpty() && msg.role == MessageRole.ASSISTANT) return@forEach
                val last = merged.lastOrNull()
                if (last != null && last.role == msg.role) {
                    val combinedText = listOf(last.content, msg.content).filter { it.isNotBlank() }.joinToString("\n\n")
                    merged[merged.lastIndex] = last.copy(
                        content = combinedText,
                        attachments = last.attachments + msg.attachments
                    )
                } else {
                    merged.add(msg)
                }
            }
        return buildJsonObject {
            put("model", request.modelId)
            put("max_tokens", request.maxOutputTokens)
            put("stream", true)
            if (systemText.isNotBlank()) put("system", systemText)
            put("messages", buildJsonArray {
                merged.forEach { msg ->
                    add(buildJsonObject {
                        put("role", if (msg.role == MessageRole.ASSISTANT) "assistant" else "user")
                        if (msg.attachments.isEmpty()) {
                            put("content", msg.content)
                        } else {
                            put("content", buildJsonArray {
                                msg.attachments.forEach { att ->
                                    val bytes = request.loadAttachmentBytes(att)
                                    if (bytes != null) {
                                        add(buildJsonObject {
                                            put("type", "image")
                                            put("source", buildJsonObject {
                                                put("type", "base64")
                                                put("media_type", att.mimeType)
                                                put("data", Base64.getEncoder().encodeToString(bytes))
                                            })
                                        })
                                    }
                                }
                                if (msg.content.isNotBlank()) {
                                    add(buildJsonObject {
                                        put("type", "text")
                                        put("text", msg.content)
                                    })
                                }
                            })
                        }
                    })
                }
            })
        }
    }

    companion object {
        const val ANTHROPIC_VERSION = "2023-06-01"
    }
}
