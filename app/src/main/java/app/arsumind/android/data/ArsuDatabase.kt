package app.arsumind.android.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        ProviderEntity::class,
        CredentialEntity::class,
        CostEvidenceEntity::class,
        ModelEntity::class,
        ChatEntity::class,
        MessageEntity::class,
        AttachmentEntity::class,
        AttemptEntity::class,
        RateLimitEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class ArsuDatabase : RoomDatabase() {
    abstract fun providerDao(): ProviderDao
    abstract fun credentialDao(): CredentialDao
    abstract fun costEvidenceDao(): CostEvidenceDao
    abstract fun modelDao(): ModelDao
    abstract fun chatDao(): ChatDao
    abstract fun messageDao(): MessageDao
    abstract fun attachmentDao(): AttachmentDao
    abstract fun attemptDao(): AttemptDao
    abstract fun rateLimitDao(): RateLimitDao

    companion object {
        const val DB_NAME = "arsu_mind_encrypted.db"

        fun create(context: Context, passphraseBytes: ByteArray): ArsuDatabase {
            System.loadLibrary("sqlcipher")
            val copy = passphraseBytes.copyOf()
            val factory = SupportOpenHelperFactory(copy)
            // Destructive migration fallback is intentionally OFF per build plan section 14.
            return Room.databaseBuilder(
                context.applicationContext,
                ArsuDatabase::class.java,
                DB_NAME
            )
                .openHelperFactory(factory)
                .build()
        }
    }
}
