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
    val isFake: Boolean = false,
    val isFreeDeveloperTier: Boolean = false,
    val requiresApiKey: Boolean = true
) {
    NVIDIA_NIM(
        id = "nvidia_nim",
        displayName = "NVIDIA NIM",
        initials = "NV",
        defaultBaseUrl = "https://integrate.api.nvidia.com/v1",
        officialKeyUrl = "https://build.nvidia.com/settings/api-keys",
        privacyPolicyUrl = "https://www.nvidia.com/en-us/about-nvidia/privacy-policy/",
        revokeKeyUrl = "https://build.nvidia.com/settings/api-keys",
        isFreeDeveloperTier = true
    ),
    OPENROUTER(
        id = "openrouter",
        displayName = "OpenRouter",
        initials = "OR",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        officialKeyUrl = "https://openrouter.ai/keys",
        privacyPolicyUrl = "https://openrouter.ai/privacy",
        revokeKeyUrl = "https://openrouter.ai/keys",
        isFreeDeveloperTier = true
    ),
    GEMINI(
        id = "gemini",
        displayName = "Gemini",
        initials = "GM",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        officialKeyUrl = "https://aistudio.google.com/apikey",
        privacyPolicyUrl = "https://ai.google.dev/gemini-api/terms",
        revokeKeyUrl = "https://aistudio.google.com/apikey",
        isFreeDeveloperTier = true
    ),
    GROQ(
        id = "groq",
        displayName = "Groq",
        initials = "GQ",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        officialKeyUrl = "https://console.groq.com/keys",
        privacyPolicyUrl = "https://groq.com/privacy-policy/",
        revokeKeyUrl = "https://console.groq.com/keys",
        isFreeDeveloperTier = true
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
    CEREBRAS(
        id = "cerebras",
        displayName = "Cerebras",
        initials = "CB",
        defaultBaseUrl = "https://api.cerebras.ai/v1",
        officialKeyUrl = "https://cloud.cerebras.ai/",
        privacyPolicyUrl = "https://www.cerebras.ai/privacy-policy",
        revokeKeyUrl = "https://cloud.cerebras.ai/",
        isFreeDeveloperTier = true
    ),
    MISTRAL(
        id = "mistral",
        displayName = "Mistral AI",
        initials = "MS",
        defaultBaseUrl = "https://api.mistral.ai/v1",
        officialKeyUrl = "https://console.mistral.ai/api-keys/",
        privacyPolicyUrl = "https://mistral.ai/terms/#privacy-policy",
        revokeKeyUrl = "https://console.mistral.ai/api-keys/",
        isFreeDeveloperTier = true
    ),
    HUGGINGFACE(
        id = "huggingface",
        displayName = "Hugging Face",
        initials = "HF",
        defaultBaseUrl = "https://router.huggingface.co/v1",
        officialKeyUrl = "https://huggingface.co/settings/tokens",
        privacyPolicyUrl = "https://huggingface.co/privacy",
        revokeKeyUrl = "https://huggingface.co/settings/tokens",
        isFreeDeveloperTier = true
    ),
    GITHUB_MODELS(
        id = "github_models",
        displayName = "GitHub Models",
        initials = "GH",
        defaultBaseUrl = "https://models.inference.ai.azure.com",
        officialKeyUrl = "https://github.com/settings/tokens",
        privacyPolicyUrl = "https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement",
        revokeKeyUrl = "https://github.com/settings/tokens",
        isFreeDeveloperTier = true
    ),
    TOGETHER(
        id = "together",
        displayName = "Together AI",
        initials = "TG",
        defaultBaseUrl = "https://api.together.xyz/v1",
        officialKeyUrl = "https://api.together.ai/settings/api-keys",
        privacyPolicyUrl = "https://www.together.ai/privacy",
        revokeKeyUrl = "https://api.together.ai/settings/api-keys",
        isFreeDeveloperTier = true
    ),
    OPENAI(
        id = "openai",
        displayName = "OpenAI",
        initials = "OA",
        defaultBaseUrl = "https://api.openai.com/v1",
        officialKeyUrl = "https://platform.openai.com/api-keys",
        privacyPolicyUrl = "https://openai.com/policies/privacy-policy/",
        revokeKeyUrl = "https://platform.openai.com/api-keys"
    ),
    ANTHROPIC(
        id = "anthropic",
        displayName = "Anthropic Claude",
        initials = "CL",
        defaultBaseUrl = "https://api.anthropic.com/v1",
        officialKeyUrl = "https://console.anthropic.com/settings/keys",
        privacyPolicyUrl = "https://www.anthropic.com/legal/privacy",
        revokeKeyUrl = "https://console.anthropic.com/settings/keys"
    ),
    OLLAMA(
        id = "ollama",
        displayName = "Ollama",
        initials = "OL",
        defaultBaseUrl = "https://localhost:11434/v1",
        officialKeyUrl = "https://ollama.com/download",
        privacyPolicyUrl = "https://ollama.com/privacy",
        revokeKeyUrl = "",
        isCustom = true,
        isFreeDeveloperTier = true,
        requiresApiKey = false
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

        val realProviders: List<ProviderType> = entries.filter { !it.isFake }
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
enum class ModelHealthStatus {
    WORKING,
    TESTING,
    NOT_TESTED,
    RATE_LIMITED,
    TEMP_UNAVAILABLE,
    INVALID_CREDENTIALS,
    ACCESS_DENIED,
    UNSUPPORTED_CAPABILITY,
    DEPRECATED,
    FAILED,
    PRICING_APPROVAL_REQUIRED,
    HIDDEN;

    val isEligibleForChatSelector: Boolean
        get() = this == WORKING

    val isUnavailableBucket: Boolean
        get() = this == FAILED ||
            this == TEMP_UNAVAILABLE ||
            this == RATE_LIMITED ||
            this == INVALID_CREDENTIALS ||
            this == ACCESS_DENIED ||
            this == UNSUPPORTED_CAPABILITY ||
            this == DEPRECATED ||
            this == PRICING_APPROVAL_REQUIRED
}

@Serializable
enum class ModelCapabilityCategory {
    CHAT,
    VISION,
    REASONING,
    CODING,
    EMBEDDINGS,
    RERANKING,
    TRANSLATION,
    OCR,
    SPEECH_TO_TEXT,
    TEXT_TO_SPEECH,
    IMAGE_GENERATION,
    MODERATION,
    AUDIO,
    VIDEO,
    SPECIALIZED;

    val isChatCompatible: Boolean
        get() = this == CHAT || this == VISION || this == REASONING || this == CODING || this == TRANSLATION
}

@Serializable
data class ModelAccessPolicy(
    val enableFreeModels: Boolean = true,
    val enableLimitedFreeModels: Boolean = true,
    val includeNvidiaNimModels: Boolean = true,
    val includeFreeDeveloperApis: Boolean = true,
    val autoModelDiscovery: Boolean = true,
    val autoModelTesting: Boolean = true,
    val showWorkingModelsOnly: Boolean = false,
    val allowPaidModels: Boolean = false,
    val allowPaidFallback: Boolean = false,
    val allowUnknownCostModels: Boolean = false,
    val selectedModelsOnlyRouting: Boolean = false
)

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
    val isEmbeddingOnly: Boolean = false,
    val supportsReasoning: Boolean = false,
    val supportsCoding: Boolean = false,
    val supportsStructuredOutput: Boolean = false,
    val supportsToolCalling: Boolean = false,
    val categories: Set<ModelCapabilityCategory> = setOf(ModelCapabilityCategory.CHAT)
) {
    val isChatCompatible: Boolean
        get() = !isEmbeddingOnly && supportsText && categories.any { it.isChatCompatible }
}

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
    val customHeaders: Map<String, String> = emptyMap(),
    val healthStatus: ModelHealthStatus = ModelHealthStatus.NOT_TESTED,
    val isHidden: Boolean = false,
    val isPinned: Boolean = false,
    val inMyModels: Boolean = true,
    val modelAllowInAuto: Boolean = true,
    val userApprovedLimitedFree: Boolean = false,
    val lastTestedMillis: Long? = null,
    val lastTestError: String = ""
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
    const val CONNECT_TIMEOUT_SEC = 30L
    const val STREAM_IDLE_TIMEOUT_SEC = 120L
    const val MAX_ATTEMPTS_PER_TURN = 3
    const val MAX_IMAGE_BYTES = 8L * 1024L * 1024L // 8 MB safe cap
    const val TRASH_RETENTION_MS = 30L * 24L * 60L * 60L * 1000L // 30 days
}
