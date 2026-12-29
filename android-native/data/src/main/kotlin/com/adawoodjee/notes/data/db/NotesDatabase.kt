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
        NoteSyncBaseEntity::class,
        SyncIssueEntity::class,
        SyncMetaEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class NotesDatabase : RoomDatabase() {
    abstract fun noteDao(): NoteDao
    abstract fun syncDao(): SyncDao
}

object NotesDatabaseProvider {
    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE sync_issues ADD COLUMN occurrences INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE sync_issues ADD COLUMN first_occurred_at TEXT NOT NULL DEFAULT ''")
            db.execSQL("UPDATE sync_issues SET first_occurred_at = occurred_at WHERE first_occurred_at = ''")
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
            .addMigrations(MIGRATION_1_2)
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
