package com.adawoodjee.notes.data.db

import androidx.test.core.app.ApplicationProvider
import com.adawoodjee.notes.core.crypto.Envelope
import com.adawoodjee.notes.core.crypto.Keys
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExpoUpgradeTest {
    private val database = NotesDatabaseProvider.openInMemory(ApplicationProvider.getApplicationContext())
    private val key = Keys.generateDataKey()
    private val html = "<html>\n<h1>Local</h1>\n<p>Keep me</p>\n</html>"
    private fun row() = JSONObject().put("created_at", "2026-12-01T00:00:00Z")
        .put("updated_at", "2026-12-02T00:00:00Z")
        .put("body", Envelope.encrypt(html, key)).put("folder_id", "folder")
        .put("is_pinned", 1).put("is_hidden_from_api", 1)
    private fun folder() = "folder" to row().put("name", Envelope.encrypt("Work", key))
    private fun queued(id: String) = JSONObject().put("type", "notes").put("id", id)

    @After fun close() = database.close()

    @Test fun importsLocalOnlyAndRetryIsIdempotent() = runBlocking {
        val local = row().put("user_id", JSONObject.NULL).put("is_trashed", 1)
            .put("trashed_at", "2026-12-02T00:00:00Z")
        repeat(2) {
            ExpoUpgrade.importLocal(database, key, sequenceOf(folder()),
                sequenceOf("a" to local, "remote" to row().put("user_id", "owner")), sequenceOf(queued("a")))
        }
        val note = database.noteDao().getAllNotes().single()
        assertEquals("a", note.id)
        assertEquals(html, note.bodyHtml)
        assertEquals("Local", note.title)
        assertEquals("folder", note.folderId)
        assertEquals("Work", database.folderDao().getAllFolders().single().name)
        assertTrue(note.isPinned && note.isHiddenFromApi && note.isTrashed)
        assertEquals("2026-12-02T00:00:00Z", note.trashedAt)
        assertEquals(SyncState.DIRTY, note.syncState)
    }

    @Test fun unreadableBodyRollsBackNotesAndFolders() = runBlocking {
        val result = runCatching {
            ExpoUpgrade.importLocal(database, key, sequenceOf(folder()),
                sequenceOf("a" to row(), "bad" to row().put("body", Envelope.encrypt(html, Keys.generateDataKey()))),
                emptySequence())
        }
        assertTrue(result.isFailure)
        assertTrue(database.noteDao().getAllNotes().isEmpty())
        assertTrue(database.folderDao().getAllFolders().isEmpty())
    }

    @Test fun pendingAccountWorkBlocksCompletion() = runBlocking {
        val result = runCatching {
            ExpoUpgrade.importLocal(database, key, emptySequence(),
                sequenceOf("a" to row(), "b" to row().put("user_id", "other")), sequenceOf(queued("b")))
        }
        assertTrue(result.isFailure)
        assertTrue(database.noteDao().getAllNotes().isEmpty())
    }

    @Test fun existingEditsAreNeverOverwritten() = runBlocking {
        ExpoUpgrade.importLocal(database, key, emptySequence(), sequenceOf("a" to row()), emptySequence())
        val result = runCatching {
            ExpoUpgrade.importLocal(database, key, emptySequence(),
                sequenceOf("a" to row().put("body", "different")), emptySequence())
        }
        assertTrue(result.isFailure)
        assertEquals(html, database.noteDao().getNoteById("a")?.bodyHtml)
    }
}
