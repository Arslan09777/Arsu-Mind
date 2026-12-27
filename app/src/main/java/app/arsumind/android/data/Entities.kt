package app.arsumind.android.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Entity(tableName = "providers")
data class ProviderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val baseUrl: String,
    val adapterType: String,
    val enabled: Boolean,
    val allowInAuto: Boolean,
    val allowText: Boolean,
    val allowContext: Boolean,
    val allowImages: Boolean,
    val customHeadersJson: String = "{}",
    val lastModelsSyncMillis: Long? = null
)

@Entity(
    tableName = "credentials",
    foreignKeys = [
        ForeignKey(
            entity = ProviderEntity::class,
            parentColumns = ["id"],
            childColumns = ["providerId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("providerId"), Index("quotaGroup")]
)
data class CredentialEntity(
    @PrimaryKey val id: String,
    val providerId: String,
    val alias: String,
    val maskedLastFour: String,
    val vaultRef: String,
    val quotaGroup: String,
    val enabled: Boolean,
    val status: String,
    val lastTestedMillis: Long? = null,
    val lastTestNote: String = "",
    val boundHost: String = "",
    val keyFingerprint: String = ""
)

@Entity(
    tableName = "cost_evidence",
    indices = [Index(value = ["providerId", "modelId"])]
)
data class CostEvidenceEntity(
    @PrimaryKey val id: String,
    val providerId: String,
    val modelId: String,
    val accountScope: String,
    val route: String,
    val source: String,
    val checkedAtMillis: Long,
    val expiresAtMillis: Long,
    val status: String,
    val hardStopVerified: Boolean,
    val hasPaidExtrasRisk: Boolean,
    val notes: String = ""
)

@Entity(
    tableName = "models",
    primaryKeys = ["providerId", "modelId"],
    foreignKeys = [
        ForeignKey(
            entity = ProviderEntity::class,
            parentColumns = ["id"],
            childColumns = ["providerId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("providerId"), Index("costEvidenceId")]
)
data class ModelEntity(
    val providerId: String,
    val modelId: String,
    val displayName: String,
    val supportsText: Boolean,
    val supportsVision: Boolean,
    val supportsStreaming: Boolean,
    val contextLimit: Int,
    val costEvidenceId: String?,
    val isFavorite: Boolean = false,
    val isRetired: Boolean = false,
    val isManual: Boolean = false,
    val updatedAtMillis: Long = 0L,
    val healthStatus: String = "NOT_TESTED",
    val lastTestedMillis: Long? = null,
    val lastTestError: String = "",
    val lastLatencyMs: Long? = null,
    val lastFirstTokenMs: Long? = null,
    val successCount: Int = 0,
    val failureCount: Int = 0,
    val isHidden: Boolean = false,
    val isPinned: Boolean = false,
    val inMyModels: Boolean = true,
    val allowInAuto: Boolean = true,
    val customDisplayName: String? = null,
    val capabilitiesCsv: String = "CHAT",
    val userApprovedLimitedFree: Boolean = false,
    val supportsStructuredOutput: Boolean = false,
    val supportsToolCalling: Boolean = false
)

@Serializable
@Entity(
    tableName = "chats",
    indices = [Index("updatedAtMillis"), Index("deletedAtMillis"), Index("archived")]
)
data class ChatEntity(
    @PrimaryKey val id: String,
    val title: String,
    val mode: String, // AUTO, MANUAL, OFFLINE_DEMO
    val pinnedProviderId: String? = null,
    val pinnedCredentialId: String? = null,
    val pinnedModelId: String? = null,
    val isPinned: Boolean = false,
    val archived: Boolean = false,
    val projectId: String? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val deletedAtMillis: Long? = null
)

@Serializable
@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatEntity::class,
            parentColumns = ["id"],
            childColumns = ["chatId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("chatId"), Index("parentId"), Index("createdAtMillis")]
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val chatId: String,
    val parentId: String? = null,
    val role: String, // USER, ASSISTANT, SYSTEM
    val content: String,
    val state: String, // TurnState name
    val providerName: String? = null,
    val providerId: String? = null,
    val modelId: String? = null,
    val costStatus: String? = null,
    val latencyMs: Long? = null,
    val firstTokenMs: Long? = null,
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val totalTokens: Int? = null,
    val tokenSource: String = "UNKNOWN",
    val switchReason: String? = null,
    val omittedContextCount: Int = 0,
    val isBookmarked: Boolean = false,
    val isActiveBranch: Boolean = true,
    val errorSummary: String? = null,
    val createdAtMillis: Long
)

@Serializable
@Entity(
    tableName = "attachments",
    foreignKeys = [
        ForeignKey(
            entity = MessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["messageId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("messageId")]
)
data class AttachmentEntity(
    @PrimaryKey val id: String,
    val messageId: String,
    val privateRef: String,
    val mimeType: String,
    val sizeBytes: Long,
    val width: Int = 0,
    val height: Int = 0,
    val consentScope: String = ""
)

@Entity(
    tableName = "attempts",
    indices = [Index("turnId"), Index("providerId"), Index("quotaGroup"), Index("startedAtMillis")]
)
data class AttemptEntity(
    @PrimaryKey val id: String,
    val turnId: String,
    val providerId: String,
    val modelId: String,
    val quotaGroup: String,
    val route: String,
    val status: String, // SUCCESS, FAILED, CANCELLED, BLOCKED
    val errorKind: String? = null,
    val startedAtMillis: Long,
    val latencyMs: Long? = null,
    val firstTokenMs: Long? = null,
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val totalTokens: Int? = null,
    val estimatedCostUsd: Double? = null,
    val tokenSource: String = "UNKNOWN"
)

@Entity(tableName = "rate_limits")
data class RateLimitEntity(
    @PrimaryKey val quotaGroup: String,
    val remainingRequests: Int? = null,
    val remainingTokens: Int? = null,
    val resetAtMillis: Long? = null,
    val cooldownUntilMillis: Long? = null,
    val updatedAtMillis: Long
)

@Serializable
@Entity(
    tableName = "generated_files",
    indices = [Index("chatId"), Index("category"), Index("deletedAtMillis")]
)
data class GeneratedFileEntity(
    @PrimaryKey val id: String,
    val chatId: String? = null,
    val messageId: String? = null,
    val parentFileId: String? = null,
    val version: Int = 1,
    val name: String,
    val category: String, // EXCEL, PDF, WORD, PRESENTATION, IMAGE, CSV, CODE, ZIP
    val mimeType: String,
    val filePath: String,
    val sizeBytes: Long,
    val isFavorite: Boolean = false,
    val deletedAtMillis: Long? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Serializable
@Entity(tableName = "business_profiles")
data class BusinessProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val website: String = "",
    val gstNumber: String = "",
    val brandColorHex: String = "#A99BFF",
    val isDefault: Boolean = false,
    val createdAtMillis: Long
)
