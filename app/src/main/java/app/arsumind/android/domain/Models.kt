package app.arsumind.android.domain

import kotlinx.serialization.Serializable

enum class ProviderType(
    val id: String,
    val displayName: String,
    val initials: String,
    val defaultBaseUrl: String,
    val officialKeyUrl: String,
    val privacyPolicyUrl: String,
    val revokeKeyUrl: String,
    val isCustom: Boolean = false,
    val isFake: Boolean = false
) {
    OPENROUTER(
        id = "openrouter",
        displayName = "OpenRouter",
        initials = "OR",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        officialKeyUrl = "https://openrouter.ai/keys",
        privacyPolicyUrl = "https://openrouter.ai/privacy",
        revokeKeyUrl = "https://openrouter.ai/keys"
    ),
    GEMINI(
        id = "gemini",
        displayName = "Gemini",
        initials = "GM",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        officialKeyUrl = "https://aistudio.google.com/apikey",
        privacyPolicyUrl = "https://ai.google.dev/gemini-api/terms",
        revokeKeyUrl = "https://aistudio.google.com/apikey"
    ),
    GROQ(
        id = "groq",
        displayName = "Groq",
        initials = "GQ",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        officialKeyUrl = "https://console.groq.com/keys",
        privacyPolicyUrl = "https://groq.com/privacy-policy/",
        revokeKeyUrl = "https://console.groq.com/keys"
    ),
    NVIDIA_NIM(
        id = "nvidia_nim",
        displayName = "NVIDIA NIM",
        initials = "NV",
        defaultBaseUrl = "https://integrate.api.nvidia.com/v1",
        officialKeyUrl = "https://build.nvidia.com/settings/api-keys",
        privacyPolicyUrl = "https://www.nvidia.com/en-us/about-nvidia/privacy-policy/",
        revokeKeyUrl = "https://build.nvidia.com/settings/api-keys"
    ),
    DEEPSEEK(
        id = "deepseek",
        displayName = "DeepSeek",
        initials = "DS",
        defaultBaseUrl = "https://api.deepseek.com/v1",
        officialKeyUrl = "https://platform.deepseek.com/api_keys",
        privacyPolicyUrl = "https://cdn.deepseek.com/policies/en-US/deepseek-privacy-policy.html",
        revokeKeyUrl = "https://platform.deepseek.com/api_keys"
    ),
    CUSTOM(
        id = "custom",
        displayName = "Custom HTTPS",
        initials = "CU",
        defaultBaseUrl = "",
        officialKeyUrl = "",
        privacyPolicyUrl = "",
        revokeKeyUrl = "",
        isCustom = true
    ),
    FAKE(
        id = "fake",
        displayName = "Local Demo",
        initials = "LD",
        defaultBaseUrl = "https://demo.local/v1",
        officialKeyUrl = "",
        privacyPolicyUrl = "",
        revokeKeyUrl = "",
        isFake = true
    );

    companion object {
        fun fromId(id: String): ProviderType =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: CUSTOM

        val realProviders: List<ProviderType> = listOf(OPENROUTER, GEMINI, GROQ, NVIDIA_NIM, DEEPSEEK, CUSTOM)
    }
}

@Serializable
enum class CostStatus {
    VERIFIED_FREE,
    LIMITED_FREE,
    PAID,
    UNKNOWN,
    LOCAL
}

@Serializable
enum class UsageSource {
    PROVIDER,
    ESTIMATED,
    UNKNOWN
}

@Serializable
enum class ChatMode {
    AUTO,
    MANUAL,
    TEMPORARY,
    OFFLINE_DEMO
}

@Serializable
enum class TurnState {
    CHECKING,
    CONNECTING,
    STREAMING,
    COMPLETE,
    WAITING_FOR_CONSENT,
    STOPPED,
    INTERRUPTED,
    BLOCKED
}

@Serializable
enum class MessageRole {
    SYSTEM,
    USER,
    ASSISTANT
}

@Serializable
enum class CredentialStatus {
    UNVERIFIED,
    TESTING,
    LIST_LOADED_KEY_UNVERIFIED,
    KEY_ACCEPTED,
    GENERATION_VERIFIED,
    REJECTED,
    ACCESS_DENIED,
    RATE_LIMITED,
    NETWORK_ERROR,
    SERVER_ERROR,
    DETACHED_HOST_CHANGED
}

@Serializable
data class ConsentScope(
    val allowInAuto: Boolean = false,
    val allowText: Boolean = false,
    val allowContext: Boolean = false,
    val allowImages: Boolean = false
)

@Serializable
data class ModelCapabilities(
    val supportsText: Boolean = true,
    val supportsVision: Boolean = false,
    val supportsStreaming: Boolean = true,
    val supportsSystemRole: Boolean = true,
    val isEmbeddingOnly: Boolean = false
)

@Serializable
data class CostEvidence(
    val id: String,
    val providerId: String,
    val modelId: String,
    val accountScope: String,
    val route: String,
    val source: String,
    val checkedAtMillis: Long,
    val expiresAtMillis: Long,
    val status: CostStatus,
    val hardStopVerified: Boolean = false,
    val hasPaidExtrasRisk: Boolean = false,
    val notes: String = ""
) {
    fun isExpired(nowMillis: Long): Boolean = nowMillis >= expiresAtMillis
}

@Serializable
data class TokenUsage(
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val totalTokens: Int? = null,
    val estimatedCostUsd: Double? = null,
    val source: UsageSource = UsageSource.UNKNOWN
)

@Serializable
data class RateLimitSnapshot(
    val quotaGroup: String,
    val remainingRequests: Int? = null,
    val remainingTokens: Int? = null,
    val resetAtMillis: Long? = null,
    val retryAfterSeconds: Long? = null,
    val observedAtMillis: Long = System.currentTimeMillis()
)

data class RouteCandidate(
    val providerId: String,
    val providerType: ProviderType,
    val providerName: String,
    val baseUrl: String,
    val credentialId: String,
    val credentialAlias: String,
    val vaultRef: String,
    val quotaGroup: String,
    val modelId: String,
    val modelDisplayName: String,
    val capabilities: ModelCapabilities,
    val contextLimit: Int,
    val costEvidence: CostEvidence?,
    val consent: ConsentScope,
    val providerEnabled: Boolean,
    val credentialEnabled: Boolean,
    val isFavorite: Boolean = false,
    val isRetired: Boolean = false,
    val recentSuccessRate: Double? = null,
    val avgFirstTokenMs: Double? = null,
    val cooldownUntilMillis: Long? = null,
    val customHeaders: Map<String, String> = emptyMap()
)

data class ChatAttachmentInput(
    val id: String,
    val privateRef: String,
    val mimeType: String,
    val sizeBytes: Long,
    val estimatedTokens: Int = 800,
    val width: Int = 0,
    val height: Int = 0
)

data class ChatTurnMessage(
    val role: MessageRole,
    val content: String,
    val attachments: List<ChatAttachmentInput> = emptyList()
)

sealed interface StreamEvent {
    data class Start(val modelId: String, val route: String) : StreamEvent
    data class Delta(val text: String) : StreamEvent
    data class Usage(val usage: TokenUsage, val rateLimit: RateLimitSnapshot? = null) : StreamEvent
    data class Finish(val finishReason: String, val latencyMs: Long, val firstTokenMs: Long?) : StreamEvent
    data class Failure(val error: NormalizedApiError) : StreamEvent
}

enum class ApiErrorKind {
    OFFLINE,
    TIMEOUT,
    UNAUTHORIZED_401,
    FORBIDDEN_403,
    RATE_LIMITED_429,
    INVALID_INPUT_400,
    PAYLOAD_TOO_LARGE_413,
    SERVER_5XX,
    SAFETY_REFUSAL,
    CANCELLED,
    INCOMPLETE_STREAM,
    REDIRECT_BLOCKED,
    POLICY_BLOCKED,
    INTERNAL_ERROR,
    UNKNOWN
}

data class NormalizedApiError(
    val kind: ApiErrorKind,
    val httpCode: Int? = null,
    val retryAfterSeconds: Long? = null,
    val safeMessage: String,
    val isRetryablePreOutput: Boolean = false
)

data class DiagnosticEvent(
    val timestampMillis: Long,
    val tag: String,
    val message: String
)

data class BackupManifest(
    val formatVersion: Int = 1,
    val appVersion: String,
    val appVersionCode: Int,
    val createdAtMillis: Long,
    val includesAttachments: Boolean,
    val chatCount: Int,
    val messageCount: Int,
    val bookmarkCount: Int
)

object Constants {
    const val MAX_EVIDENCE_AGE_MS = 24L * 60L * 60L * 1000L // 24 hours
    const val CONNECT_TIMEOUT_SEC = 15L
    const val STREAM_IDLE_TIMEOUT_SEC = 60L
    const val MAX_ATTEMPTS_PER_TURN = 3
    const val MAX_IMAGE_BYTES = 8L * 1024L * 1024L // 8 MB safe cap
    const val TRASH_RETENTION_MS = 30L * 24L * 60L * 60L * 1000L // 30 days
}
