package com.adawoodjee.notes.data.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.adawoodjee.notes.core.dataio.ExportScope
import com.adawoodjee.notes.core.sync.DirtyColumns
import com.adawoodjee.notes.data.db.FolderDao
import com.adawoodjee.notes.data.db.NoteDao
import com.adawoodjee.notes.data.db.NoteEntity
import com.adawoodjee.notes.data.db.NotesDatabase
import com.adawoodjee.notes.data.db.NotesDatabaseProvider
import com.adawoodjee.notes.data.db.SyncDao
import com.adawoodjee.notes.data.db.SyncState
import com.adawoodjee.notes.data.security.AuthSession
import com.adawoodjee.notes.data.security.InMemoryVault
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FilterOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ZipDataIoTest {
    private lateinit var database: NotesDatabase
    private lateinit var noteDao: NoteDao
    private lateinit var folderDao: FolderDao
    private lateinit var syncDao: SyncDao
    private lateinit var vault: InMemoryVault
    private lateinit var repository: NoteRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = NotesDatabaseProvider.openInMemory(context)
        noteDao = database.noteDao()
        folderDao = database.folderDao()
        syncDao = database.syncDao()
        vault = InMemoryVault()
        vault.setSession(
            AuthSession(
                accessToken = "token",
                refreshToken = "refresh",
                expiresAtEpochSec = 1_900_000_000L,
                userId = "user-zip-1",
                email = "zip@example.com",
            ),
        )
        repository = NoteRepository(
            noteDao = noteDao,
            syncDao = syncDao,
            vault = vault,
            syncEngine = null,
            nowIsoProvider = { "2026-12-30T02:00:00Z" },
            folderDao = folderDao,
            undoHistoryDao = database.undoHistoryDao(),
            userSettingDao = database.userSettingDao(),
            accountDeletionDao = database.accountDeletionDao(),
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `exportNotesZip and importNotesZip round-trip folders nested folders trashed notes and skip decryptFailed`() = runTest {
        // Build source hierarchy: Work -> Projects, plus root note, trashed note in Work, and undecryptable note
        val workId = repository.createFolder(parentId = null, name = "Work")!!
        val projectsId = repository.createFolder(parentId = workId, name = "Projects")!!
        val emptyDirId = repository.createFolder(parentId = null, name = "Archive")!!
        assertNotNull(emptyDirId)

        val rootNoteId = repository.createBlankNote()
        repository.saveNoteBody(
            rootNoteId,
            "<html>\n<h1>Loose Thought</h1>\n<p>Keep <b>bold</b> and <u>underlined</u> text</p>\n</html>",
        )

        val nestedNoteId = repository.createBlankNote()
        repository.saveNoteBody(
            nestedNoteId,
            "<html>\n<h1>Roadmap Q1</h1>\n<ul data-type=\"checkbox\"><li checked>Ship core</li><li>Ship UI</li></ul>\n</html>",
        )
        repository.moveNotesToFolder(listOf(nestedNoteId), projectsId)

        val trashedNoteId = repository.createBlankNote()
        repository.saveNoteBody(
            trashedNoteId,
            "<html>\n<h1>Old Draft</h1>\n<p>Deleted from Work</p>\n</html>",
        )
        repository.moveNotesToFolder(listOf(trashedNoteId), workId)
        repository.trashNote(trashedNoteId)

        // Undecryptable note MUST be skipped rather than exported as an empty file
        noteDao.upsertNote(
            NoteEntity(
                id = "locked-unreadable",
                userId = "user-zip-1",
                title = "",
                snippet = "",
                bodyHtml = "",
                bodyPlain = "",
                folderId = workId,
                isPinned = false,
                isTrashed = false,
                trashedAt = null,
                isHiddenFromApi = false,
                createdAt = "2026-12-30T01:00:00Z",
                updatedAt = "2026-12-30T01:00:00Z",
                serverUpdatedAt = "2026-12-30T01:00:00Z",
                dirtyColumns = "",
                syncState = SyncState.DECRYPT_FAILED,
                decryptFailed = true,
            ),
        )

        var callerStreamClosed = false
        val rawOut = ByteArrayOutputStream()
        val trackedOut = object : FilterOutputStream(rawOut) {
            override fun close() {
                callerStreamClosed = true
                super.close()
            }
        }

        val exportSummary = repository.exportNotesZip(
            outputStream = trackedOut,
            scope = ExportScope.Everything,
        )
        assertFalse("exportNotesZip must finish ZipOutputStream without closing caller's OutputStream", callerStreamClosed)
        assertEquals(2, exportSummary.noteCount)
        assertEquals(1, exportSummary.trashedCount)
        assertEquals(1, exportSummary.skippedCount)
        assertEquals(0, exportSummary.simplifiedCount)

        val zipBytes = rawOut.toByteArray()
        assertTrue(zipBytes.isNotEmpty())

        // Wipe DB and import into ROOT placement
        noteDao.deleteAll()
        folderDao.deleteAll()

        val rootImport = repository.importNotesZip(
            inputStream = ByteArrayInputStream(zipBytes),
            placement = ImportPlacement.ROOT,
        )
        assertTrue(rootImport.fromThisApp)
        assertEquals(2, rootImport.importedNotes)
        assertEquals(1, rootImport.importedTrashed)
        // Work, Projects, Archive recreated
        assertEquals(3, rootImport.createdFolders)
        assertEquals(0, rootImport.skippedCount)

        val importedFolders = folderDao.getAllFolders()
        assertEquals(setOf("Work", "Projects", "Archive"), importedFolders.map { it.name }.toSet())
        assertTrue("All imported folders must be marked dirty", importedFolders.all { it.dirty })

        val importedWork = importedFolders.first { it.name == "Work" }
        val importedProjects = importedFolders.first { it.name == "Projects" }
        assertEquals(importedWork.id, importedProjects.parentId)

        val allImportedNotes = noteDao.getAllNotes()
        assertEquals(3, allImportedNotes.size)
        assertTrue("All imported notes must be marked dirty", allImportedNotes.all { it.dirtyColumns == DirtyColumns.WILDCARD })

        val looseRestored = allImportedNotes.first { it.title == "Loose Thought" }
        assertFalse(looseRestored.isTrashed)
        assertTrue(looseRestored.bodyHtml.contains("<u>underlined</u>"))

        val roadmapRestored = allImportedNotes.first { it.title == "Roadmap Q1" }
        assertEquals(importedProjects.id, roadmapRestored.folderId)
        assertTrue(roadmapRestored.bodyHtml.contains("<li checked>Ship core</li>"))

        val trashedRestored = allImportedNotes.first { it.title == "Old Draft" }
        assertTrue(trashedRestored.isTrashed)
        assertNotNull(trashedRestored.trashedAt)
        assertEquals("Trashed note should reconnect to recreated Work folder", importedWork.id, trashedRestored.folderId)

        // Also verify ImportPlacement.NEW_FOLDER nests under "Imported Notes"
        noteDao.deleteAll()
        folderDao.deleteAll()
        val folderPlacementImport = repository.importNotesZip(
            inputStream = ByteArrayInputStream(zipBytes),
            placement = ImportPlacement.NEW_FOLDER,
            rootFolderName = "Imported Notes",
        )
        assertTrue(folderPlacementImport.fromThisApp)
        assertEquals(4, folderPlacementImport.createdFolders) // Imported Notes + Work + Projects + Archive
        val container = folderDao.getAllFolders().first { it.name == "Imported Notes" }
        val nestedWork = folderDao.getAllFolders().first { it.name == "Work" }
        assertEquals(container.id, nestedWork.parentId)
    }

    @Test
    fun `importNotesZip unwraps foreign single-wrapper zip adds title heading and rejects zip-slip paths`() = runTest {
        val foreignBytes = buildCustomZip(
            listOf(
                "ObsidianVault/Shopping List.md" to "Buy oat milk and coffee beans",
                "ObsidianVault/Already Titled.md" to "# Already Titled\n\nBody text",
                "ObsidianVault/Title Only.md" to "   \n  ",
                "__MACOSX/._Shopping List.md" to "resource fork junk",
                "ObsidianVault/cover.png" to "not-a-note",
            ),
        )

        val summary = repository.importNotesZip(
            inputStream = ByteArrayInputStream(foreignBytes),
            placement = ImportPlacement.ROOT,
        )
        assertFalse(summary.fromThisApp)
        assertEquals(3, summary.importedNotes)
        assertEquals(0, summary.importedTrashed)
        assertEquals(0, summary.createdFolders) // ObsidianVault single wrapper was unwrapped!
        assertEquals(1, summary.skippedCount) // cover.png ignored

        val notesByTitle = noteDao.getAllNotes().associateBy { it.title }
        assertTrue("Shopping List" in notesByTitle)
        assertTrue(notesByTitle.getValue("Shopping List").bodyHtml.contains("<h1>Shopping List</h1>"))
        assertTrue(notesByTitle.getValue("Shopping List").bodyHtml.contains("Buy oat milk"))
        assertTrue("Title Only" in notesByTitle)

        val alreadyTitled = notesByTitle.getValue("Already Titled")
        assertEquals(
            "Existing matching heading must not be duplicated",
            1,
            Regex("<h1>Already Titled</h1>").findAll(alreadyTitled.bodyHtml).count(),
        )

        // In an app export (.notes-export.json), a blank .md file is skipped
        val blankAppExportBytes = buildCustomZip(
            listOf(
                ".notes-export.json" to """{"app":"notes","format":1}""",
                "Blank.md" to "   \n  ",
            ),
        )
        val blankAppSummary = repository.importNotesZip(
            inputStream = ByteArrayInputStream(blankAppExportBytes),
            placement = ImportPlacement.ROOT,
        )
        assertTrue(blankAppSummary.fromThisApp)
        assertEquals(0, blankAppSummary.importedNotes)
        assertEquals(1, blankAppSummary.skippedCount)

        // Zip-slip path traversal MUST be rejected before touching DB
        val zipSlipBytes = buildCustomZip(listOf("../evil.md" to "# Pwned"))
        var rejectedZipSlip = false
        try {
            repository.importNotesZip(ByteArrayInputStream(zipSlipBytes))
        } catch (_: IllegalArgumentException) {
            rejectedZipSlip = true
        }
        assertTrue("Zip-slip ../ entry must throw IllegalArgumentException", rejectedZipSlip)
    }

    private fun buildCustomZip(entries: List<Pair<String, String>>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out, StandardCharsets.UTF_8).use { zos ->
            for ((path, content) in entries) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
