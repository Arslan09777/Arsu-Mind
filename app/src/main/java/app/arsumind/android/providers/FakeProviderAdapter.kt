package app.arsumind.android.providers

import app.arsumind.android.domain.Constants
import app.arsumind.android.domain.CostEvidence
import app.arsumind.android.domain.CostStatus
import app.arsumind.android.domain.CredentialStatus
import app.arsumind.android.domain.ModelCapabilities
import app.arsumind.android.domain.NormalizedApiError
import app.arsumind.android.domain.ApiErrorKind
import app.arsumind.android.domain.ProviderType
import app.arsumind.android.domain.StreamEvent
import app.arsumind.android.domain.TokenUsage
import app.arsumind.android.domain.UsageSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Clearly-labeled offline demo adapter (no network calls, never pretends to be a live cloud AI).
 */
class FakeProviderAdapter : ProviderAdapter {
    private val cancelled = ConcurrentHashMap<String, AtomicBoolean>()

    override fun validateConfig(config: AdapterConfig): Result<String> =
        Result.success("local://demo")

    override suspend fun testAuth(config: AdapterConfig, apiKey: String): AuthTestResult =
        AuthTestResult(
            status = CredentialStatus.KEY_ACCEPTED,
            models = listModels(config, apiKey).getOrDefault(emptyList()),
            generationVerified = true,
            note = "Offline demo adapter ready (no network call)."
        )

    override suspend fun listModels(config: AdapterConfig, apiKey: String): Result<List<DiscoveredModel>> {
        val now = System.currentTimeMillis()
        return Result.success(
            listOf(
                DiscoveredModel(
                    modelId = "local-demo-preview",
                    displayName = "Offline Demo (Not AI)",
                    contextLimit = 32_768,
                    capabilities = ModelCapabilities(supportsText = true, supportsVision = false),
                    costEvidence = classifyCost(config, "local-demo-preview", "local", null, now)
                )
            )
        )
    }

    override fun getCapabilities(providerType: ProviderType, modelId: String): ModelCapabilities =
        ModelCapabilities(supportsText = true, supportsVision = false, supportsStreaming = true)

    override fun classifyCost(
        config: AdapterConfig,
        modelId: String,
        accountScope: String,
        rawPricingHint: CostHint?,
        nowMillis: Long
    ): CostEvidence = CostEvidence(
        id = "ev_local_demo",
        providerId = config.providerId,
        modelId = modelId,
        accountScope = "local",
        route = "local://demo",
        source = "on_device_demo",
        checkedAtMillis = nowMillis,
        expiresAtMillis = nowMillis + Constants.MAX_EVIDENCE_AGE_MS,
        status = CostStatus.LOCAL,
        hardStopVerified = true,
        notes = "Local demo preview — zero network usage."
    )

    override fun streamChat(request: StreamChatRequest): Flow<StreamEvent> = flow {
        val flag = AtomicBoolean(false)
        cancelled[request.attemptId] = flag
        val start = System.currentTimeMillis()
        emit(StreamEvent.Start(request.modelId, "local://demo"))
        val demoText = "[Offline Demo — Not a live AI]\n\n" +
            "Your message was kept strictly on this device with zero network requests. " +
            "Add an API key in **Settings → API keys** to connect OpenRouter, Gemini, Groq, NVIDIA NIM, DeepSeek, or a custom HTTPS endpoint.\n\n" +
            "```kotlin\n// Strict Free Mode is ON by default\nval costStatus = CostStatus.VERIFIED_FREE\n```"
        val chunks = demoText.chunked(24)
        for (chunk in chunks) {
            if (flag.get()) break
            emit(StreamEvent.Delta(chunk))
            delay(18)
        }
        if (!flag.get()) {
            emit(StreamEvent.Usage(TokenUsage(0, 0, 0, 0.0, UsageSource.ESTIMATED)))
            emit(StreamEvent.Finish("stop", System.currentTimeMillis() - start, 18L))
        }
        cancelled.remove(request.attemptId)
    }

    override fun cancel(attemptId: String) {
        cancelled[attemptId]?.set(true)
    }

    override fun normalizeError(httpCode: Int?, message: String?): NormalizedApiError =
        NormalizedApiError(ApiErrorKind.UNKNOWN, safeMessage = message ?: "Demo error")

    override fun parseUsage(rawJson: String): TokenUsage = TokenUsage(source = UsageSource.UNKNOWN)
}
