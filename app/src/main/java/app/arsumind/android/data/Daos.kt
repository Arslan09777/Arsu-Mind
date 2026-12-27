package app.arsumind.android.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProviderDao {
    @Query("SELECT * FROM providers ORDER BY name ASC")
    fun observeAll(): Flow<List<ProviderEntity>>

    @Query("SELECT * FROM providers")
    suspend fun getAll(): List<ProviderEntity>

    @Query("SELECT * FROM providers WHERE id = :id")
    suspend fun getById(id: String): ProviderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ProviderEntity)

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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CredentialEntity)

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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(models: List<ModelEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(model: ModelEntity)

    @Query("UPDATE models SET isFavorite = :favorite WHERE providerId = :providerId AND modelId = :modelId")
    suspend fun setFavorite(providerId: String, modelId: String, favorite: Boolean)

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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(evidence: CostEvidenceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(chat: ChatEntity)

    @Update
    suspend fun update(chat: ChatEntity)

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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(message: MessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AttachmentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: RateLimitEntity)

    @Query("DELETE FROM rate_limits")
    suspend fun clearAll()
}
