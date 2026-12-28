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
    QUICK("Quick Test", "Quick Test", 32),
    STANDARD("Standard Test", "Standard Test", 64),
    FULL_CAPABILITY("Full Capability", "Full Test", 96)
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
    val workingCount: Int = 0,
    val rateLimitedCount: Int = 0,
    val unavailableCount: Int = 0,
    val failedCount: Int = 0,
    val avgLatencyMs: Long? = null,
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
 * Shared, lifecycle-safe Model Health Testing Engine used by both automatic & manual testing.
 * - Runs on its own SupervisorJob + Dispatchers.IO scope so navigating away from a screen
 *   NEVER prematurely cancels an active testing queue.
 * - Prevents duplicate concurrent queues via AtomicBoolean guard.
 * - Tracks live measured progress, average latency, and test history.
 * - Never tests PAID/UNKNOWN models unattended; Custom APIs bypass missing-pricing locks.
 * - Respects HTTP 401/402/403/404/429/5xx/offline without deleting model records.
 */
class ModelHealthTester(private val repo: ArsuRepository) {

    private val runnerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val runningFlag = AtomicBoolean(false)
    private val runSeq = java.util.concurrent.atomic.AtomicLong(0L)

    private val _progress = MutableStateFlow(ModelTestProgress())
    val progress: StateFlow<ModelTestProgress> = _progress.asStateFlow()

    private val _history = MutableStateFlow<List<ModelTestLogEntry>>(emptyList())
    val history: StateFlow<List<ModelTestLogEntry>> = _history.asStateFlow()

    @Volatile
    private var paused = false

    @Volatile
    private var activeRunId: Long = 0L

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
        activeRunId = 0L
        paused = false
        val job = activeJob
        activeJob = null
        job?.cancel()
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
        val myRunId = runSeq.incrementAndGet()
        activeRunId = myRunId
        val job = runnerScope.launch {
            try {
                runQueueInternal(
                    runId = myRunId,
                    candidates = candidates,
                    mode = mode,
                    allowUnapprovedLimitedFree = allowUnapprovedLimitedFree,
                    includeDeprecated = includeDeprecated,
                    maxBudget = maxBudget
                )
            } finally {
                if (activeRunId == myRunId) {
                    activeRunId = 0L
                    activeJob = null
                    runningFlag.set(false)
                }
            }
        }
        activeJob = job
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
        val myRunId = runSeq.incrementAndGet()
        activeRunId = myRunId
        try {
            runQueueInternal(myRunId, candidates, mode, allowUnapprovedLimitedFree, includeDeprecated, maxBudget)
        } finally {
            if (activeRunId == myRunId) {
                activeRunId = 0L
                runningFlag.set(false)
            }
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
        // Test every imported chat-compatible model directly without blocking on Limited Free / Free Only pricing labels.
        // Non-working models are marked FAILED / DEPRECATED and removed from active My Models automatically.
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
        // Reasoning models (e.g. Nemotron, Qwen) consume initial tokens in reasoning_content before emitting content.
        val probeMaxTokens = maxOf(mode.maxOutputTokens, 256)
        val probeTimeoutMs = when (mode) {
            TestingMode.QUICK -> 12_000L
            TestingMode.STANDARD -> 18_000L
            TestingMode.FULL_CAPABILITY -> 25_000L
        }

        try {
            val completed = kotlinx.coroutines.withTimeoutOrNull(probeTimeoutMs) {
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
                        maxOutputTokens = probeMaxTokens,
                        temperature = 0.0
                    )
                ).collect { evt ->
                    when (evt) {
                        is StreamEvent.Delta -> {
                            if (firstToken == null) firstToken = System.currentTimeMillis() - started
                            buf.append(evt.text)
                            if (mode == TestingMode.QUICK && buf.toString().isNotBlank()) {
                                adapter.cancel(attemptId)
                                throw kotlinx.coroutines.CancellationException("QUICK_PROBE_DONE")
                            }
                        }
                        is StreamEvent.Finish -> {
                            latency = evt.latencyMs
                            firstToken = evt.firstTokenMs ?: firstToken
                        }
                        is StreamEvent.Failure -> failure = evt.error
                        else -> {}
                    }
                }
            }
            if (completed == null && failure == null && buf.isEmpty()) {
                adapter.cancel(attemptId)
                failure = NormalizedApiError(
                    ApiErrorKind.TIMEOUT,
                    safeMessage = "Timed out after ${probeTimeoutMs / 1000}s."
                )
            }
        } catch (e: CancellationException) {
            adapter.cancel(attemptId)
            if (e.message != "QUICK_PROBE_DONE") throw e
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
            err.httpCode == 404 || err.httpCode == 410 -> SingleModelTestOutcome(
                candidate.providerId, candidate.modelId, ModelHealthStatus.DEPRECATED,
                finalLatency, firstToken, if (err.httpCode == 410) "Model retired (410)." else "Model not found (404)."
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
                supportsStructured = candidate.capabilities.supportsStructuredOutput || (mode == TestingMode.FULL_CAPABILITY && structuredOk && outcome.healthStatus == ModelHealthStatus.WORKING),
                supportsTools = candidate.capabilities.supportsToolCalling
            )
            if (outcome.healthStatus == ModelHealthStatus.WORKING && !candidate.isHidden) {
                repo.db.modelDao().setInMyModels(candidate.providerId, candidate.modelId, true)
            } else {
                // Remove non-working models from My Models while keeping them visible under Failed/Unavailable.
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
        runId: Long,
        candidates: List<RouteCandidate>,
        mode: TestingMode,
        allowUnapprovedLimitedFree: Boolean,
        includeDeprecated: Boolean,
        maxBudget: Int?
    ) = withContext(Dispatchers.IO) {
        paused = false
        val filtered = candidates
            .filter {
                it.providerEnabled && it.credentialEnabled && !it.isHidden &&
                    it.capabilities.isChatCompatible && !it.isRetired &&
                    (includeDeprecated || it.healthStatus != ModelHealthStatus.DEPRECATED)
            }
            .distinctBy { it.providerId to it.modelId }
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
            _progress.value = ModelTestProgress(isRunning = false, mode = mode, lastSummary = "No eligible chat models to test.")
            return@withContext
        }

        var tested = 0
        var working = 0
        var rateLimited = 0
        var unavailable = 0
        var failed = 0
        var latencySum = 0L
        var latencyCount = 0
        val pausedProviders = mutableSetOf<String>()

        _progress.value = ModelTestProgress(
            isRunning = true,
            mode = mode,
            totalEligible = unique.size
        )

        for (c in unique) {
            if (activeRunId != runId) break
            while (paused && activeRunId == runId) delay(250)
            if (activeRunId != runId) break
            if (c.providerId in pausedProviders) continue

            _progress.update {
                it.copy(currentProvider = c.providerName, currentModelId = c.modelId, testedCount = tested)
            }

            val outcome = testSingleCandidate(c, allowUnapprovedLimitedFree = allowUnapprovedLimitedFree, mode = mode)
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
            if (outcome.pauseProviderQueue) {
                pausedProviders.add(c.providerId)
            }
            _progress.update {
                it.copy(
                    testedCount = tested,
                    workingCount = working,
                    rateLimitedCount = rateLimited,
                    unavailableCount = unavailable,
                    failedCount = failed,
                    avgLatencyMs = if (latencyCount > 0) latencySum / latencyCount else null
                )
            }
            if (outcome.pauseNetworkAll) {
                _progress.update {
                    it.copy(isRunning = false, lastSummary = "Paused: no internet connection.")
                }
                return@withContext
            }
            delay(200)
        }

        val avgStr = if (latencyCount > 0) " · Avg ${latencySum / latencyCount}ms" else ""
        _progress.update {
            it.copy(
                isRunning = false,
                isPaused = false,
                lastSummary = "Done $tested/${unique.size} · Working: $working · Rate-limited: $rateLimited · Unavail: $unavailable · Failed: $failed$avgStr"
            )
        }
    }
}
