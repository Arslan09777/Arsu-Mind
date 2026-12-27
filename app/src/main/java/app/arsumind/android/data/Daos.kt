package app.arsumind.android.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ProviderDao {
    @Query("SELECT * FROM providers ORDER BY name ASC")
    fun observeAll(): Flow<List<ProviderEntity>>

    @Query("SELECT * FROM providers")
    suspend fun getAll(): List<ProviderEntity>

    @Query("SELECT * FROM providers WHERE id = :id")
    suspend fun getById(id: String): ProviderEntity?

    // Uses SQLite ON CONFLICT DO UPDATE (never DELETE+INSERT), preventing ON DELETE CASCADE on credentials & models.
    @Upsert
    suspend fun upsert(entity: ProviderEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: ProviderEntity)

    @Query("UPDATE providers SET lastModelsSyncMillis = :syncMillis WHERE id = :id")
    suspend fun updateLastSync(id: String, syncMillis: Long)

    @Query(
        "UPDATE providers SET allowInAuto = :allowInAuto, allowText = :allowText, " +
            "allowContext = :allowContext, allowImages = :allowImages WHERE id = :id"
    )
    suspend fun updateConsent(
        id: String,
        allowInAuto: Boolean,
        allowText: Boolean,
        allowContext: Boolean,
        allowImages: Boolean
    )

    @Query("DELETE FROM providers WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface CredentialDao {
    @Query("SELECT * FROM credentials ORDER BY alias ASC")
    fun observeAll(): Flow<List<CredentialEntity>>

    @Query("SELECT * FROM credentials")
    suspend fun getAll(): List<CredentialEntity>

    @Query("SELECT * FROM credentials WHERE id = :id")
    suspend fun getById(id: String): CredentialEntity?

    @Query("SELECT * FROM credentials WHERE providerId = :providerId")
    suspend fun getForProvider(providerId: String): List<CredentialEntity>

    @Upsert
    suspend fun upsert(entity: CredentialEntity)

    @Query("UPDATE credentials SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query(
        "UPDATE credentials SET status = :status, lastTestedMillis = :lastTestedMillis, " +
            "lastTestNote = :lastTestNote WHERE id = :id"
    )
    suspend fun updateTestStatus(
        id: String,
        status: String,
        lastTestedMillis: Long,
        lastTestNote: String
    )

    @Query("DELETE FROM credentials WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ModelDao {
    @Query("SELECT * FROM models ORDER BY isFavorite DESC, isRetired ASC, displayName ASC")
    fun observeAll(): Flow<List<ModelEntity>>

    @Query("SELECT * FROM models")
    suspend fun getAll(): List<ModelEntity>

    @Query("SELECT * FROM models WHERE providerId = :providerId")
    suspend fun getForProvider(providerId: String): List<ModelEntity>

    @Upsert
    suspend fun upsertAll(models: List<ModelEntity>)

    @Upsert
    suspend fun upsert(model: ModelEntity)

    @Query("UPDATE models SET isFavorite = :favorite WHERE providerId = :providerId AND modelId = :modelId")
    suspend fun setFavorite(providerId: String, modelId: String, favorite: Boolean)

    @Query("UPDATE models SET isHidden = :hidden WHERE providerId = :providerId AND modelId = :modelId")
    suspend fun setHidden(providerId: String, modelId: String, hidden: Boolean)

    @Query("UPDATE models SET isPinned = :pinned WHERE providerId = :providerId AND modelId = :modelId")
    suspend fun setPinned(providerId: String, modelId: String, pinned: Boolean)

    @Query("UPDATE models SET inMyModels = :inMyModels WHERE providerId = :providerId AND modelId = :modelId")
    suspend fun setInMyModels(providerId: String, modelId: String, inMyModels: Boolean)

    @Query("UPDATE models SET allowInAuto = :allow WHERE providerId = :providerId AND modelId = :modelId")
    suspend fun setAllowInAuto(providerId: String, modelId: String, allow: Boolean)

    @Query("UPDATE models SET customDisplayName = :name WHERE providerId = :providerId AND modelId = :modelId")
    suspend fun setCustomDisplayName(providerId: String, modelId: String, name: String?)

    @Query("UPDATE models SET userApprovedLimitedFree = :approved WHERE providerId = :providerId AND modelId = :modelId")
    suspend fun setUserApprovedLimitedFree(providerId: String, modelId: String, approved: Boolean)

    @Query("UPDATE models SET userApprovedLimitedFree = :approved WHERE providerId = :providerId")
    suspend fun setProviderLimitedFreeApproved(providerId: String, approved: Boolean)

    @Query(
        "UPDATE models SET healthStatus = :status, lastTestedMillis = :testedAt, " +
            "lastTestError = :error, lastLatencyMs = :latencyMs, lastFirstTokenMs = :firstTokenMs, " +
            "successCount = successCount + :incSuccess, failureCount = failureCount + :incFailure, " +
            "supportsVision = :supportsVision, supportsStructuredOutput = :supportsStructured, " +
            "supportsToolCalling = :supportsTools WHERE providerId = :providerId AND modelId = :modelId"
    )
    suspend fun updateHealth(
        providerId: String,
        modelId: String,
        status: String,
        testedAt: Long,
        error: String,
        latencyMs: Long?,
        firstTokenMs: Long?,
        incSuccess: Int,
        incFailure: Int,
        supportsVision: Boolean,
        supportsStructured: Boolean,
        supportsTools: Boolean
    )

    @Query("UPDATE models SET isHidden = 0 WHERE isRetired = 0")
    suspend fun restoreAllHidden()

    @Query(
        "UPDATE models SET healthStatus = 'NOT_TESTED', lastTestedMillis = NULL, lastTestError = '', inMyModels = 0 " +
            "WHERE providerId = :providerId"
    )
    suspend fun resetHealthForProvider(providerId: String)

    @Query(
        "UPDATE models SET healthStatus = 'WORKING', lastTestedMillis = :testedAt, lastTestError = '', " +
            "lastLatencyMs = :latencyMs, lastFirstTokenMs = :firstTokenMs, successCount = successCount + 1, " +
            "inMyModels = CASE WHEN isHidden = 0 THEN 1 ELSE inMyModels END " +
            "WHERE providerId = :providerId AND modelId = :modelId"
    )
    suspend fun markWorkingFromChat(
        providerId: String,
        modelId: String,
        testedAt: Long,
        latencyMs: Long?,
        firstTokenMs: Long?
    )

    @Query(
        "UPDATE models SET inMyModels = 0 WHERE providerId = :providerId AND healthStatus != 'WORKING'"
    )
    suspend fun cleanNonWorkingModels(providerId: String)

    @Query("UPDATE models SET inMyModels = 0 WHERE healthStatus != 'WORKING'")
    suspend fun cleanAllNonWorkingModels()

    @Query("DELETE FROM models WHERE providerId = :providerId AND modelId = :modelId")
    suspend fun deleteLocalModel(providerId: String, modelId: String)

    @Query("UPDATE models SET isRetired = 1 WHERE providerId = :providerId AND isManual = 0 AND modelId NOT IN (:activeIds)")
    suspend fun markRetiredNotIn(providerId: String, activeIds: List<String>)
}

@Dao
interface CostEvidenceDao {
    @Query("SELECT * FROM cost_evidence")
    fun observeAll(): Flow<List<CostEvidenceEntity>>

    @Query("SELECT * FROM cost_evidence")
    suspend fun getAll(): List<CostEvidenceEntity>

    @Query("SELECT * FROM cost_evidence WHERE id = :id")
    suspend fun getById(id: String): CostEvidenceEntity?

    @Upsert
    suspend fun upsert(evidence: CostEvidenceEntity)

    @Upsert
    suspend fun upsertAll(list: List<CostEvidenceEntity>)

    @Query("DELETE FROM cost_evidence WHERE providerId = :providerId")
    suspend fun deleteForProvider(providerId: String)
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chats WHERE deletedAtMillis IS NULL AND archived = 0 ORDER BY isPinned DESC, updatedAtMillis DESC")
    fun observeActiveChats(): Flow<List<ChatEntity>>

    @Query("SELECT * FROM chats WHERE deletedAtMillis IS NULL AND archived = 1 ORDER BY updatedAtMillis DESC")
    fun observeArchivedChats(): Flow<List<ChatEntity>>

    @Query("SELECT * FROM chats WHERE deletedAtMillis IS NOT NULL ORDER BY deletedAtMillis DESC")
    fun observeTrashChats(): Flow<List<ChatEntity>>

    @Query("""
        SELECT DISTINCT c.* FROM chats c
        LEFT JOIN messages m ON m.chatId = c.id
        WHERE c.deletedAtMillis IS NULL
          AND (c.title LIKE '%' || :query || '%' OR m.content LIKE '%' || :query || '%')
        ORDER BY c.isPinned DESC, c.updatedAtMillis DESC
    """)
    fun searchChats(query: String): Flow<List<ChatEntity>>

    @Query("SELECT * FROM chats WHERE id = :chatId")
    fun observeChat(chatId: String): Flow<ChatEntity?>

    @Query("SELECT * FROM chats WHERE id = :chatId")
    suspend fun getChat(chatId: String): ChatEntity?

    @Query("SELECT * FROM chats")
    suspend fun getAllChats(): List<ChatEntity>

    // Uses SQLite ON CONFLICT DO UPDATE (never DELETE+INSERT), preventing ON DELETE CASCADE on messages & attachments.
    @Upsert
    suspend fun upsert(chat: ChatEntity)

    @Update
    suspend fun update(chat: ChatEntity)

    @Query(
        "UPDATE chats SET mode = :mode, pinnedProviderId = :providerId, " +
            "pinnedCredentialId = :credentialId, pinnedModelId = :modelId WHERE id = :chatId"
    )
    suspend fun updateRoute(
        chatId: String,
        mode: String,
        providerId: String?,
        credentialId: String?,
        modelId: String?
    )

    @Query("UPDATE chats SET updatedAtMillis = :updatedAt WHERE id = :chatId")
    suspend fun touchUpdatedAt(chatId: String, updatedAt: Long)

    @Query("UPDATE chats SET title = :title, updatedAtMillis = :now WHERE id = :chatId")
    suspend fun rename(chatId: String, title: String, now: Long)

    @Query("UPDATE chats SET isPinned = :pinned WHERE id = :chatId")
    suspend fun setPinned(chatId: String, pinned: Boolean)

    @Query("UPDATE chats SET archived = :archived WHERE id = :chatId")
    suspend fun setArchived(chatId: String, archived: Boolean)

    @Query("UPDATE chats SET deletedAtMillis = :deletedAt WHERE id = :chatId")
    suspend fun moveToTrash(chatId: String, deletedAt: Long)

    @Query("UPDATE chats SET deletedAtMillis = NULL WHERE id = :chatId")
    suspend fun restoreFromTrash(chatId: String)

    @Query("DELETE FROM chats WHERE id = :chatId")
    suspend fun deletePermanent(chatId: String)

    @Query("DELETE FROM chats WHERE deletedAtMillis IS NOT NULL AND deletedAtMillis < :cutoffMillis")
    suspend fun purgeExpiredTrash(cutoffMillis: Long): Int

    @Query("DELETE FROM chats")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM chats")
    suspend fun countAll(): Int
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE chatId = :chatId AND isActiveBranch = 1 ORDER BY createdAtMillis ASC")
    fun observeActiveMessages(chatId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE chatId = :chatId ORDER BY createdAtMillis ASC")
    suspend fun getAllForChat(chatId: String): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE chatId = :chatId AND isActiveBranch = 1 ORDER BY createdAtMillis ASC")
    suspend fun getActiveForChat(chatId: String): List<MessageEntity>

    @Query("SELECT * FROM messages")
    suspend fun getAll(): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun getById(id: String): MessageEntity?

    // Uses SQLite ON CONFLICT DO UPDATE (never DELETE+INSERT), preventing ON DELETE CASCADE on attachments.
    @Upsert
    suspend fun upsert(message: MessageEntity)

    @Upsert
    suspend fun upsertAll(messages: List<MessageEntity>)

    @Query("UPDATE messages SET isBookmarked = :bookmarked WHERE id = :id")
    suspend fun setBookmarked(id: String, bookmarked: Boolean)

    @Query("UPDATE messages SET isActiveBranch = 0 WHERE chatId = :chatId AND createdAtMillis >= :fromMillis")
    suspend fun deactivateBranchFrom(chatId: String, fromMillis: Long)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE messages SET state = 'INTERRUPTED' WHERE state IN ('CHECKING', 'CONNECTING', 'STREAMING')")
    suspend fun markInFlightInterrupted(): Int
}

@Dao
interface AttachmentDao {
    @Query("SELECT * FROM attachments WHERE messageId IN (SELECT id FROM messages WHERE chatId = :chatId)")
    fun observeForChat(chatId: String): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachments WHERE messageId = :messageId")
    suspend fun getForMessage(messageId: String): List<AttachmentEntity>

    @Query("SELECT * FROM attachments")
    suspend fun getAll(): List<AttachmentEntity>

    @Upsert
    suspend fun upsert(entity: AttachmentEntity)

    @Upsert
    suspend fun upsertAll(entities: List<AttachmentEntity>)

    @Query("SELECT privateRef FROM attachments")
    suspend fun getAllPrivateRefs(): List<String>
}

@Dao
interface AttemptDao {
    @Query("SELECT * FROM attempts WHERE startedAtMillis >= :sinceMillis ORDER BY startedAtMillis DESC")
    fun observeSince(sinceMillis: Long): Flow<List<AttemptEntity>>

    @Query("SELECT * FROM attempts WHERE startedAtMillis >= :sinceMillis")
    suspend fun getSince(sinceMillis: Long): List<AttemptEntity>

    @Upsert
    suspend fun upsert(attempt: AttemptEntity)

    @Query("DELETE FROM attempts")
    suspend fun clearAll()
}

@Dao
interface RateLimitDao {
    @Query("SELECT * FROM rate_limits")
    fun observeAll(): Flow<List<RateLimitEntity>>

    @Query("SELECT * FROM rate_limits")
    suspend fun getAll(): List<RateLimitEntity>

    @Upsert
    suspend fun upsert(entity: RateLimitEntity)

    @Query("DELETE FROM rate_limits")
    suspend fun clearAll()
}

@Dao
interface GeneratedFileDao {
    @Query("SELECT * FROM generated_files WHERE deletedAtMillis IS NULL ORDER BY updatedAtMillis DESC")
    fun observeActive(): Flow<List<GeneratedFileEntity>>

    @Query("SELECT * FROM generated_files WHERE deletedAtMillis IS NOT NULL ORDER BY deletedAtMillis DESC")
    fun observeTrash(): Flow<List<GeneratedFileEntity>>

    @Query("SELECT * FROM generated_files WHERE chatId = :chatId AND deletedAtMillis IS NULL ORDER BY createdAtMillis ASC")
    fun observeForChat(chatId: String): Flow<List<GeneratedFileEntity>>

    @Query("SELECT * FROM generated_files WHERE id = :id")
    suspend fun getById(id: String): GeneratedFileEntity?

    @Query("SELECT * FROM generated_files WHERE parentFileId = :rootId OR id = :rootId ORDER BY version DESC")
    suspend fun getVersions(rootId: String): List<GeneratedFileEntity>

    @Query("SELECT * FROM generated_files WHERE deletedAtMillis IS NULL")
    suspend fun getAllActive(): List<GeneratedFileEntity>

    @Upsert
    suspend fun upsert(entity: GeneratedFileEntity)

    @Query("UPDATE generated_files SET name = :name, updatedAtMillis = :now WHERE id = :id")
    suspend fun rename(id: String, name: String, now: Long)

    @Query("UPDATE generated_files SET isFavorite = :fav, updatedAtMillis = :now WHERE id = :id")
    suspend fun setFavorite(id: String, fav: Boolean, now: Long)

    @Query("UPDATE generated_files SET deletedAtMillis = :now WHERE id = :id")
    suspend fun moveToTrash(id: String, now: Long)

    @Query("UPDATE generated_files SET deletedAtMillis = NULL WHERE id = :id")
    suspend fun restoreFromTrash(id: String)

    @Query("DELETE FROM generated_files WHERE id = :id")
    suspend fun deletePermanent(id: String)
}

@Dao
interface BusinessProfileDao {
    @Query("SELECT * FROM business_profiles ORDER BY isDefault DESC, createdAtMillis DESC")
    fun observeAll(): Flow<List<BusinessProfileEntity>>

    @Query("SELECT * FROM business_profiles ORDER BY isDefault DESC, createdAtMillis DESC")
    suspend fun getAll(): List<BusinessProfileEntity>

    @Upsert
    suspend fun upsert(entity: BusinessProfileEntity)

    @Query("UPDATE business_profiles SET isDefault = 0")
    suspend fun clearDefault()

    @Query("DELETE FROM business_profiles WHERE id = :id")
    suspend fun deleteById(id: String)
}
