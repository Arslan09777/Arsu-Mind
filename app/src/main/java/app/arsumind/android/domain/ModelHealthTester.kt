package app.arsumind.android.domain

import app.arsumind.android.core.security.LogRedactor
import app.arsumind.android.data.ArsuRepository
import app.arsumind.android.providers.AdapterConfig
import app.arsumind.android.providers.StreamChatRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.util.UUID

data class ModelTestProgress(
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val currentProvider: String = "",
    val currentModelId: String = "",
    val totalEligible: Int = 0,
    val testedCount: Int = 0,
    val workingCount: Int = 0,
    val rateLimitedCount: Int = 0,
    val unavailableCount: Int = 0,
    val failedCount: Int = 0,
    val lastSummary: String = ""
)

data class SingleModelTestOutcome(
    val providerId: String,
    val modelId: String,
    val healthStatus: ModelHealthStatus,
    val latencyMs: Long?,
    val firstTokenMs: Long?,
    val errorSummary: String = "",
    val pauseProviderQueue: Boolean = false,
    val pauseNetworkAll: Boolean = false,
    val retryAfterSeconds: Long? = null
)

/**
 * Controlled background Model Health Testing Engine.
 * - Executes 1 concurrent request per provider (never floods endpoints).
 * - Sends minimal non-sensitive prompt ("Reply only with OK.", maxOutputTokens = 32).
 * - Accepts ANY non-empty generated response as working.
 * - Never tests PAID, UNKNOWN, or unapproved LIMITED_FREE models unattended.
 * - Respects HTTP 429 Retry-After, pauses on offline, and never deletes model records.
 */
class ModelHealthTester(private val repo: ArsuRepository) {

    private val _progress = MutableStateFlow(ModelTestProgress())
    val progress: StateFlow<ModelTestProgress> = _progress.asStateFlow()

    @Volatile
    private var paused = false

    @Volatile
    private var cancelled = false

    private var activeJob: Job? = null

    fun pause() {
        paused = true
        _progress.update { it.copy(isPaused = true) }
    }

    fun resume() {
        paused = false
        _progress.update { it.copy(isPaused = false) }
    }

    fun cancel() {
        cancelled = true
        paused = false
        activeJob?.cancel()
        activeJob = null
        _progress.update { it.copy(isRunning = false, isPaused = false, lastSummary = "Testing cancelled.") }
    }

    suspend fun testSingleCandidate(
        candidate: RouteCandidate,
        allowUnapprovedLimitedFree: Boolean = false
    ): SingleModelTestOutcome = withContext(Dispatchers.IO) {
        if (!candidate.capabilities.isChatCompatible) {
            return@withContext SingleModelTestOutcome(
                candidate.providerId, candidate.modelId, ModelHealthStatus.UNSUPPORTED_CAPABILITY,
                null, null, "Specialized non-chat model."
            )
        }
        val ev = candidate.costEvidence
        if (!candidate.providerType.isCustom) {
            if (ev == null) {
                return@withContext SingleModelTestOutcome(
                    candidate.providerId, candidate.modelId, ModelHealthStatus.PRICING_APPROVAL_REQUIRED,
                    null, null, "Pricing unknown. Refresh or review access."
                )
            }
            if (ev.status == CostStatus.PAID || ev.status == CostStatus.UNKNOWN) {
                return@withContext SingleModelTestOutcome(
                    candidate.providerId, candidate.modelId, ModelHealthStatus.PRICING_APPROVAL_REQUIRED,
                    null, null, "Skipped paid/unknown model to protect billing."
                )
            }
            if (ev.status == CostStatus.LIMITED_FREE && !ev.hardStopVerified &&
                !candidate.userApprovedLimitedFree && !allowUnapprovedLimitedFree
            ) {
                return@withContext SingleModelTestOutcome(
                    candidate.providerId, candidate.modelId, ModelHealthStatus.PRICING_APPROVAL_REQUIRED,
                    null, null, "Limited free model needs access approval first."
                )
            }
        }

        val apiKey = if (candidate.providerType.requiresApiKey && !candidate.providerType.isFake) {
            repo.vault.readSecret(candidate.vaultRef)
                ?: return@withContext SingleModelTestOutcome(
                    candidate.providerId, candidate.modelId, ModelHealthStatus.INVALID_CREDENTIALS,
                    null, null, "Saved API key missing from vault."
                )
        } else ""

        val adapter = repo.registry.adapterFor(candidate.providerType)
        val attemptId = "health_${UUID.randomUUID().toString().take(8)}"
        val started = System.currentTimeMillis()
        val buf = StringBuilder()
        var firstToken: Long? = null
        var latency: Long? = null
        var failure: NormalizedApiError? = null

        try {
            adapter.streamChat(
                StreamChatRequest(
                    turnId = attemptId,
                    attemptId = attemptId,
                    config = AdapterConfig(
                        providerId = candidate.providerId,
                        providerType = candidate.providerType,
                        baseUrl = candidate.baseUrl,
                        customHeaders = candidate.customHeaders,
                        quotaGroup = candidate.quotaGroup
                    ),
                    apiKey = apiKey,
                    modelId = candidate.modelId,
                    messages = listOf(ChatTurnMessage(MessageRole.USER, "Reply with OK")),
                    maxOutputTokens = 32,
                    temperature = 0.0
                )
            ).collect { evt ->
                when (evt) {
                    is StreamEvent.Delta -> {
                        if (firstToken == null) firstToken = System.currentTimeMillis() - started
                        buf.append(evt.text)
                    }
                    is StreamEvent.Finish -> {
                        latency = evt.latencyMs
                        firstToken = evt.firstTokenMs ?: firstToken
                    }
                    is StreamEvent.Failure -> failure = evt.error
                    else -> {}
                }
            }
        } catch (e: CancellationException) {
            adapter.cancel(attemptId)
            throw e
        } catch (e: Exception) {
            failure = NormalizedApiError(ApiErrorKind.UNKNOWN, safeMessage = LogRedactor.redact(e.message ?: "Test failed"))
        }

        val now = System.currentTimeMillis()
        val finalLatency = latency ?: (now - started)
        val err = failure
        val outcome = when {
            err == null && buf.toString().isNotBlank() -> SingleModelTestOutcome(
                candidate.providerId, candidate.modelId, ModelHealthStatus.WORKING,
                finalLatency, firstToken
            )
            err == null -> SingleModelTestOutcome(
                candidate.providerId, candidate.modelId, ModelHealthStatus.FAILED,
                finalLatency, firstToken, "Empty response returned."
            )
            err.kind == ApiErrorKind.UNAUTHORIZED_401 -> SingleModelTestOutcome(
                candidate.providerId, candidate.modelId, ModelHealthStatus.INVALID_CREDENTIALS,
                finalLatency, firstToken, err.safeMessage, pauseProviderQueue = true
            )
            err.httpCode == 402 -> SingleModelTestOutcome(
                candidate.providerId, candidate.modelId, ModelHealthStatus.PRICING_APPROVAL_REQUIRED,
                finalLatency, firstToken, "Payment required (402) — excluded from active models."
            )
            err.kind == ApiErrorKind.FORBIDDEN_403 -> SingleModelTestOutcome(
                candidate.providerId, candidate.modelId, ModelHealthStatus.ACCESS_DENIED,
                finalLatency, firstToken, err.safeMessage
            )
            err.httpCode == 404 -> SingleModelTestOutcome(
                candidate.providerId, candidate.modelId, ModelHealthStatus.DEPRECATED,
                finalLatency, firstToken, "Model not found (404)."
            )
            err.kind == ApiErrorKind.RATE_LIMITED_429 -> SingleModelTestOutcome(
                candidate.providerId, candidate.modelId, ModelHealthStatus.RATE_LIMITED,
                finalLatency, firstToken, err.safeMessage,
                pauseProviderQueue = true,
                retryAfterSeconds = err.retryAfterSeconds
            )
            err.kind == ApiErrorKind.SERVER_5XX || err.kind == ApiErrorKind.TIMEOUT -> SingleModelTestOutcome(
                candidate.providerId, candidate.modelId, ModelHealthStatus.TEMP_UNAVAILABLE,
                finalLatency, firstToken, err.safeMessage
            )
            err.kind == ApiErrorKind.OFFLINE -> SingleModelTestOutcome(
                candidate.providerId, candidate.modelId, candidate.healthStatus,
                null, null, "No internet — paused without changing model status.",
                pauseNetworkAll = true
            )
            else -> SingleModelTestOutcome(
                candidate.providerId, candidate.modelId, ModelHealthStatus.FAILED,
                finalLatency, firstToken, err.safeMessage
            )
        }

        // Persist outcome unless offline (preserve previous status when device has no internet)
        if (!outcome.pauseNetworkAll) {
            repo.db.modelDao().updateHealth(
                providerId = candidate.providerId,
                modelId = candidate.modelId,
                status = outcome.healthStatus.name,
                testedAt = now,
                error = outcome.errorSummary.take(240),
                latencyMs = outcome.latencyMs,
                firstTokenMs = outcome.firstTokenMs,
                incSuccess = if (outcome.healthStatus == ModelHealthStatus.WORKING) 1 else 0,
                incFailure = if (outcome.healthStatus == ModelHealthStatus.FAILED || outcome.healthStatus == ModelHealthStatus.DEPRECATED) 1 else 0,
                supportsVision = candidate.capabilities.supportsVision,
                supportsStructured = candidate.capabilities.supportsStructuredOutput,
                supportsTools = candidate.capabilities.supportsToolCalling
            )
            // Promote verified WORKING models into My Models automatically (if not manually hidden).
            if (outcome.healthStatus == ModelHealthStatus.WORKING && !candidate.isHidden) {
                repo.db.modelDao().setInMyModels(candidate.providerId, candidate.modelId, true)
            } else if (outcome.healthStatus == ModelHealthStatus.DEPRECATED ||
                outcome.healthStatus == ModelHealthStatus.FAILED ||
                outcome.healthStatus == ModelHealthStatus.ACCESS_DENIED ||
                outcome.healthStatus == ModelHealthStatus.PRICING_APPROVAL_REQUIRED
            ) {
                repo.db.modelDao().setInMyModels(candidate.providerId, candidate.modelId, false)
            }
        }
        outcome
    }

    suspend fun runQueue(
        candidates: List<RouteCandidate>,
        allowUnapprovedLimitedFree: Boolean = false,
        includeDeprecated: Boolean = false,
        maxBudget: Int? = null
    ) = withContext(Dispatchers.IO) {
        cancelled = false
        paused = false
        val filtered = candidates
            .distinctBy { "${it.providerId}:${it.modelId}" }
            .filter {
                it.capabilities.isChatCompatible &&
                    !it.isRetired &&
                    (includeDeprecated || it.healthStatus != ModelHealthStatus.DEPRECATED)
            }
            .sortedBy {
                when (it.healthStatus) {
                    ModelHealthStatus.NOT_TESTED -> 0
                    ModelHealthStatus.TEMP_UNAVAILABLE -> 1
                    ModelHealthStatus.RATE_LIMITED -> 2
                    else -> 3
                }
            }
        val unique = if (maxBudget != null && maxBudget > 0) filtered.take(maxBudget) else filtered

        if (unique.isEmpty()) {
            _progress.value = ModelTestProgress(isRunning = false, lastSummary = "No eligible chat models to test.")
            return@withContext
        }

        var tested = 0
        var working = 0
        var rateLimited = 0
        var unavailable = 0
        var failed = 0
        val pausedProviders = mutableSetOf<String>()

        _progress.value = ModelTestProgress(
            isRunning = true,
            totalEligible = unique.size
        )

        for (c in unique) {
            if (cancelled) break
            while (paused && !cancelled) delay(250)
            if (cancelled) break
            if (c.providerId in pausedProviders) {
                tested++
                continue
            }

            _progress.update {
                it.copy(currentProvider = c.providerName, currentModelId = c.modelId, testedCount = tested)
            }

            val outcome = testSingleCandidate(c, allowUnapprovedLimitedFree = allowUnapprovedLimitedFree)
            tested++
            when (outcome.healthStatus) {
                ModelHealthStatus.WORKING -> working++
                ModelHealthStatus.RATE_LIMITED -> rateLimited++
                ModelHealthStatus.TEMP_UNAVAILABLE -> unavailable++
                ModelHealthStatus.FAILED, ModelHealthStatus.DEPRECATED,
                ModelHealthStatus.ACCESS_DENIED, ModelHealthStatus.INVALID_CREDENTIALS -> failed++
                else -> {}
            }
            if (outcome.pauseProviderQueue) {
                pausedProviders.add(c.providerId)
            }
            _progress.update {
                it.copy(
                    testedCount = tested,
                    workingCount = working,
                    rateLimitedCount = rateLimited,
                    unavailableCount = unavailable,
                    failedCount = failed
                )
            }
            if (outcome.pauseNetworkAll) {
                _progress.update {
                    it.copy(isRunning = false, lastSummary = "Paused: no internet connection.")
                }
                return@withContext
            }
            // Gentle pacing (1 concurrent request per provider)
            delay(250)
        }

        _progress.update {
            it.copy(
                isRunning = false,
                isPaused = false,
                lastSummary = "Tested $tested/${unique.size} · Working: $working · Rate-limited: $rateLimited · Unavailable: $unavailable · Failed: $failed"
            )
        }
    }
}
