package app.arsumind.android.domain

import app.arsumind.android.core.security.LogRedactor
import app.arsumind.android.data.ArsuRepository
import app.arsumind.android.providers.AdapterConfig
import app.arsumind.android.providers.StreamChatRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

enum class TestingMode(val labelEn: String, val labelHl: String, val maxOutputTokens: Int) {
    QUICK("Quick Test", "Quick Test", 128),
    STANDARD("Standard Test", "Standard Test", 192),
    FULL_CAPABILITY("Text + JSON", "Text + JSON", 256)
}

data class ModelTestLogEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestampMillis: Long = System.currentTimeMillis(),
    val providerId: String,
    val providerName: String,
    val modelId: String,
    val status: ModelHealthStatus,
    val latencyMs: Long?,
    val mode: TestingMode,
    val note: String = ""
)

data class ModelTestProgress(
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val mode: TestingMode = TestingMode.QUICK,
    val currentProvider: String = "",
    val currentModelId: String = "",
    val totalEligible: Int = 0,
    val testedCount: Int = 0,
    val skippedCount: Int = 0,
    val workingCount: Int = 0,
    val rateLimitedCount: Int = 0,
    val unavailableCount: Int = 0,
    val failedCount: Int = 0,
    val avgLatencyMs: Long? = null,
    val nextRetryMillis: Long? = null,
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
 * Pure, deterministic adaptive rate-limit & backoff policy for model testing queues.
 * Prevents the "8-10 models succeed then rest fail" failure mode.
 */
object AdaptiveQueuePolicy {
    val backoffStepsSeconds = longArrayOf(5L, 15L, 30L, 60L)
    const val BASE_PACE_MS = 750L
    const val MAX_ADAPTIVE_PACE_MS = 15_000L

    fun computeBackoffMs(attempt: Int, retryAfterSeconds: Long? = null, jitterFraction: Double = 0.0): Long {
        val baseMs = if (retryAfterSeconds != null && retryAfterSeconds > 0L) {
            retryAfterSeconds.coerceAtMost(3600L) * 1000L
        } else {
            val idx = (attempt - 1).coerceIn(0, backoffStepsSeconds.lastIndex)
            backoffStepsSeconds[idx] * 1000L
        }
        val clampedJitter = jitterFraction.coerceIn(0.0, 0.25)
        return (baseMs * (1.0 + clampedJitter)).toLong()
    }

    fun nextAdaptivePaceMs(currentPaceMs: Long, hadRateLimit: Boolean): Long =
        if (hadRateLimit) (currentPaceMs * 2L).coerceIn(BASE_PACE_MS, MAX_ADAPTIVE_PACE_MS)
        else (currentPaceMs - 100L).coerceAtLeast(BASE_PACE_MS)

    /** Preserve a previously verified WORKING status when a temporary 429 or 5xx occurs. */
    fun shouldPreserveWorkingStatus(previous: ModelHealthStatus, incoming: ModelHealthStatus): Boolean =
        previous == ModelHealthStatus.WORKING &&
            (incoming == ModelHealthStatus.RATE_LIMITED || incoming == ModelHealthStatus.TEMP_UNAVAILABLE)
}

/**
 * Shared, lifecycle-safe Model Health Testing Engine used by both automatic & manual testing.
 * - Runs on its own SupervisorJob + Dispatchers.IO scope so navigating away from a screen
 *   NEVER prematurely cancels an active testing queue.
 * - Prevents duplicate concurrent queues via AtomicBoolean guard.
 * - Uses per-quota-group adaptive pacing, Retry-After cooldown persistence, and bounded retries.
 * - Never marks unprocessed/skipped models as FAILED when a quota group hits HTTP 429.
 * - Never tests PAID/UNKNOWN models unattended; Custom APIs bypass missing-pricing locks.
 * - Respects HTTP 401/402/403/404/429/5xx/offline without deleting model records.
 */
class ModelHealthTester(private val repo: ArsuRepository) {
    companion object {
        internal fun testBatches(candidates: List<RouteCandidate>, includeDeprecated: Boolean, maxBudget: Int?): List<List<RouteCandidate>> {
            val filtered = candidates
                .filter {
                    it.providerEnabled && it.credentialEnabled && !it.isHidden &&
                        it.capabilities.isChatCompatible && !it.isRetired &&
                        (includeDeprecated || it.healthStatus != ModelHealthStatus.DEPRECATED)
                }
                .distinctBy { Triple(it.providerId, it.modelId, it.credentialId) }
                .sortedBy {
                    when (it.healthStatus) {
                        ModelHealthStatus.NOT_TESTED -> 0
                        ModelHealthStatus.TEMP_UNAVAILABLE -> 1
                        ModelHealthStatus.RATE_LIMITED -> 2
                        else -> 3
                    }
                }
            val groups = filtered.groupBy { it.providerId to it.modelId }
            val order = groups.values.map { it.first() }.groupBy { it.providerId }.values
                .flatMap { list -> list.mapIndexed { i, route -> i to route } }.sortedBy { it.first }.map { it.second }
            val unique = if (maxBudget != null && maxBudget > 0) order.take(maxBudget) else order
            return unique.map { groups.getValue(it.providerId to it.modelId) }
        }
    }

    private val runnerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val runningFlag = AtomicBoolean(false)

    private val _progress = MutableStateFlow(ModelTestProgress())
    val progress: StateFlow<ModelTestProgress> = _progress.asStateFlow()

    private val _history = MutableStateFlow<List<ModelTestLogEntry>>(emptyList())
    val history: StateFlow<List<ModelTestLogEntry>> = _history.asStateFlow()

    @Volatile
    private var paused = false

    @Volatile
    private var cancelled = false

    @Volatile
    private var activeJob: Job? = null

    fun isQueueRunning(): Boolean = runningFlag.get()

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
        runningFlag.set(false)
        _progress.update {
            it.copy(
                isRunning = false,
                isPaused = false,
                lastSummary = "Testing stopped."
            )
        }
    }

    fun clearHistory() {
        _history.value = emptyList()
    }

    /**
     * Launches a lifecycle-safe background testing queue.
     * Returns false if a queue is already running (prevents duplicate testing jobs).
     */
    fun startQueue(
        candidates: List<RouteCandidate>,
        mode: TestingMode = TestingMode.QUICK,
        allowUnapprovedLimitedFree: Boolean = false,
        includeDeprecated: Boolean = false,
        maxBudget: Int? = null
    ): Boolean {
        if (!runningFlag.compareAndSet(false, true)) return false
        activeJob = runnerScope.launch {
            try {
                runQueueInternal(
                    candidates = candidates,
                    mode = mode,
                    allowUnapprovedLimitedFree = allowUnapprovedLimitedFree,
                    includeDeprecated = includeDeprecated,
                    maxBudget = maxBudget
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _progress.update { it.copy(isRunning = false, isPaused = false, lastSummary = "Test interrupted. Refresh and retry.") }
            } finally {
                runningFlag.set(false)
                activeJob = null
            }
        }
        return true
    }

    suspend fun runQueue(
        candidates: List<RouteCandidate>,
        allowUnapprovedLimitedFree: Boolean = false,
        includeDeprecated: Boolean = false,
        maxBudget: Int? = null,
        mode: TestingMode = TestingMode.QUICK
    ) {
        if (!runningFlag.compareAndSet(false, true)) return
        try {
            runQueueInternal(candidates, mode, allowUnapprovedLimitedFree, includeDeprecated, maxBudget)
        } finally {
            runningFlag.set(false)
        }
    }

    suspend fun testSingleCandidate(
        candidate: RouteCandidate,
        allowUnapprovedLimitedFree: Boolean = false,
        mode: TestingMode = TestingMode.QUICK
    ): SingleModelTestOutcome = withContext(Dispatchers.IO) {
        if (!candidate.capabilities.isChatCompatible) {
            return@withContext recordAndReturn(
                candidate, mode,
                SingleModelTestOutcome(
                    candidate.providerId, candidate.modelId, ModelHealthStatus.UNSUPPORTED_CAPABILITY,
                    null, null, "Specialized non-chat model."
                )
            )
        }
        val ev = candidate.costEvidence
        val clock = System.currentTimeMillis()
        if (ev?.status == CostStatus.PAID || (!candidate.providerType.isCustom && ev != null &&
                (ev.hasPaidExtrasRisk || ev.isExpired(clock) || clock - ev.checkedAtMillis !in -60000L..Constants.MAX_EVIDENCE_AGE_MS))) {
            return@withContext recordAndReturn(candidate, mode, SingleModelTestOutcome(
                candidate.providerId, candidate.modelId, ModelHealthStatus.PRICING_APPROVAL_REQUIRED,
                null, null, "Refresh pricing or check billing first."))
        }
        if (!candidate.providerType.isCustom) {
            if (ev == null) {
                return@withContext recordAndReturn(
                    candidate, mode,
                    SingleModelTestOutcome(
                        candidate.providerId, candidate.modelId, ModelHealthStatus.PRICING_APPROVAL_REQUIRED,
                        null, null, "Pricing unknown. Refresh or review access."
                    )
                )
            }
            if (ev.status == CostStatus.PAID || ev.status == CostStatus.UNKNOWN) {
                return@withContext recordAndReturn(
                    candidate, mode,
                    SingleModelTestOutcome(
                        candidate.providerId, candidate.modelId, ModelHealthStatus.PRICING_APPROVAL_REQUIRED,
                        null, null, "Skipped paid/unknown model to protect billing."
                    )
                )
            }
            if (ev.status == CostStatus.LIMITED_FREE && !ev.hardStopVerified &&
                !candidate.userApprovedLimitedFree && !allowUnapprovedLimitedFree
            ) {
                return@withContext recordAndReturn(
                    candidate, mode,
                    SingleModelTestOutcome(
                        candidate.providerId, candidate.modelId, ModelHealthStatus.PRICING_APPROVAL_REQUIRED,
                        null, null, "Limited free model needs access approval first."
                    )
                )
            }
        }

        val apiKey = if (candidate.providerType.requiresApiKey && !candidate.providerType.isFake) {
            repo.vault.readSecret(candidate.vaultRef)
                ?: return@withContext recordAndReturn(
                    candidate, mode,
                    SingleModelTestOutcome(
                        candidate.providerId, candidate.modelId, ModelHealthStatus.INVALID_CREDENTIALS,
                        null, null, "Saved API key missing from vault."
                    )
                )
        } else ""

        val adapter = repo.registry.adapterFor(candidate.providerType)
        val attemptId = "health_${UUID.randomUUID().toString().take(8)}"
        val started = System.currentTimeMillis()
        val buf = StringBuilder()
        var firstToken: Long? = null
        var latency: Long? = null
        var failure: NormalizedApiError? = null

        val prompt = when (mode) {
            TestingMode.QUICK -> "Reply with OK"
            TestingMode.STANDARD -> "Reply with OK in one short line."
            TestingMode.FULL_CAPABILITY -> "Return a valid JSON object: {\"status\":\"ok\"}"
        }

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
                    messages = listOf(ChatTurnMessage(MessageRole.USER, prompt)),
                    maxOutputTokens = mode.maxOutputTokens,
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
        val replyText = buf.toString()
        val structuredOk = mode != TestingMode.FULL_CAPABILITY || runCatching {
            val json = kotlinx.serialization.json.Json.parseToJsonElement(replyText)
            json is kotlinx.serialization.json.JsonObject &&
                (json["status"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "ok"
        }.getOrDefault(false)
        val outcome = when {
            err == null && replyText.isNotBlank() -> SingleModelTestOutcome(
                candidate.providerId, candidate.modelId, ModelHealthStatus.WORKING,
                finalLatency, firstToken,
                errorSummary = if (structuredOk) "" else "Text works; JSON output not confirmed."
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
                candidate.providerId, candidate.modelId, ModelHealthStatus.FAILED,
                finalLatency, firstToken, "404: check model ID and endpoint, then refresh."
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

        if (!outcome.pauseNetworkAll) {
            val statusToSave = if (AdaptiveQueuePolicy.shouldPreserveWorkingStatus(candidate.healthStatus, outcome.healthStatus)) {
                ModelHealthStatus.WORKING
            } else {
                outcome.healthStatus
            }
            if (outcome.healthStatus == ModelHealthStatus.RATE_LIMITED) {
                val backoffMs = AdaptiveQueuePolicy.computeBackoffMs(1, outcome.retryAfterSeconds, jitterFraction = 0.08)
                val until = now + backoffMs
                runCatching {
                    repo.db.rateLimitDao().upsert(
                        app.arsumind.android.data.RateLimitEntity(
                            quotaGroup = candidate.quotaGroup,
                            resetAtMillis = until,
                            cooldownUntilMillis = until,
                            updatedAtMillis = now
                        )
                    )
                }
            }
            repo.db.modelDao().updateHealth(
                providerId = candidate.providerId,
                modelId = candidate.modelId,
                status = statusToSave.name,
                testedAt = now,
                error = outcome.errorSummary.take(240),
                latencyMs = outcome.latencyMs,
                firstTokenMs = outcome.firstTokenMs,
                incSuccess = if (outcome.healthStatus == ModelHealthStatus.WORKING) 1 else 0,
                incFailure = if (outcome.healthStatus == ModelHealthStatus.FAILED || outcome.healthStatus == ModelHealthStatus.DEPRECATED) 1 else 0,
                supportsVision = candidate.capabilities.supportsVision,
                supportsStructured = candidate.capabilities.supportsStructuredOutput || (mode == TestingMode.FULL_CAPABILITY && structuredOk && outcome.healthStatus == ModelHealthStatus.WORKING),
                supportsTools = candidate.capabilities.supportsToolCalling
            )
            if (outcome.healthStatus == ModelHealthStatus.WORKING && !candidate.isHidden) {
                repo.preferTestedKey(candidate)
                repo.db.modelDao().setInMyModels(candidate.providerId, candidate.modelId, true)
            } else if (outcome.healthStatus == ModelHealthStatus.DEPRECATED ||
                outcome.healthStatus == ModelHealthStatus.FAILED ||
                outcome.healthStatus == ModelHealthStatus.ACCESS_DENIED ||
                outcome.healthStatus == ModelHealthStatus.PRICING_APPROVAL_REQUIRED
            ) {
                repo.db.modelDao().setInMyModels(candidate.providerId, candidate.modelId, false)
            }
        }
        recordAndReturn(candidate, mode, outcome)
    }

    private fun recordAndReturn(
        candidate: RouteCandidate,
        mode: TestingMode,
        outcome: SingleModelTestOutcome
    ): SingleModelTestOutcome {
        val entry = ModelTestLogEntry(
            providerId = candidate.providerId,
            providerName = candidate.providerName,
            modelId = candidate.modelId,
            status = outcome.healthStatus,
            latencyMs = outcome.latencyMs,
            mode = mode,
            note = outcome.errorSummary
        )
        _history.update { prev -> (listOf(entry) + prev).take(300) }
        return outcome
    }

    private suspend fun runQueueInternal(
        candidates: List<RouteCandidate>,
        mode: TestingMode,
        allowUnapprovedLimitedFree: Boolean,
        includeDeprecated: Boolean,
        maxBudget: Int?
    ) = withContext(Dispatchers.IO) {
        cancelled = false
        paused = false
        val batches = testBatches(candidates, includeDeprecated, maxBudget)
        val unique = batches.map { it.first() }
        val groups = batches.associateBy { it.first().providerId to it.first().modelId }

        if (unique.isEmpty()) {
            _progress.value = ModelTestProgress(isRunning = false, mode = mode, lastSummary = "No eligible chat models to test.")
            return@withContext
        }

        var tested = 0
        var skipped = 0
        var working = 0
        var rateLimited = 0
        var unavailable = 0
        var failed = 0
        var latencySum = 0L
        var latencyCount = 0
        var nextRetry: Long? = null
        val pausedQuotas = mutableSetOf<String>()
        val invalidKeys = mutableSetOf<String>()
        val adaptivePaceByQuota = mutableMapOf<String, Long>()

        _progress.value = ModelTestProgress(
            isRunning = true,
            mode = mode,
            totalEligible = unique.size
        )

        for (c in unique) {
            if (cancelled) break
            while (paused && !cancelled) delay(250)
            if (cancelled) break

            _progress.update {
                it.copy(currentProvider = c.providerName, currentModelId = c.modelId, testedCount = tested, skippedCount = skipped)
            }

            var result: SingleModelTestOutcome? = null
            var lastQuotaGroup = c.quotaGroup
            for (route in groups.getValue(c.providerId to c.modelId)) {
                if (cancelled) break
                lastQuotaGroup = route.quotaGroup
                if (route.credentialId in invalidKeys || route.quotaGroup in pausedQuotas ||
                    (route.cooldownUntilMillis ?: 0L) > System.currentTimeMillis()) continue

                val probe = testSingleCandidate(route, allowUnapprovedLimitedFree, mode)
                result = probe
                val prevPace = adaptivePaceByQuota[route.quotaGroup] ?: AdaptiveQueuePolicy.BASE_PACE_MS
                when (probe.healthStatus) {
                    ModelHealthStatus.INVALID_CREDENTIALS -> invalidKeys.add(route.credentialId)
                    ModelHealthStatus.RATE_LIMITED -> {
                        pausedQuotas.add(route.quotaGroup)
                        adaptivePaceByQuota[route.quotaGroup] = AdaptiveQueuePolicy.nextAdaptivePaceMs(prevPace, hadRateLimit = true)
                        val retryAt = System.currentTimeMillis() + AdaptiveQueuePolicy.computeBackoffMs(1, probe.retryAfterSeconds, 0.08)
                        nextRetry = if (nextRetry == null) retryAt else minOf(nextRetry!!, retryAt)
                    }
                    ModelHealthStatus.WORKING -> {
                        adaptivePaceByQuota[route.quotaGroup] = AdaptiveQueuePolicy.nextAdaptivePaceMs(prevPace, hadRateLimit = false)
                        break
                    }
                    ModelHealthStatus.ACCESS_DENIED, ModelHealthStatus.FAILED -> Unit
                    else -> break
                }
                if (probe.pauseNetworkAll) break
            }
            val outcome = result
            if (outcome == null) {
                skipped++
                _progress.update { it.copy(skippedCount = skipped, nextRetryMillis = nextRetry) }
                continue
            }
            tested++
            outcome.latencyMs?.let {
                if (outcome.healthStatus == ModelHealthStatus.WORKING) {
                    latencySum += it
                    latencyCount++
                }
            }
            when (outcome.healthStatus) {
                ModelHealthStatus.WORKING -> working++
                ModelHealthStatus.RATE_LIMITED -> rateLimited++
                ModelHealthStatus.TEMP_UNAVAILABLE -> unavailable++
                ModelHealthStatus.FAILED, ModelHealthStatus.DEPRECATED,
                ModelHealthStatus.ACCESS_DENIED, ModelHealthStatus.INVALID_CREDENTIALS -> failed++
                else -> {}
            }

            _progress.update {
                it.copy(
                    testedCount = tested,
                    skippedCount = skipped,
                    workingCount = working,
                    rateLimitedCount = rateLimited,
                    unavailableCount = unavailable,
                    failedCount = failed,
                    avgLatencyMs = if (latencyCount > 0) latencySum / latencyCount else null,
                    nextRetryMillis = nextRetry
                )
            }
            if (outcome.pauseNetworkAll) {
                _progress.update {
                    it.copy(isRunning = false, lastSummary = "Paused: no internet connection.")
                }
                return@withContext
            }
            delay(adaptivePaceByQuota[lastQuotaGroup] ?: AdaptiveQueuePolicy.BASE_PACE_MS)
        }

        val avgStr = if (latencyCount > 0) " · Avg ${latencySum / latencyCount}ms" else ""
        val remaining = (unique.size - tested).coerceAtLeast(0)
        _progress.update {
            it.copy(
                isRunning = false,
                isPaused = false,
                skippedCount = remaining,
                nextRetryMillis = nextRetry,
                lastSummary = "Tested $tested/${unique.size} · Remaining $remaining · Working: $working · Rate-limited: $rateLimited · Unavail: $unavailable · Failed: $failed$avgStr"
            )
        }
    }
}
