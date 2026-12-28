package app.arsumind.android.domain

import androidx.room.withTransaction
import app.arsumind.android.BuildConfig
import app.arsumind.android.core.security.BackupCrypto
import app.arsumind.android.data.ArsuDatabase
import app.arsumind.android.data.AttachmentEntity
import app.arsumind.android.data.AttachmentStore
import app.arsumind.android.data.ChatEntity
import app.arsumind.android.data.MessageEntity
import app.arsumind.android.data.PreferencesStore
import app.arsumind.android.data.SafeSettingsSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class BackupPayload(
    val manifest: BackupManifestDto,
    val safeSettings: SafeSettingsSnapshot,
    val chats: List<ChatEntity>,
    val messages: List<MessageEntity>,
    val attachments: List<AttachmentEntity>,
    val attachmentBlobsBase64: Map<String, String> = emptyMap()
)

@Serializable
data class BackupManifestDto(
    val formatVersion: Int = 1,
    val appVersion: String,
    val appVersionCode: Int,
    val createdAtMillis: Long,
    val includesAttachments: Boolean,
    val chatCount: Int,
    val messageCount: Int,
    val bookmarkCount: Int
)

data class StagedBackup(
    val payload: BackupPayload,
    val duplicateChatIds: Int
)

/**
 * Portable password-encrypted backup & restore service.
 * NEVER exports API keys, temporary chats, or device Keystore secrets.
 * Verifies decryption & JSON integrity in staging before mutating database.
 */
class BackupService(
    private val db: ArsuDatabase,
    private val attachmentStore: AttachmentStore,
    private val preferencesStore: PreferencesStore
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    suspend fun createEncryptedBackup(
        passphrase: String,
        includeAttachments: Boolean
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            require(passphrase.length >= 8) { "Passphrase must be at least 8 characters" }
            val prefs = preferencesStore.preferencesFlow.first()
            val chats = db.chatDao().getAllChats().filter { it.mode != ChatMode.TEMPORARY.name }
            val chatIds = chats.map { it.id }.toSet()
            val messages = db.messageDao().getAll().filter { it.chatId in chatIds }
            val msgIds = messages.map { it.id }.toSet()
            val attachments = if (includeAttachments) {
                db.attachmentDao().getAll().filter { it.messageId in msgIds }
            } else emptyList()

            val blobs = if (includeAttachments) {
                buildMap {
                    attachments.forEach { att ->
                        attachmentStore.readBase64ForBackup(att.privateRef)?.let { b64 ->
                            put(att.privateRef, b64)
                        }
                    }
                }
            } else emptyMap()

            val payload = BackupPayload(
                manifest = BackupManifestDto(
                    formatVersion = BackupCrypto.FORMAT_VERSION,
                    appVersion = BuildConfig.VERSION_NAME,
                    appVersionCode = BuildConfig.VERSION_CODE,
                    createdAtMillis = System.currentTimeMillis(),
                    includesAttachments = includeAttachments,
                    chatCount = chats.size,
                    messageCount = messages.size,
                    bookmarkCount = messages.count { it.isBookmarked }
                ),
                safeSettings = SafeSettingsSnapshot(
                    languageId = prefs.language?.id ?: "EN",
                    themeModeId = prefs.themeMode.id,
                    screenshotProtection = prefs.screenshotProtection,
                    defaultMode = prefs.defaultMode,
                    reducedMotionHint = false
                ),
                chats = chats,
                messages = messages,
                attachments = attachments,
                attachmentBlobsBase64 = blobs
            )
            val plaintext = json.encodeToString(payload).toByteArray(Charsets.UTF_8)
            BackupCrypto.encrypt(plaintext, passphrase)
        }
    }

    suspend fun stageAndVerifyBackup(
        encryptedContainer: ByteArray,
        passphrase: String
    ): Result<StagedBackup> = withContext(Dispatchers.IO) {
        runCatching {
            val plain = BackupCrypto.decrypt(encryptedContainer, passphrase)
            val payload = json.decodeFromString<BackupPayload>(String(plain, Charsets.UTF_8))
            require(payload.manifest.formatVersion == BackupCrypto.FORMAT_VERSION) {
                "Unsupported backup version"
            }
            val chatIds = payload.chats.map { it.id }.toSet()
            require(payload.messages.all { it.chatId in chatIds }) {
                "Backup contains orphaned messages referencing missing chats"
            }
            val msgIds = payload.messages.map { it.id }.toSet()
            require(payload.attachments.all { it.messageId in msgIds }) {
                "Backup contains orphaned attachments referencing missing messages"
            }
            val existingIds = db.chatDao().getAllChats().map { it.id }.toSet()
            val dupes = payload.chats.count { it.id in existingIds }
            StagedBackup(payload = payload, duplicateChatIds = dupes)
        }
    }

    suspend fun commitRestore(
        staged: StagedBackup,
        replaceExisting: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val p = staged.payload
            val writtenRefs = mutableListOf<String>()
            try {
                db.withTransaction {
                    if (replaceExisting) {
                        db.chatDao().deleteAll()
                    }
                    p.chats.forEach { db.chatDao().upsert(it) }
                    db.messageDao().upsertAll(p.messages)
                    db.attachmentDao().upsertAll(p.attachments)
                }
                p.attachmentBlobsBase64.forEach { (ref, b64) ->
                    attachmentStore.restoreFromBackup(ref, b64)
                    writtenRefs.add(ref)
                }
                preferencesStore.applySafeSettings(p.safeSettings)
            } catch (e: Exception) {
                writtenRefs.forEach { attachmentStore.deleteRef(it) }
                throw e
            }
        }
    }
}
