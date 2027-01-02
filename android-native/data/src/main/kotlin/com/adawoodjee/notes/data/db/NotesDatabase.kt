package com.adawoodjee.notes.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        NoteEntity::class,
        VoiceDraft::class,
        NoteSyncBaseEntity::class,
        SyncIssueEntity::class,
        SyncMetaEntity::class,
        FolderEntity::class,
        UndoHistoryEntity::class,
        UserSettingEntity::class,
        AccountDeletionEntity::class,
        ImageEntity::class,
    ],
    version = 5,
    exportSchema = true,
)
abstract class NotesDatabase : RoomDatabase() {
    abstract fun noteDao(): NoteDao
    abstract fun syncDao(): SyncDao
    abstract fun folderDao(): FolderDao
    abstract fun undoHistoryDao(): UndoHistoryDao
    abstract fun userSettingDao(): UserSettingDao
    abstract fun accountDeletionDao(): AccountDeletionDao
    abstract fun imageDao(): ImageDao
}

object NotesDatabaseProvider {
    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE sync_issues ADD COLUMN occurrences INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE sync_issues ADD COLUMN first_occurred_at TEXT NOT NULL DEFAULT ''")
            db.execSQL("UPDATE sync_issues SET first_occurred_at = occurred_at WHERE first_occurred_at = ''")
        }
    }

    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `folders` (
                    `id` TEXT NOT NULL,
                    `user_id` TEXT,
                    `parent_id` TEXT,
                    `name` TEXT NOT NULL,
                    `kind` TEXT NOT NULL DEFAULT 'user',
                    `depth` INTEGER NOT NULL DEFAULT 0,
                    `sort_order` INTEGER NOT NULL DEFAULT 0,
                    `include_in_notes` INTEGER NOT NULL DEFAULT 1,
                    `group_by_date` INTEGER NOT NULL DEFAULT 0,
                    `is_enabled` INTEGER NOT NULL DEFAULT 1,
                    `created_at` TEXT NOT NULL,
                    `updated_at` TEXT NOT NULL,
                    `server_updated_at` TEXT,
                    `dirty` INTEGER NOT NULL DEFAULT 0,
                    `decrypt_failed` INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_folders_parent_id_sort_order` ON `folders` (`parent_id`, `sort_order`)",
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `undo_history` (
                    `note_id` TEXT NOT NULL,
                    `history_json` TEXT NOT NULL,
                    `used_at` TEXT NOT NULL,
                    PRIMARY KEY(`note_id`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `user_settings` (
                    `id` TEXT NOT NULL,
                    `user_id` TEXT NOT NULL,
                    `key` TEXT NOT NULL,
                    `value` TEXT NOT NULL,
                    `updated_at` TEXT NOT NULL,
                    `dirty` INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_user_settings_user_id_key` ON `user_settings` (`user_id`, `key`)",
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `account_deletions` (
                    `user_id` TEXT NOT NULL,
                    `requested_at` TEXT NOT NULL,
                    `purge_after` TEXT NOT NULL,
                    PRIMARY KEY(`user_id`)
                )
                """.trimIndent(),
            )
        }
    }

    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""CREATE TABLE IF NOT EXISTS voice_drafts (
                noteId TEXT NOT NULL PRIMARY KEY, token TEXT NOT NULL, transcript TEXT NOT NULL,
                seconds INTEGER NOT NULL, segment TEXT NOT NULL, start INTEGER NOT NULL,
                end INTEGER NOT NULL, fingerprint TEXT NOT NULL,
                FOREIGN KEY(noteId) REFERENCES notes(id) ON DELETE CASCADE)""")
        }
    }

    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""CREATE TABLE IF NOT EXISTS images (
                id TEXT NOT NULL PRIMARY KEY, `key` TEXT NOT NULL, bytes INTEGER NOT NULL,
                created_at TEXT NOT NULL, sent_at TEXT, wanted_at TEXT, saved_at TEXT,
                is_new INTEGER NOT NULL, unused_since INTEGER)""")
        }
    }

    private val ftsCallback = object : RoomDatabase.Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            super.onCreate(db)
            FtsSupport.installFts5IfSupported(db)
        }

        override fun onOpen(db: SupportSQLiteDatabase) {
            super.onOpen(db)
            FtsSupport.installFts5IfSupported(db)
        }
    }

    /**
     * Opens the SQLCipher-encrypted Room database on Android using [passphrase].
     * Copies [passphrase] before passing to [SupportOpenHelperFactory] so the caller's
     * array is not zeroed if reused.
     */
    fun openEncrypted(
        context: Context,
        passphrase: ByteArray,
        dbName: String = "notes_poc.db",
    ): NotesDatabase {
        System.loadLibrary("sqlcipher")
        val factory = SupportOpenHelperFactory(passphrase.copyOf())
        return Room.databaseBuilder(
            context.applicationContext,
            NotesDatabase::class.java,
            dbName,
        )
            .openHelperFactory(factory)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
            .addCallback(ftsCallback)
            .build()
    }

    /**
     * Opens an in-memory Room database with the same FTS5 virtual table and triggers
     * for unit and Robolectric tests.
     */
    fun openInMemory(context: Context): NotesDatabase {
        val db = Room.inMemoryDatabaseBuilder(
            context.applicationContext,
            NotesDatabase::class.java,
        )
            .allowMainThreadQueries()
            .addCallback(ftsCallback)
            .build()
        // Trigger immediate database creation so FTS5 availability is detected before the first query.
        db.openHelper.writableDatabase
        return db
    }
}
