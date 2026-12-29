package com.adawoodjee.notes.data.db

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.sync.DirtyColumns
import com.adawoodjee.notes.core.sync.NoteColumn
import com.adawoodjee.notes.data.security.AuthSession
import com.adawoodjee.notes.data.security.InMemoryVault
import com.adawoodjee.notes.data.sync.NoteRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoteDaoTest {
    private lateinit var database: NotesDatabase
    private lateinit var noteDao: NoteDao
    private lateinit var syncDao: SyncDao
    private lateinit var vault: InMemoryVault
    private lateinit var repository: NoteRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = NotesDatabaseProvider.openInMemory(context)
        noteDao = database.noteDao()
        syncDao = database.syncDao()
        vault = InMemoryVault()
        repository = NoteRepository(
            noteDao = noteDao,
            syncDao = syncDao,
            vault = vault,
            syncEngine = null,
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `NoteListItem projection exposes metadata only and omits body fields`() = runTest {
        // Compile-time + reflection check that NoteListItem has no bodyHtml/bodyPlain fields.
        val fieldNames = NoteListItem::class.java.declaredFields.map { it.name }.toSet()
        assertFalse("NoteListItem must not carry bodyHtml", "bodyHtml" in fieldNames)
        assertFalse("NoteListItem must not carry bodyPlain", "bodyPlain" in fieldNames)
        assertTrue(
            fieldNames.containsAll(
                listOf(
                    "id",
                    "title",
                    "snippet",
                    "updatedAt",
                    "isPinned",
                    "folderId",
                    "decryptFailed",
                    "syncState",
                    "isTrashed",
                ),
            ),
        )

        val html = "<html>\n<h1>Grocery List</h1>\n<p>Organic milk and sourdough</p>\n</html>"
        val parsed = HtmlCodec.parseTitleAndSnippet(html)
        noteDao.upsertNote(
            sampleNote(
                id = "note-1",
                title = parsed.title,
                snippet = parsed.snippet,
                bodyHtml = html,
                bodyPlain = HtmlCodec.toPlainText(html),
                isPinned = true,
                updatedAt = "2026-12-29T08:00:00Z",
            ),
        )

        val items = noteDao.observeActiveListItems().first()
        assertEquals(1, items.size)
        val item: NoteListItem = items.single()
        assertEquals("note-1", item.id)
        assertEquals("Grocery List", item.title)
        assertEquals("Organic milk and sourdough", item.snippet)
        assertEquals("2026-12-29T08:00:00Z", item.updatedAt)
        assertTrue(item.isPinned)
        assertFalse(item.decryptFailed)
        assertFalse(item.isTrashed)
    }

    @Test
    fun `observeActiveListItems orders pinned before unpinned and newest updatedAt first`() = runTest {
        noteDao.upsertNote(
            sampleNote(
                id = "unpinned-old",
                title = "Unpinned Old",
                isPinned = false,
                updatedAt = "2026-12-29T01:00:00Z",
            ),
        )
        noteDao.upsertNote(
            sampleNote(
                id = "unpinned-new",
                title = "Unpinned New",
                isPinned = false,
                updatedAt = "2026-12-29T05:00:00Z",
            ),
        )
        noteDao.upsertNote(
            sampleNote(
                id = "pinned-old",
                title = "Pinned Old",
                isPinned = true,
                updatedAt = "2026-12-29T02:00:00Z",
            ),
        )
        noteDao.upsertNote(
            sampleNote(
                id = "pinned-new",
                title = "Pinned New",
                isPinned = true,
                updatedAt = "2026-12-29T04:00:00Z",
            ),
        )
        noteDao.upsertNote(
            sampleNote(
                id = "trashed-pinned",
                title = "Trashed Pinned",
                isPinned = true,
                isTrashed = true,
                trashedAt = "2026-12-29T06:00:00Z",
                updatedAt = "2026-12-29T06:00:00Z",
            ),
        )

        val activeIds = noteDao.observeActiveListItems().first().map { it.id }
        assertEquals(
            listOf("pinned-new", "pinned-old", "unpinned-new", "unpinned-old"),
            activeIds,
        )

        val trashedIds = noteDao.observeTrashedListItems().first().map { it.id }
        assertEquals(listOf("trashed-pinned"), trashedIds)
    }

    @Test
    fun `searchActiveListItems matches title and body words and handles quotes hyphens operators safely`() = runTest {
        // Trigger DB open and check FTS5 availability in Robolectric SQLite.
        val sqliteDb = database.openHelper.writableDatabase
        val fts5Installed = FtsSupport.isFts5Installed(sqliteDb)
        val hasFts5CompileOpt = FtsSupport.hasCompileOptionFts5(sqliteDb)
        println(
            "NoteDaoTest: Robolectric FTS5 installed = $fts5Installed, " +
                "ENABLE_FTS5 compile_option = $hasFts5CompileOpt, " +
                "diagnostic = ${FtsSupport.lastInstallDiagnostic}",
        )

        // Verify FTS5 MATCH query generation sanitizes quotes/hyphens/operators into quoted prefix tokens.
        val ftsTokens = FtsSupport.tokenizeSearchQuery("\"co-op\" (Milk) AND * ---")
        assertEquals(listOf("co", "op", "milk", "and"), ftsTokens)
        assertEquals("\"co\"* \"op\"* \"milk\"* \"and\"*", FtsSupport.buildFts5MatchExpression(ftsTokens))
        val ftsQuery = FtsSupport.buildSearchQuery("\"milk\" co-op", useFts5 = true)
        assertNotNull(ftsQuery)
        assertTrue(ftsQuery!!.sql.contains("JOIN notes_fts fts ON fts.note_id = n.id"))
        assertTrue(ftsQuery.sql.contains("notes_fts MATCH ?"))
        assertFalse(ftsQuery.sql.contains("body_html"))
        assertFalse(ftsQuery.sql.contains("body_plain"))

        noteDao.upsertNote(
            sampleNote(
                id = "note-milk",
                title = "Weekend Shopping",
                snippet = "Buy almond milk from co-op",
                bodyHtml = "<html>\n<h1>Weekend Shopping</h1>\n<p>Buy almond milk from co-op</p>\n</html>",
                bodyPlain = "Weekend Shopping\n\nBuy almond milk from co-op",
                updatedAt = "2026-12-29T08:00:00Z",
            ),
        )
        noteDao.upsertNote(
            sampleNote(
                id = "note-arch",
                title = "Kotlin Architecture Roadmap",
                snippet = "SQLCipher encryption details",
                bodyHtml = "<html>\n<h1>Kotlin Architecture Roadmap</h1>\n<p>SQLCipher encryption details</p>\n</html>",
                bodyPlain = "Kotlin Architecture Roadmap\n\nSQLCipher encryption details",
                updatedAt = "2026-12-29T09:00:00Z",
            ),
        )
        noteDao.upsertNote(
            sampleNote(
                id = "note-trashed",
                title = "Old Milk Receipt",
                bodyHtml = "<html>\n<h1>Old Milk Receipt</h1>\n</html>",
                bodyPlain = "Old Milk Receipt",
                isTrashed = true,
                trashedAt = "2026-12-29T10:00:00Z",
                updatedAt = "2026-12-29T10:00:00Z",
            ),
        )

        // Prefix match on body word
        val milkMatches = noteDao.searchActiveListItems("mil").first()
        assertEquals(listOf("note-milk"), milkMatches.map { it.id })

        // Match on title word
        val titleMatches = noteDao.searchActiveListItems("Roadma").first()
        assertEquals(listOf("note-arch"), titleMatches.map { it.id })

        // Special characters: double quotes, hyphens, parentheses, FTS operators (AND/OR/NOT/NEAR/*)
        val quotedHyphenMatches = noteDao.searchActiveListItems("\"co-op\" (almond) - *").first()
        assertEquals(listOf("note-milk"), quotedHyphenMatches.map { it.id })

        val operatorKeywordSafe = noteDao.searchActiveListItems("AND OR NOT \"\" ---").first()
        assertTrue(operatorKeywordSafe.isEmpty())

        // Verify FTS trigger updates on body update
        noteDao.updateBodyFields(
            id = "note-milk",
            title = "Weekend Shopping",
            snippet = "Buy espresso beans instead",
            bodyHtml = "<html>\n<h1>Weekend Shopping</h1>\n<p>Buy espresso beans instead</p>\n</html>",
            bodyPlain = "Weekend Shopping\n\nBuy espresso beans instead",
            updatedAt = "2026-12-29T11:00:00Z",
            dirtyColumns = DirtyColumns.encode(setOf(NoteColumn.BODY, NoteColumn.TITLE, NoteColumn.UPDATED_AT)),
            syncState = SyncState.DIRTY,
        )
        assertTrue(noteDao.searchActiveListItems("almond").first().isEmpty())
        assertEquals(listOf("note-milk"), noteDao.searchActiveListItems("espres").first().map { it.id })

        // Also explicitly verify the LIKE fallback query path produces identical results.
        val fallbackQuery = FtsSupport.buildSearchQuery("\"co-op\" weekend", useFts5 = false)
        assertNotNull(fallbackQuery)
        val likeResults = noteDao.rawObserveListItems(fallbackQuery!!).first()
        assertTrue(likeResults.isEmpty()) // co-op was replaced by espresso
        val espressoFallback = FtsSupport.buildSearchQuery("\"espresso\" shopping", useFts5 = false)!!
        assertEquals(listOf("note-milk"), noteDao.rawObserveListItems(espressoFallback).first().map { it.id })
    }

    @Test
    fun `deleteIfBlank deletes genuine blank note but refuses when decryptFailed is true`() = runTest {
        val blankId = repository.createBlankNote()
        assertNotNull(noteDao.getNoteById(blankId))
        repository.deleteIfBlank(blankId)
        assertNull("Genuine blank note should be deleted on back navigation", noteDao.getNoteById(blankId))

        // Undecryptable note has empty bodyHtml locally, but decryptFailed = true MUST prevent deletion!
        val lockedNote = sampleNote(
            id = "locked-note-1",
            title = "",
            snippet = "",
            bodyHtml = "",
            bodyPlain = "",
            decryptFailed = true,
            syncState = SyncState.DECRYPT_FAILED,
            dirtyColumns = "",
        )
        noteDao.upsertNote(lockedNote)

        repository.deleteIfBlank("locked-note-1")
        val preserved = noteDao.getNoteById("locked-note-1")
        assertNotNull("decryptFailed note must NEVER be deleted by deleteIfBlank", preserved)
        assertTrue(preserved!!.decryptFailed)

        // Non-blank note is also kept
        val writtenId = repository.createBlankNote()
        repository.saveNoteBody(writtenId, "<html>\n<h1>Real Note</h1>\n</html>")
        repository.deleteIfBlank(writtenId)
        assertNotNull(noteDao.getNoteById(writtenId))
    }

    @Test
    fun `vault preserves db passphrase when clearing session and account key`() {
        val dbPassphrase = vault.getOrCreateDbPassphrase()
        assertEquals(32, dbPassphrase.size)
        val initialDataKey = vault.getOrCreateDataKey()
        assertEquals(32, initialDataKey.size)
        assertFalse(vault.hasAdoptedAccountKey())

        val adoptedKey = ByteArray(32) { (it + 7).toByte() }
        vault.setDataKey(adoptedKey, adoptedForAccount = true)
        vault.setSession(
            AuthSession(
                accessToken = "acc",
                refreshToken = "ref",
                expiresAtEpochSec = 1_900_000_000L,
                userId = "user-1",
                email = "test@example.com",
            ),
        )
        assertTrue(vault.hasAdoptedAccountKey())
        assertArrayEquals(adoptedKey, vault.getOrCreateDataKey())
        assertNotNull(vault.getSession())

        vault.clearSessionAndAccountKey()
        assertNull(vault.getSession())
        assertFalse(vault.hasAdoptedAccountKey())
        assertArrayEquals(dbPassphrase, vault.getOrCreateDbPassphrase())
    }

    @Test
    fun `trashNote restoreNote and createStressTestNote maintain schema invariants`() = runTest {
        val stressId = repository.createStressTestNote(lineCount = 120)
        val stressNote = noteDao.getNoteById(stressId)
        assertNotNull(stressNote)
        assertTrue(HtmlCodec.isWellFormedHtml(stressNote!!.bodyHtml))
        val parsedLines = HtmlCodec.readLines(stressNote.bodyHtml)
        assertNotNull(parsedLines)
        assertEquals(120, parsedLines!!.size)

        repository.trashNote(stressId)
        val trashed = noteDao.getNoteById(stressId)!!
        assertTrue(trashed.isTrashed)
        assertNotNull("trashedAt must be populated whenever isTrashed is true", trashed.trashedAt)

        repository.restoreNote(stressId)
        val restored = noteDao.getNoteById(stressId)!!
        assertFalse(restored.isTrashed)
        assertNull("trashedAt must be cleared whenever isTrashed is false", restored.trashedAt)
    }

    @Test
    fun `MIGRATION_1_2 upgrades v1 sync_issues table preserving occurred_at into first_occurred_at`() {
        val rawDb = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(ApplicationProvider.getApplicationContext())
                .name(null)
                .callback(
                    object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(1) {
                        override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                            db.execSQL(
                                "CREATE TABLE IF NOT EXISTS `sync_issues` (" +
                                    "`key` TEXT NOT NULL, `note_id` TEXT, `message` TEXT NOT NULL, " +
                                    "`occurred_at` TEXT NOT NULL, PRIMARY KEY(`key`))",
                            )
                        }
                        override fun onUpgrade(
                            db: androidx.sqlite.db.SupportSQLiteDatabase,
                            oldVersion: Int,
                            newVersion: Int,
                        ) = Unit
                    },
                )
                .build(),
        ).writableDatabase

        rawDb.execSQL(
            "INSERT INTO sync_issues (`key`, `note_id`, `message`, `occurred_at`) " +
                "VALUES ('note:abc', 'abc', 'Merge issue', '2026-12-28T09:30:00Z')",
        )
        NotesDatabaseProvider.MIGRATION_1_2.migrate(rawDb)

        rawDb.query("SELECT key, occurrences, first_occurred_at FROM sync_issues WHERE key = 'note:abc'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("note:abc", c.getString(0))
            assertEquals(1, c.getInt(1))
            assertEquals("2026-12-28T09:30:00Z", c.getString(2))
        }
        rawDb.close()
    }

    private fun sampleNote(
        id: String,
        userId: String? = "user-1",
        title: String = "Title",
        snippet: String = "Snippet",
        bodyHtml: String = "<html>\n<h1>$title</h1>\n<p>$snippet</p>\n</html>",
        bodyPlain: String = "$title\n\n$snippet",
        folderId: String? = null,
        isPinned: Boolean = false,
        isTrashed: Boolean = false,
        trashedAt: String? = null,
        isHiddenFromApi: Boolean = false,
        createdAt: String = "2026-12-29T00:00:00Z",
        updatedAt: String = "2026-12-29T00:00:00Z",
        serverUpdatedAt: String? = null,
        dirtyColumns: String = DirtyColumns.WILDCARD,
        syncState: String = SyncState.DIRTY,
        decryptFailed: Boolean = false,
    ): NoteEntity = NoteEntity(
        id = id,
        userId = userId,
        title = title,
        snippet = snippet,
        bodyHtml = bodyHtml,
        bodyPlain = bodyPlain,
        folderId = folderId,
        isPinned = isPinned,
        isTrashed = isTrashed,
        trashedAt = trashedAt,
        isHiddenFromApi = isHiddenFromApi,
        createdAt = createdAt,
        updatedAt = updatedAt,
        serverUpdatedAt = serverUpdatedAt,
        dirtyColumns = dirtyColumns,
        syncState = syncState,
        decryptFailed = decryptFailed,
    )
}
