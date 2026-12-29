package com.adawoodjee.notes.data.sync

import com.adawoodjee.notes.core.document.DocLine
import com.adawoodjee.notes.core.document.DocUnit
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.document.Mark
import com.adawoodjee.notes.core.sync.DirtyColumns
import com.adawoodjee.notes.core.sync.NoteColumn
import com.adawoodjee.notes.data.db.NoteDao
import com.adawoodjee.notes.data.db.NoteEntity
import com.adawoodjee.notes.data.db.NoteListItem
import com.adawoodjee.notes.data.db.SyncDao
import com.adawoodjee.notes.data.db.SyncIssueEntity
import com.adawoodjee.notes.data.db.SyncState
import com.adawoodjee.notes.data.security.Vault
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant
import java.util.UUID

/**
 * Clean data facade consumed by the `:app` UI layer.
 */
class NoteRepository(
    private val noteDao: NoteDao,
    private val syncDao: SyncDao,
    private val vault: Vault,
    private val syncEngine: SyncEngine? = null,
    private val nowIsoProvider: () -> String = { Instant.now().toString() },
) {
    val syncStatus: StateFlow<SyncStatus> =
        syncEngine?.syncStatus ?: MutableStateFlow(SyncStatus.Idle)

    fun observeActiveNotes(): Flow<List<NoteListItem>> = noteDao.observeActiveListItems()

    fun observeTrashedNotes(): Flow<List<NoteListItem>> = noteDao.observeTrashedListItems()

    fun searchNotes(query: String): Flow<List<NoteListItem>> =
        if (query.isBlank()) {
            noteDao.observeActiveListItems()
        } else {
            noteDao.searchActiveListItems(query)
        }

    fun observeNote(id: String): Flow<NoteEntity?> = noteDao.observeNoteById(id)

    suspend fun getNote(id: String): NoteEntity? = noteDao.getNoteById(id)

    fun observeSyncIssues(): Flow<List<SyncIssueEntity>> = syncDao.observeIssues()

    suspend fun syncNow() {
        syncEngine?.syncNow()
    }

    /**
     * Creates a blank enriched HTML note (`"<html>\n<h1></h1>\n</html>"`), unpinned, marked `ALL` dirty.
     */
    suspend fun createBlankNote(): String {
        val id = UUID.randomUUID().toString()
        val now = nowIsoProvider()
        val parsed = HtmlCodec.parseTitleAndSnippet(SEEDED_BLANK_HTML)
        val plain = HtmlCodec.toPlainText(SEEDED_BLANK_HTML)
        noteDao.upsertNote(
            NoteEntity(
                id = id,
                userId = vault.getSession()?.userId,
                title = parsed.title,
                snippet = parsed.snippet,
                bodyHtml = SEEDED_BLANK_HTML,
                bodyPlain = plain,
                folderId = null,
                isPinned = false,
                isTrashed = false,
                trashedAt = null,
                isHiddenFromApi = false,
                createdAt = now,
                updatedAt = now,
                serverUpdatedAt = null,
                dirtyColumns = DirtyColumns.encode(setOf(NoteColumn.ALL)),
                syncState = SyncState.DIRTY,
                decryptFailed = false,
            ),
        )
        return id
    }

    /**
     * Parses `title`, `snippet`, and `bodyPlain` from [bodyHtml], updates local DB,
     * and marks `BODY`, `TITLE`, `UPDATED_AT` dirty.
     */
    suspend fun saveNoteBody(noteId: String, bodyHtml: String) {
        val existing = noteDao.getNoteById(noteId) ?: return
        if (existing.decryptFailed) return

        val enriched = HtmlCodec.toEnrichedHtml(bodyHtml)
        val parsed = HtmlCodec.parseTitleAndSnippet(enriched)
        val plain = HtmlCodec.toPlainText(enriched)
        val now = nowIsoProvider()
        val dirty = DirtyColumns.markDirty(
            existing.dirtyColumns,
            NoteColumn.BODY,
            NoteColumn.TITLE,
            NoteColumn.UPDATED_AT,
        )
        noteDao.updateBodyFields(
            id = noteId,
            title = parsed.title,
            snippet = parsed.snippet,
            bodyHtml = enriched,
            bodyPlain = plain,
            updatedAt = now,
            dirtyColumns = dirty,
            syncState = SyncState.DIRTY,
        )
    }

    /**
     * Toggles `isPinned` and marks ONLY `IS_PINNED` and `UPDATED_AT` dirty (metadata-only PATCH).
     */
    suspend fun togglePin(noteId: String) {
        val existing = noteDao.getNoteById(noteId) ?: return
        if (existing.decryptFailed) return

        val now = nowIsoProvider()
        val dirty = DirtyColumns.markDirty(
            existing.dirtyColumns,
            NoteColumn.IS_PINNED,
            NoteColumn.UPDATED_AT,
        )
        noteDao.updateMetadataFields(
            id = noteId,
            isPinned = !existing.isPinned,
            isTrashed = existing.isTrashed,
            trashedAt = existing.trashedAt,
            folderId = existing.folderId,
            updatedAt = now,
            dirtyColumns = dirty,
            syncState = SyncState.DIRTY,
        )
    }

    suspend fun trashNote(noteId: String) {
        val existing = noteDao.getNoteById(noteId) ?: return
        if (existing.decryptFailed) return

        val now = nowIsoProvider()
        val dirty = DirtyColumns.markDirty(
            existing.dirtyColumns,
            NoteColumn.IS_TRASHED,
            NoteColumn.TRASHED_AT,
            NoteColumn.UPDATED_AT,
        )
        noteDao.updateMetadataFields(
            id = noteId,
            isPinned = existing.isPinned,
            isTrashed = true,
            trashedAt = now,
            folderId = existing.folderId,
            updatedAt = now,
            dirtyColumns = dirty,
            syncState = SyncState.DIRTY,
        )
    }

    suspend fun restoreNote(noteId: String) {
        val existing = noteDao.getNoteById(noteId) ?: return
        if (existing.decryptFailed) return

        val now = nowIsoProvider()
        val dirty = DirtyColumns.markDirty(
            existing.dirtyColumns,
            NoteColumn.IS_TRASHED,
            NoteColumn.TRASHED_AT,
            NoteColumn.UPDATED_AT,
        )
        noteDao.updateMetadataFields(
            id = noteId,
            isPinned = existing.isPinned,
            isTrashed = false,
            trashedAt = null,
            folderId = existing.folderId,
            updatedAt = now,
            dirtyColumns = dirty,
            syncState = SyncState.DIRTY,
        )
    }

    /**
     * Duplicates [noteId] as a new unpinned active note marked dirty for upload.
     * Skips missing or undecryptable notes.
     */
    suspend fun duplicateNote(noteId: String): String? {
        val existing = noteDao.getNoteById(noteId) ?: return null
        if (existing.decryptFailed) return null

        val newId = UUID.randomUUID().toString()
        val now = nowIsoProvider()
        noteDao.upsertNote(
            NoteEntity(
                id = newId,
                userId = vault.getSession()?.userId ?: existing.userId,
                title = existing.title,
                snippet = existing.snippet,
                bodyHtml = existing.bodyHtml,
                bodyPlain = existing.bodyPlain,
                folderId = existing.folderId,
                isPinned = false,
                isTrashed = false,
                trashedAt = null,
                isHiddenFromApi = existing.isHiddenFromApi,
                createdAt = now,
                updatedAt = now,
                serverUpdatedAt = null,
                dirtyColumns = DirtyColumns.encode(setOf(NoteColumn.ALL)),
                syncState = SyncState.DIRTY,
                decryptFailed = false,
            ),
        )
        return newId
    }

    /**
     * Deletes [noteId] ONLY when its body is blank (`HtmlCodec.isBlankNote`) AND `!decryptFailed`.
     * Must be invoked only on explicit back-navigation to the list, never on app backgrounding.
     */
    suspend fun deleteIfBlank(noteId: String) {
        val existing = noteDao.getNoteById(noteId) ?: return
        if (existing.decryptFailed) return
        if (!HtmlCodec.isBlankNote(existing.bodyHtml)) return

        if (existing.serverUpdatedAt != null && syncEngine != null) {
            syncEngine.deleteNotePermanently(noteId)
        } else {
            noteDao.deleteById(noteId)
            syncDao.clearSyncBase(noteId)
            syncDao.clearIssue(SyncEngine.noteIssueKey(noteId))
        }
    }

    suspend fun deleteNotePermanently(noteId: String) {
        if (syncEngine != null) {
            syncEngine.deleteNotePermanently(noteId)
        } else {
            val existing = noteDao.getNoteById(noteId) ?: return
            if (existing.decryptFailed) return
            noteDao.deleteById(noteId)
            syncDao.clearSyncBase(noteId)
            syncDao.clearIssue(SyncEngine.noteIssueKey(noteId))
        }
    }

    /**
     * Builds a realistic mixed-format note (headings, bold/italic/code paragraphs, bullets,
     * numbered items, checklists, blockquotes) with [lineCount] lines for on-device benchmarking.
     */
    suspend fun createStressTestNote(lineCount: Int = 5000): String {
        require(lineCount >= 1) { "lineCount must be >= 1" }
        val boldMark = listOf(Mark(tag = "b", key = "", open = "<b>"))
        val italicMark = listOf(Mark(tag = "i", key = "", open = "<i>"))
        val codeMark = listOf(Mark(tag = "code", key = "", open = "<code>"))

        val lines = ArrayList<DocLine>(lineCount)
        lines.add(DocLine(kind = "h1", units = plainUnits("Stress Test Benchmark ($lineCount lines)")))

        for (i in 1 until lineCount) {
            val line = when (i % 10) {
                0 -> DocLine(kind = "h2", units = plainUnits("Section ${i / 10}: Performance & Sync"))
                1 -> DocLine(
                    kind = "p",
                    units = plainUnits("Paragraph $i mixes ") +
                        markedUnits("bold emphasis", boldMark) +
                        plainUnits(", ") +
                        markedUnits("italic phrasing", italicMark) +
                        plainUnits(", and ") +
                        markedUnits("AES-256-GCM", codeMark) +
                        plainUnits(" inline tokens."),
                )
                2 -> DocLine(
                    kind = "checkbox",
                    level = 0,
                    checked = (i / 10) % 2 == 0,
                    units = plainUnits("Verify 60fps scroll and caret latency on line $i"),
                )
                3 -> DocLine(
                    kind = "checkbox",
                    level = 1,
                    checked = false,
                    units = plainUnits("Nested checklist item $i under section ${i / 10}"),
                )
                4 -> DocLine(
                    kind = "ul",
                    level = 0,
                    units = plainUnits("Bullet point $i: SQLCipher local FTS5 indexing benchmark"),
                )
                5 -> DocLine(
                    kind = "ul",
                    level = 1,
                    units = plainUnits("Indented detail $i: zero-body list projection query"),
                )
                6 -> DocLine(
                    kind = "ol",
                    level = 0,
                    units = plainUnits("Ordered step $i: 3-way line merge CAS verification"),
                )
                7 -> DocLine(
                    kind = "p",
                    box = "blockquote",
                    units = plainUnits("Quoted architecture note $i: user content stays encrypted on the wire."),
                )
                8 -> DocLine(
                    kind = "h3",
                    units = plainUnits("Subsection $i — Memory & Layout Check"),
                )
                else -> DocLine(
                    kind = "p",
                    units = plainUnits("Standard prose line $i with realistic word lengths for wrapping and diffing."),
                )
            }
            lines.add(line)
        }

        val bodyHtml = HtmlCodec.writeLines(lines)
        val parsed = HtmlCodec.parseTitleAndSnippet(bodyHtml)
        val plain = HtmlCodec.toPlainText(bodyHtml)
        val id = UUID.randomUUID().toString()
        val now = nowIsoProvider()

        noteDao.upsertNote(
            NoteEntity(
                id = id,
                userId = vault.getSession()?.userId,
                title = parsed.title,
                snippet = parsed.snippet,
                bodyHtml = bodyHtml,
                bodyPlain = plain,
                folderId = null,
                isPinned = false,
                isTrashed = false,
                trashedAt = null,
                isHiddenFromApi = false,
                createdAt = now,
                updatedAt = now,
                serverUpdatedAt = null,
                dirtyColumns = DirtyColumns.encode(setOf(NoteColumn.ALL)),
                syncState = SyncState.DIRTY,
                decryptFailed = false,
            ),
        )
        return id
    }

    private fun plainUnits(text: String): List<DocUnit> =
        text.map { ch -> DocUnit(ch = ch.toString()) }

    private fun markedUnits(text: String, marks: List<Mark>): List<DocUnit> =
        text.map { ch -> DocUnit(ch = ch.toString(), marks = marks) }

    companion object {
        const val SEEDED_BLANK_HTML: String = "<html>\n<h1></h1>\n</html>"
    }
}
