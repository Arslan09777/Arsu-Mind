package app.arsumind.android.providers

import app.arsumind.android.domain.ChatAttachmentInput
import app.arsumind.android.domain.ChatTurnMessage
import app.arsumind.android.domain.CostEvidence
import app.arsumind.android.domain.CostStatus
import app.arsumind.android.domain.CredentialStatus
import app.arsumind.android.domain.ModelCapabilities
import app.arsumind.android.domain.NormalizedApiError
import app.arsumind.android.domain.ProviderType
import app.arsumind.android.domain.StreamEvent
import app.arsumind.android.domain.TokenUsage
import kotlinx.coroutines.flow.Flow

data class DiscoveredModel(
    val modelId: String,
    val displayName: String,
    val contextLimit: Int,
    val capabilities: ModelCapabilities,
    val costEvidence: CostEvidence
)

data class AuthTestResult(
    val status: CredentialStatus,
    val models: List<DiscoveredModel> = emptyList(),
    val generationVerified: Boolean = false,
    val error: NormalizedApiError? = null,
    val note: String = ""
)

data class AdapterConfig(
    val providerId: String,
    val providerType: ProviderType,
    val baseUrl: String,
    val customHeaders: Map<String, String> = emptyMap(),
    val quotaGroup: String = providerId
)

data class StreamChatRequest(
    val turnId: String,
    val attemptId: String,
    val config: AdapterConfig,
    val apiKey: String,
    val modelId: String,
    val messages: List<ChatTurnMessage>,
    val maxOutputTokens: Int = 2048,
    val temperature: Double = 0.7,
    val loadAttachmentBytes: (ChatAttachmentInput) -> ByteArray? = { null }
)

interface ProviderAdapter {
    val version: Int get() = 1

    fun validateConfig(config: AdapterConfig): Result<String>

    suspend fun testAuth(
        config: AdapterConfig,
        apiKey: String
    ): AuthTestResult

    suspend fun listModels(
        config: AdapterConfig,
        apiKey: String
    ): Result<List<DiscoveredModel>>

    fun getCapabilities(providerType: ProviderType, modelId: String): ModelCapabilities

    fun classifyCost(
        config: AdapterConfig,
        modelId: String,
        accountScope: String,
        rawPricingHint: CostHint? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): CostEvidence

    fun streamChat(request: StreamChatRequest): Flow<StreamEvent>

    fun cancel(attemptId: String)

    fun normalizeError(httpCode: Int?, message: String?): NormalizedApiError

    fun parseUsage(rawJson: String): TokenUsage
}

data class CostHint(
    val promptPricePerToken: Double? = null,
    val completionPricePerToken: Double? = null,
    val imagePrice: Double? = null,
    val requestPrice: Double? = null,
    val hasPaidExtras: Boolean = false,
    val hasNegativePrice: Boolean = false,
    val source: String = "provider_metadata"
)

data class ProviderCostClassification(
    val status: CostStatus,
    val hardStopVerified: Boolean,
    val hasPaidExtrasRisk: Boolean,
    val notes: String
)
