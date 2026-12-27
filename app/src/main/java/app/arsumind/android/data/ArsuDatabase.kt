package app.arsumind.android.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
    version = 2,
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

        /**
         * Non-destructive migration v1 -> v2 preserving all existing user chats, keys, and settings.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE credentials ADD COLUMN keyFingerprint TEXT NOT NULL DEFAULT ''"
                )
            }
        }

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
                .addMigrations(MIGRATION_1_2)
                .build()
        }
    }
}
