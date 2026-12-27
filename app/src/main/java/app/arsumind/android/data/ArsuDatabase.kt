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
        RateLimitEntity::class,
        GeneratedFileEntity::class,
        BusinessProfileEntity::class
    ],
    version = 3,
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
    abstract fun generatedFileDao(): GeneratedFileDao
    abstract fun businessProfileDao(): BusinessProfileDao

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

        /**
         * Non-destructive migration v2 -> v3 adding model health/management fields,
         * generated_files (ARSU Files + versioning), and business_profiles.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE models ADD COLUMN healthStatus TEXT NOT NULL DEFAULT 'NOT_TESTED'")
                db.execSQL("ALTER TABLE models ADD COLUMN lastTestedMillis INTEGER")
                db.execSQL("ALTER TABLE models ADD COLUMN lastTestError TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE models ADD COLUMN lastLatencyMs INTEGER")
                db.execSQL("ALTER TABLE models ADD COLUMN lastFirstTokenMs INTEGER")
                db.execSQL("ALTER TABLE models ADD COLUMN successCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE models ADD COLUMN failureCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE models ADD COLUMN isHidden INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE models ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE models ADD COLUMN inMyModels INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE models ADD COLUMN allowInAuto INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE models ADD COLUMN customDisplayName TEXT")
                db.execSQL("ALTER TABLE models ADD COLUMN capabilitiesCsv TEXT NOT NULL DEFAULT 'CHAT'")
                db.execSQL("ALTER TABLE models ADD COLUMN userApprovedLimitedFree INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE models ADD COLUMN supportsStructuredOutput INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE models ADD COLUMN supportsToolCalling INTEGER NOT NULL DEFAULT 0")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `generated_files` (
                        `id` TEXT NOT NULL,
                        `chatId` TEXT,
                        `messageId` TEXT,
                        `parentFileId` TEXT,
                        `version` INTEGER NOT NULL DEFAULT 1,
                        `name` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `filePath` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `isFavorite` INTEGER NOT NULL DEFAULT 0,
                        `deletedAtMillis` INTEGER,
                        `createdAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_generated_files_chatId` ON `generated_files` (`chatId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_generated_files_category` ON `generated_files` (`category`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_generated_files_deletedAtMillis` ON `generated_files` (`deletedAtMillis`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `business_profiles` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `phone` TEXT NOT NULL DEFAULT '',
                        `email` TEXT NOT NULL DEFAULT '',
                        `address` TEXT NOT NULL DEFAULT '',
                        `website` TEXT NOT NULL DEFAULT '',
                        `gstNumber` TEXT NOT NULL DEFAULT '',
                        `brandColorHex` TEXT NOT NULL DEFAULT '#A99BFF',
                        `isDefault` INTEGER NOT NULL DEFAULT 0,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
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
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
        }
    }
}
