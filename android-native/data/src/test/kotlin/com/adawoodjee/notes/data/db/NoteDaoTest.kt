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

    @Test
    fun missingAndUnreadableRowsCannotReportSuccessfulWrites() = runTest {
        val id = repository.createBlankNote()
        val note = checkNotNull(noteDao.getNoteById(id))
        noteDao.upsertNote(note.copy(decryptFailed = true))
        assertTrue(runCatching { repository.saveNoteBody(id, "discarded") }.isFailure)
        assertFalse(repository.trashNote(id))
        assertEquals(note.bodyHtml, noteDao.getNoteById(id)?.bodyHtml)
        noteDao.deleteById(id)
        assertTrue(runCatching { repository.saveNoteBody(id, "discarded") }.isFailure)
        assertFalse(repository.trashNote(id))
    }

    @Test
    fun trashAndRestoreKeepLastSavedFormatting() = runTest {
        val id = repository.createBlankNote()
        val body = "<html>\n<h1>Draft</h1>\n<ul><li>Last edit</li></ul>\n</html>"
        repository.saveNoteBody(id, body)
        assertTrue(repository.trashNote(id))
        repository.restoreNote(id)
        assertEquals(body, noteDao.getNoteById(id)?.bodyHtml)
    }

    @Test fun voiceRecoveryIsAtomicAndLateResultsCannotRestoreConsumedDrafts() = runTest {
        val id = repository.createBlankNote()
        val before = checkNotNull(noteDao.getNoteById(id)).bodyHtml
        val draft = VoiceDraft(id, "token", "", 0, "seg-0", 0, 0, "anchor")
        noteDao.beginVoice(draft)
        noteDao.checkpointVoice(id, "token", "Recovered", 33)
        repository.deleteIfBlank(id)
        assertNotNull(noteDao.getNoteById(id))
        assertTrue(runCatching {
            database.commitVoice(draft, before) {
                repository.saveNoteBody(id, "<h1>Recovered</h1>")
                error("disk full")
            }
        }.isFailure)
        assertEquals(before, noteDao.getNoteById(id)?.bodyHtml)
        assertEquals("Recovered", noteDao.voiceDraft(id)?.transcript)
        assertTrue(runCatching { database.commitVoice(draft, "changed") {} }.isFailure)
        database.commitVoice(draft, before) { repository.saveNoteBody(id, "<h1>Recovered</h1>") }
        assertNull(noteDao.voiceDraft(id))
        assertEquals(0, noteDao.checkpointVoice(id, "token", "late", 34))
        assertTrue(runCatching { database.commitVoice(draft, before) {} }.isFailure)
        noteDao.beginVoice(draft.copy(token = "next"))
        noteDao.deleteById(id)
        assertNull(noteDao.voiceDraft(id))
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

    @Test
    fun `MIGRATION_2_4 passes Room full v4 schema validation for folders undo_history user_settings and account_deletions`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = context.getDatabasePath("migration_2_3_test.db")
        dbFile.parentFile?.mkdirs()
        dbFile.delete()

        try {
            // Create a genuine Room v2 database file matching 2.json identity hash.
            val v2Helper = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
                androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(dbFile.absolutePath)
                    .callback(
                        object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(2) {
                            override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                                db.execSQL(
                                    "CREATE TABLE IF NOT EXISTS `notes` (`id` TEXT NOT NULL, `user_id` TEXT, `title` TEXT NOT NULL, `snippet` TEXT NOT NULL, `body_html` TEXT NOT NULL, `body_plain` TEXT NOT NULL, `folder_id` TEXT, `is_pinned` INTEGER NOT NULL, `is_trashed` INTEGER NOT NULL, `trashed_at` TEXT, `is_hidden_from_api` INTEGER NOT NULL, `created_at` TEXT NOT NULL, `updated_at` TEXT NOT NULL, `server_updated_at` TEXT, `dirty_columns` TEXT NOT NULL, `sync_state` TEXT NOT NULL, `decrypt_failed` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                                )
                                db.execSQL(
                                    "CREATE INDEX IF NOT EXISTS `index_notes_is_trashed_is_pinned_updated_at` ON `notes` (`is_trashed`, `is_pinned`, `updated_at`)",
                                )
                                db.execSQL(
                                    "CREATE TABLE IF NOT EXISTS `note_sync_base` (`note_id` TEXT NOT NULL, `body_html` TEXT NOT NULL, `updated_at` TEXT NOT NULL, PRIMARY KEY(`note_id`))",
                                )
                                db.execSQL(
                                    "CREATE TABLE IF NOT EXISTS `sync_issues` (`key` TEXT NOT NULL, `note_id` TEXT, `message` TEXT NOT NULL, `occurred_at` TEXT NOT NULL, `occurrences` INTEGER NOT NULL DEFAULT 1, `first_occurred_at` TEXT NOT NULL DEFAULT '', PRIMARY KEY(`key`))",
                                )
                                db.execSQL(
                                    "CREATE TABLE IF NOT EXISTS `sync_meta` (`key` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`key`))",
                                )
                                db.execSQL(
                                    "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)",
                                )
                                db.execSQL(
                                    "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'fbeecdf36942f33ad247e67c58cc781f')",
                                )
                                db.execSQL(
                                    "INSERT INTO notes VALUES ('v2-note', 'user-1', 'Existing V2', 'Kept', '<html><h1>Existing V2</h1></html>', 'Existing V2', NULL, 0, 0, NULL, 0, '2026-12-28T00:00:00Z', '2026-12-28T00:00:00Z', NULL, '', 'clean', 0)",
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
            )
            v2Helper.writableDatabase.close()
            v2Helper.close()

            // Opening at the current version via Room executes both migrations AND Room's strict TableInfo schema validator.
            val migratedRoomDb = androidx.room.Room.databaseBuilder(
                context,
                NotesDatabase::class.java,
                dbFile.absolutePath,
            )
                .addMigrations(NotesDatabaseProvider.MIGRATION_1_2, NotesDatabaseProvider.MIGRATION_2_3, NotesDatabaseProvider.MIGRATION_3_4, NotesDatabaseProvider.MIGRATION_4_5)
                .allowMainThreadQueries()
                .build()

            try {
                // Force open & schema validation + exercise new v3 DAOs and preserved v2 data.
                val preserved = migratedRoomDb.noteDao().getNoteById("v2-note")
                assertNotNull(preserved)
                assertEquals("Existing V2", preserved!!.title)

                migratedRoomDb.folderDao().upsertFolder(
                    FolderEntity(
                        id = "migrated-folder-1",
                        userId = "user-1",
                        parentId = null,
                        name = "Projects",
                        createdAt = "2026-12-29T10:00:00Z",
                        updatedAt = "2026-12-29T10:00:00Z",
                        dirty = true,
                    ),
                )
                assertEquals("Projects", migratedRoomDb.folderDao().getFolderById("migrated-folder-1")?.name)

                migratedRoomDb.undoHistoryDao().upsert(
                    UndoHistoryEntity(
                        noteId = "v2-note",
                        historyJson = """{"currentIndex":0,"entries":[]}""",
                        usedAt = "2026-12-29T10:00:00Z",
                    ),
                )
                assertNotNull(migratedRoomDb.undoHistoryDao().getHistory("v2-note"))
                assertEquals(emptyList<ImageEntity>(), migratedRoomDb.imageDao().all())
            } finally {
                migratedRoomDb.close()
            }
        } finally {
            dbFile.delete()
        }
    }

    @Test
    fun `FolderDao CRUD claim depth limit reorder and deleteFolderAndTrashNotes enforce folder invariants`() = runTest {
        val folderDao = database.folderDao()
        var folderTick = 0
        val repoWithFolders = NoteRepository(
            noteDao = noteDao,
            syncDao = syncDao,
            vault = vault,
            syncEngine = null,
            nowIsoProvider = {
                folderTick++
                String.format("2026-12-29T12:%02d:00Z", folderTick)
            },
            folderDao = folderDao,
            undoHistoryDao = database.undoHistoryDao(),
        )

        // Blank name rejected
        assertNull(repoWithFolders.createFolder(parentId = null, name = "   "))

        // Depth 0..4 allowed (5 levels total), depth 5 rejected
        val d0 = repoWithFolders.createFolder(parentId = null, name = "  Level 0  ")
        assertNotNull(d0)
        assertEquals("Level 0", folderDao.getFolderById(d0!!)!!.name)
        val d1 = repoWithFolders.createFolder(parentId = d0, name = "Level 1")!!
        val d2 = repoWithFolders.createFolder(parentId = d1, name = "Level 2")!!
        val d3 = repoWithFolders.createFolder(parentId = d2, name = "Level 3")!!
        val d4 = repoWithFolders.createFolder(parentId = d3, name = "Level 4")!!
        assertEquals(4, folderDao.getFolderById(d4)!!.depth)
        assertNull("Depth > MAX_FOLDER_DEPTH (4) must be rejected", repoWithFolders.createFolder(parentId = d4, name = "Level 5"))

        // Disabled folders hidden from observeEnabledFolders but visible in observeAllFolders
        folderDao.upsertFolder(
            FolderEntity(
                id = "skills-disabled",
                userId = null,
                parentId = null,
                name = "Skills",
                kind = com.adawoodjee.notes.core.folder.FOLDER_KIND_SKILLS,
                isEnabled = false,
                createdAt = "2026-12-29T12:00:00Z",
                updatedAt = "2026-12-29T12:00:00Z",
            ),
        )
        val enabledIds = folderDao.observeEnabledFolders().first().map { it.id }
        assertFalse("skills-disabled" in enabledIds)
        assertTrue("skills-disabled" in folderDao.observeAllFolders().first().map { it.id })

        // claimUnownedFolders claims unowned readable folders and skips decryptFailed
        folderDao.upsertFolder(
            FolderEntity(
                id = "unowned-locked",
                userId = null,
                parentId = null,
                name = "",
                createdAt = "2026-12-29T11:00:00Z",
                updatedAt = "2026-12-29T11:00:00Z",
                decryptFailed = true,
            ),
        )
        folderDao.claimUnownedFolders(userId = "claimed-user", nowIso = "2026-12-29T12:30:00Z")
        assertEquals("claimed-user", folderDao.getFolderById(d0)!!.userId)
        assertTrue(folderDao.getFolderById(d0)!!.dirty)
        assertNull("decryptFailed folder must not be claimed", folderDao.getFolderById("unowned-locked")!!.userId)

        // Top-level reorder handles tied sortOrder values cleanly without touching decryptFailed folders
        val siblingB = repoWithFolders.createFolder(parentId = null, name = "Second Root")!!
        folderDao.upsertFolder(folderDao.getFolderById(d0)!!.copy(sortOrder = 0))
        folderDao.upsertFolder(folderDao.getFolderById(siblingB)!!.copy(sortOrder = 0))
        repoWithFolders.reorderTopLevelFolder(d0, direction = 1)
        assertFalse("decryptFailed folder must never be marked dirty by reorder", folderDao.getFolderById("unowned-locked")!!.dirty)
        val orderedRoots = folderDao.observeEnabledFolders().first()
            .filter {
                it.parentId == null &&
                    it.kind == com.adawoodjee.notes.core.folder.FOLDER_KIND_USER &&
                    !it.decryptFailed
            }
        assertEquals(listOf(siblingB, d0), orderedRoots.map { it.id })

        // Put notes inside d0 and d2, then deleteFolderAndTrashNotes(d0):
        // entire subtree d0..d4 is deleted, and notes in subtree are trashed & unfiled (folderId = null).
        val noteInRoot = repoWithFolders.createBlankNote()
        val noteInSub = repoWithFolders.createBlankNote()
        repoWithFolders.moveNotesToFolder(listOf(noteInRoot), d0)
        repoWithFolders.moveNotesToFolder(listOf(noteInSub), d2)
        assertEquals(d0, noteDao.getNoteById(noteInRoot)!!.folderId)
        assertEquals(d2, noteDao.getNoteById(noteInSub)!!.folderId)

        repoWithFolders.deleteFolderAndTrashNotes(d0)
        for (removedId in listOf(d0, d1, d2, d3, d4)) {
            assertNull(folderDao.getFolderById(removedId))
        }
        val trashedRootNote = noteDao.getNoteById(noteInRoot)!!
        val trashedSubNote = noteDao.getNoteById(noteInSub)!!
        assertTrue(trashedRootNote.isTrashed)
        assertNull(trashedRootNote.folderId)
        assertTrue(trashedSubNote.isTrashed)
        assertNull(trashedSubNote.folderId)
    }

    @Test
    fun `UndoHistoryDao and NoteRepository prune oldest undo histories beyond 50 notes`() = runTest {
        val undoDao = database.undoHistoryDao()
        var tick = 0
        val repoWithUndo = NoteRepository(
            noteDao = noteDao,
            syncDao = syncDao,
            vault = vault,
            syncEngine = null,
            nowIsoProvider = {
                tick++
                String.format("2026-12-29T12:%02d:00Z", tick)
            },
            undoHistoryDao = undoDao,
        )

        for (i in 1..55) {
            repoWithUndo.saveUndoHistory(noteId = "note-$i", historyJson = """{"v":$i}""")
        }

        // Oldest 5 (note-1 .. note-5) pruned; newest 50 (note-6 .. note-55) retained.
        for (i in 1..5) {
            assertNull("Expected note-$i undo history to be pruned", repoWithUndo.loadUndoHistory("note-$i"))
        }
        for (i in 6..55) {
            assertEquals("""{"v":$i}""", repoWithUndo.loadUndoHistory("note-$i"))
        }

        repoWithUndo.clearAllUndoHistory()
        assertNull(repoWithUndo.loadUndoHistory("note-55"))
    }

    @Test
    fun `getExpiredTrashedNotes filters strictly by cutoffIso isTrashed and decryptFailed`() = runTest {
        val cutoff = "2026-11-29T12:00:00Z"
        // 1. Expired trashed readable note -> returned
        noteDao.upsertNote(
            sampleNote(
                id = "expired-1",
                isTrashed = true,
                trashedAt = "2026-11-15T00:00:00Z",
                decryptFailed = false,
            ),
        )
        // 2. Exact boundary trashedAt == cutoffIso -> returned
        noteDao.upsertNote(
            sampleNote(
                id = "expired-boundary",
                isTrashed = true,
                trashedAt = cutoff,
                decryptFailed = false,
            ),
        )
        // 3. Recently trashed (after cutoff) -> NOT returned
        noteDao.upsertNote(
            sampleNote(
                id = "recent-trashed",
                isTrashed = true,
                trashedAt = "2026-12-20T00:00:00Z",
                decryptFailed = false,
            ),
        )
        // 4. Expired trashed BUT decryptFailed = true -> NEVER returned!
        noteDao.upsertNote(
            sampleNote(
                id = "expired-decrypt-failed",
                isTrashed = true,
                trashedAt = "2026-10-01T00:00:00Z",
                decryptFailed = true,
                syncState = SyncState.DECRYPT_FAILED,
            ),
        )
        // 5. Active note -> NOT returned
        noteDao.upsertNote(
            sampleNote(
                id = "active-old",
                isTrashed = false,
                trashedAt = null,
                updatedAt = "2026-01-01T00:00:00Z",
            ),
        )

        val expiredIds = noteDao.getExpiredTrashedNotes(cutoff).map { it.id }.toSet()
        assertEquals(setOf("expired-1", "expired-boundary"), expiredIds)
    }

    @Test
    fun `UserSettingDao AccountDeletionDao and AppLockStorage work at the current Room version`() = runTest {
        assertEquals("Room schema version", 5, database.openHelper.writableDatabase.version)

        val userSettingDao = database.userSettingDao()
        val accountDeletionDao = database.accountDeletionDao()
        val repo13 = NoteRepository(
            noteDao = noteDao,
            syncDao = syncDao,
            vault = vault,
            syncEngine = null,
            nowIsoProvider = { "2026-12-30T01:00:00Z" },
            folderDao = database.folderDao(),
            undoHistoryDao = database.undoHistoryDao(),
            userSettingDao = userSettingDao,
            accountDeletionDao = accountDeletionDao,
        )

        // Save synced settings and verify deterministic row ID + unique (user_id, key) upsert
        repo13.saveSyncedSetting("user-1", "appearance.v1", "\"dark\"")
        repo13.saveSyncedSetting("user-1", "lock.v1", """{"enabled":true,"afterMs":60000}""")
        repo13.saveSyncedSetting("user-2", "appearance.v1", "\"light\"")

        val u1Settings = repo13.observeUserSettings("user-1").first()
        assertEquals(listOf("appearance.v1", "lock.v1"), u1Settings.map { it.key })
        assertTrue(u1Settings.all { it.dirty })

        // Updating existing key updates in place without duplicating row
        repo13.saveSyncedSetting("user-1", "appearance.v1", "\"system\"")
        assertEquals(2, repo13.getUserSettings("user-1").size)
        assertEquals("\"system\"", userSettingDao.getSetting("user-1", "appearance.v1")?.value)
        assertEquals(3, userSettingDao.getDirtySettings().size)

        // Invalid camelCase key rejected by saveSyncedSetting before touching DB
        var rejectedInvalidKey = false
        try {
            repo13.saveSyncedSetting("user-1", "bulletStyle.v1", "\"dash\"")
        } catch (_: IllegalArgumentException) {
            rejectedInvalidKey = true
        }
        assertTrue("CamelCase setting key must be rejected", rejectedInvalidKey)

        // AccountDeletionDao CRUD & flow observation
        assertNull(repo13.getPendingDeletion("user-1"))
        accountDeletionDao.upsert(
            AccountDeletionEntity(
                userId = "user-1",
                requestedAt = "2026-12-30T01:00:00Z",
                purgeAfter = "2027-01-29T01:00:00Z",
            ),
        )
        val pending = repo13.observePendingDeletion("user-1").first()
        assertNotNull(pending)
        assertEquals("2027-01-29T01:00:00Z", pending!!.purgeAfter)

        accountDeletionDao.deleteForUser("user-1")
        assertNull(repo13.getPendingDeletion("user-1"))

        // AppLockStorage: PIN salt + SHA-256 constant-time check, timeout logic, account state wipe
        val context = ApplicationProvider.getApplicationContext<Context>()
        val lockStorage = com.adawoodjee.notes.data.security.AppLockStorage(context)
        lockStorage.clearAccountLocalState(clearLock = true)

        assertFalse(lockStorage.hasPin())
        assertEquals(300_000L, lockStorage.lockAfterMs)
        assertFalse(lockStorage.shouldLockNow(nowMs = 1_000_000L, isColdStart = true))

        lockStorage.setPin("246810")
        lockStorage.lockEnabled = true
        lockStorage.lockAfterMs = 60_000L
        assertTrue(lockStorage.hasPin())
        assertTrue(lockStorage.verifyPin("246810"))
        assertFalse(lockStorage.verifyPin("000000"))

        // Cold start always locks when enabled + hasPin
        assertTrue(lockStorage.shouldLockNow(nowMs = 1_000_000L, isColdStart = true))

        // Background timeout checks
        lockStorage.lastBackgroundedAtMs = 1_000_000L
        assertFalse(lockStorage.shouldLockNow(nowMs = 1_059_999L, isColdStart = false))
        assertTrue(lockStorage.shouldLockNow(nowMs = 1_060_000L, isColdStart = false))
        assertTrue("Clock moving backwards while backgrounded must lock", lockStorage.shouldLockNow(nowMs = 900_000L))

        // Account metadata & selective wipe
        lockStorage.weeklyDiaryJson = """{"v":1,"choice":"yes"}"""
        lockStorage.erasedNoticePending = true
        lockStorage.lastSignedInUserId = "user-1"
        lockStorage.cachedProfileFullName = "Ada Lovelace"
        lockStorage.cachedProfileUsername = "ada_l"
        lockStorage.cachedProfileUsernameChangedAt = "2026-12-01T00:00:00Z"

        lockStorage.clearAccountLocalState(clearLock = false)
        assertNull(lockStorage.lastSignedInUserId)
        assertNull(lockStorage.cachedProfileFullName)
        assertNull(lockStorage.cachedProfileUsername)
        assertNull(lockStorage.cachedProfileUsernameChangedAt)
        assertTrue("PIN and lock kept when clearLock=false", lockStorage.hasPin() && lockStorage.lockEnabled)
        assertTrue("Erased notice survives sign-out wipe", lockStorage.erasedNoticePending)
        assertNotNull("Device weekly diary survives account wipe", lockStorage.weeklyDiaryJson)

        lockStorage.clearAccountLocalState(clearLock = true)
        assertFalse(lockStorage.hasPin())
        assertFalse(lockStorage.lockEnabled)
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
