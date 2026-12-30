package com.adawoodjee.notes.poc

import android.app.Application
import com.adawoodjee.notes.data.db.NotesDatabase
import com.adawoodjee.notes.data.db.NotesDatabaseProvider
import com.adawoodjee.notes.data.security.AndroidKeystoreVault
import com.adawoodjee.notes.data.security.AppLockStorage
import com.adawoodjee.notes.data.security.Vault
import com.adawoodjee.notes.data.sync.NoteRepository
import com.adawoodjee.notes.data.sync.SupabaseAuthClient
import com.adawoodjee.notes.data.sync.SupabaseSyncTransport
import com.adawoodjee.notes.data.sync.SyncEngine
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class NotesApplication : Application() {
    lateinit var vault: Vault
        private set

    lateinit var appLockStorage: AppLockStorage
        private set

    lateinit var database: NotesDatabase
        private set

    lateinit var authClient: SupabaseAuthClient
        private set

    lateinit var syncEngine: SyncEngine
        private set

    lateinit var repository: NoteRepository
        private set

    override fun onCreate() {
        super.onCreate()

        vault = AndroidKeystoreVault(this)
        appLockStorage = AppLockStorage(this)
        val dbPassphrase = vault.getOrCreateDbPassphrase()
        database = NotesDatabaseProvider.openEncrypted(this, dbPassphrase)

        val httpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .build()

        authClient = SupabaseAuthClient(
            baseUrl = BuildConfig.SUPABASE_URL,
            anonKey = BuildConfig.SUPABASE_ANON_KEY,
            httpClient = httpClient,
        )

        val transport = SupabaseSyncTransport(
            baseUrl = BuildConfig.SUPABASE_URL,
            anonKey = BuildConfig.SUPABASE_ANON_KEY,
            vault = vault,
            authClient = authClient,
            httpClient = httpClient,
        )

        syncEngine = SyncEngine(
            noteDao = database.noteDao(),
            syncDao = database.syncDao(),
            vault = vault,
            transport = transport,
            database = database,
            folderDao = database.folderDao(),
            userSettingDao = database.userSettingDao(),
            accountDeletionDao = database.accountDeletionDao(),
        )

        repository = NoteRepository(
            noteDao = database.noteDao(),
            syncDao = database.syncDao(),
            vault = vault,
            syncEngine = syncEngine,
            folderDao = database.folderDao(),
            undoHistoryDao = database.undoHistoryDao(),
            userSettingDao = database.userSettingDao(),
            accountDeletionDao = database.accountDeletionDao(),
        )
    }
}
