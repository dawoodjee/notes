package com.adawoodjee.notes.data.db

import android.content.Context
import android.util.Base64
import androidx.room.withTransaction
import com.adawoodjee.notes.core.crypto.Envelope
import com.adawoodjee.notes.core.crypto.Keys
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.sync.DirtyColumns
import com.adawoodjee.notes.core.sync.NoteColumn
import com.adawoodjee.notes.data.security.AppLockStorage
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.zetetic.database.sqlcipher.SQLiteDatabase
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

/** Runs inside the upgraded application's own sandbox, before sign-in or sync. */
object ExpoUpgrade {
    private val mutex = Mutex()
    private const val FILE = "notes-v2.db"
    private const val DONE = "expo_v2_imported"
    private fun prefs(context: Context) = context.getSharedPreferences("upgrades", Context.MODE_PRIVATE)

    fun pending(context: Context): Boolean =
        !prefs(context).getBoolean(DONE, false) &&
            (context.getDatabasePath(FILE).exists() || context.getDatabasePath("notes.db").exists())

    suspend fun run(context: Context, target: NotesDatabase, lock: AppLockStorage) = mutex.withLock {
        if (!pending(context)) return@withLock
        val file = context.getDatabasePath(FILE)
        // A pre-v2 file or interrupted Expo encryption upgrade needs separate recovery.
        check(file.isFile && !context.getDatabasePath("notes.db").exists())
        val vault = JSONObject(readSecureItem(context, "notes.vault.v2"))
        val deviceHex = readSecureItem(context, "notes.devicekey.v2")
        require(deviceHex.matches(Regex("[0-9a-fA-F]{64}")))
        val device = ByteArray(32) { deviceHex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        val seed = Keys.unwrapWith(vault.getString("wrappedDbSeedByDevice"), device)
        val dataKey = Keys.unwrapWith(vault.getString("wrappedByDevice"), device)
        device.fill(0)
        val derived = Keys.hkdfSha256(seed, null, "notes-sqlcipher-v1".toByteArray(), 32)
        seed.fill(0)
        val passphrase = derived.joinToString("") { "%02x".format(it) }.toByteArray()
        derived.fill(0)
        try {
            // Never use the default corruption handler, which can delete the source.
            SQLiteDatabase.openDatabase(file.path, passphrase, null, SQLiteDatabase.OPEN_READONLY,
                { error("Cannot read Expo database") }, null).use { source ->
                // PowerSync's views depend on its extension. Read the underlying JSON instead.
                fun rows(sql: String) = sequence {
                    source.rawQuery(sql, null).use { cursor ->
                        while (cursor.moveToNext()) yield(cursor.getString(0) to JSONObject(cursor.getString(1)))
                    }
                }
                importLocal(target, dataKey,
                    rows("SELECT id, data FROM ps_data__folders"),
                    rows("SELECT id, data FROM ps_data__notes"),
                    rows("SELECT id, data FROM ps_crud").map { it.second })
            }
            vault.optJSONObject("lock")?.takeIf { it.optBoolean("enabled") }?.let {
                lock.lockAfterMs = it.optLong("afterMs", 0)
                lock.lockEnabled = true
            }
            check(prefs(context).edit().putBoolean(DONE, true).commit())
        } finally {
            dataKey.fill(0)
            passphrase.fill(0)
        }
    }

    // SDK 54 SecureStore, default service, device-local non-authenticated entries only.
    private fun readSecureItem(context: Context, name: String): String {
        val store = context.getSharedPreferences("SecureStore", Context.MODE_PRIVATE)
        val item = JSONObject(requireNotNull(store.getString("key_v1-$name", null) ?: store.getString(name, null)))
        require(item.getString("scheme") == "aes" && !item.optBoolean("requireAuthentication"))
        val suffix = if (item.optBoolean("usesKeystoreSuffix")) ":keystoreUnauthenticated" else ""
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = requireNotNull(keys.getKey("AES/GCM/NoPadding:key_v1$suffix", null))
        fun bytes(field: String) = Base64.decode(item.getString(field), Base64.DEFAULT)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        require(item.getInt("tlen") == 128)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes("iv")))
        return cipher.doFinal(bytes("ct")).decodeToString()
    }

    internal suspend fun importLocal(
        target: NotesDatabase,
        key: ByteArray,
        folders: Sequence<Pair<String, JSONObject>>,
        notes: Sequence<Pair<String, JSONObject>>,
        queue: Sequence<JSONObject>,
    ) = target.withTransaction {
        val pending = mutableSetOf<Pair<String, String>>()
        for (entry in queue) {
            val table = entry.optString("type").ifEmpty { entry.getString("table") }
            if (table == "notes" || table == "folders") pending.add(table to entry.getString("id"))
        }
        fun JSONObject.optional(field: String) = if (isNull(field)) null else getString(field)
        fun JSONObject.flag(field: String, default: Int = 0) = optInt(field, default) != 0
        for ((id, row) in folders) {
            if (!row.isNull("user_id")) continue
            pending.remove("folders" to id)
            val folder = FolderEntity(
                id = id, parentId = row.optional("parent_id"),
                name = Envelope.decrypt(row.getString("name"), key), kind = row.optString("kind", "user"),
                depth = row.optInt("depth"), sortOrder = row.optInt("sort_order"),
                includeInNotes = row.flag("include_in_notes", 1), groupByDate = row.flag("group_by_date"),
                isEnabled = row.flag("is_enabled", 1), createdAt = row.getString("created_at"),
                updatedAt = row.getString("updated_at"), dirty = true,
            )
            val existing = target.folderDao().getFolderById(id)
            if (existing == null) target.folderDao().upsertFolder(folder) else check(existing == folder)
        }
        for ((id, row) in notes) {
            if (!row.isNull("user_id")) continue
            pending.remove("notes" to id)
            val html = Envelope.decrypt(row.getString("body"), key)
            val parsed = HtmlCodec.parseTitleAndSnippet(html)
            val note = NoteEntity(
                id = id, userId = null, title = parsed.title, snippet = parsed.snippet,
                bodyHtml = html, bodyPlain = HtmlCodec.toPlainText(html), folderId = row.optional("folder_id"),
                isPinned = row.flag("is_pinned"), isTrashed = row.flag("is_trashed"),
                trashedAt = row.optional("trashed_at"), isHiddenFromApi = row.flag("is_hidden_from_api"),
                createdAt = row.getString("created_at"), updatedAt = row.getString("updated_at"),
                serverUpdatedAt = null, dirtyColumns = DirtyColumns.encode(setOf(NoteColumn.ALL)),
                syncState = SyncState.DIRTY, decryptFailed = false,
            )
            val existing = target.noteDao().getNoteById(id)
            if (existing == null) target.noteDao().upsertNote(note) else check(existing == note)
        }
        // Never silently discard queued account edits or claim them for another user.
        check(pending.isEmpty())
    }
}
