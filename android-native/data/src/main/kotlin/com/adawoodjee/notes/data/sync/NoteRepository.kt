package com.adawoodjee.notes.data.sync

import com.adawoodjee.notes.core.document.DocLine
import com.adawoodjee.notes.core.document.DocUnit
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.document.Mark
import com.adawoodjee.notes.core.folder.FOLDER_KIND_USER
import com.adawoodjee.notes.core.folder.FolderTree
import com.adawoodjee.notes.core.folder.MAX_FOLDER_DEPTH
import com.adawoodjee.notes.core.sync.DirtyColumns
import com.adawoodjee.notes.core.sync.NoteColumn
import com.adawoodjee.notes.data.db.FolderDao
import com.adawoodjee.notes.data.db.FolderEntity
import com.adawoodjee.notes.data.db.NoteDao
import com.adawoodjee.notes.data.db.NoteEntity
import com.adawoodjee.notes.data.db.NoteListItem
import com.adawoodjee.notes.data.db.SyncDao
import com.adawoodjee.notes.data.db.SyncIssueEntity
import com.adawoodjee.notes.data.db.SyncState
import com.adawoodjee.notes.data.db.UndoHistoryDao
import com.adawoodjee.notes.data.db.UndoHistoryEntity
import com.adawoodjee.notes.data.db.toFolderItem
import com.adawoodjee.notes.data.security.Vault
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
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
    private val folderDao: FolderDao? = null,
    private val undoHistoryDao: UndoHistoryDao? = null,
) {
    val syncStatus: StateFlow<SyncStatus> =
        syncEngine?.syncStatus ?: MutableStateFlow(SyncStatus.Idle)

    fun observeActiveNotes(): Flow<List<NoteListItem>> = noteDao.observeActiveListItems()

    fun observeTrashedNotes(): Flow<List<NoteListItem>> = noteDao.observeTrashedListItems()

    fun observeFolders(): Flow<List<FolderEntity>> =
        folderDao?.observeEnabledFolders() ?: flowOf(emptyList())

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
        undoHistoryDao?.deleteByNoteId(noteId)
    }

    suspend fun deleteNotePermanently(noteId: String) {
        val existing = noteDao.getNoteById(noteId)
        if (existing?.decryptFailed == true) return
        if (syncEngine != null) {
            syncEngine.deleteNotePermanently(noteId)
        } else if (existing != null) {
            noteDao.deleteById(noteId)
            syncDao.clearSyncBase(noteId)
            syncDao.clearIssue(SyncEngine.noteIssueKey(noteId))
        }
        undoHistoryDao?.deleteByNoteId(noteId)
    }

    suspend fun createFolder(parentId: String?, name: String): String? {
        val dao = folderDao ?: return null
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null

        var depth = 0
        if (parentId != null) {
            val parent = dao.getFolderById(parentId) ?: return null
            depth = parent.depth + 1
            if (depth > MAX_FOLDER_DEPTH) return null
        }

        val allFolders = dao.getAllFolders()
        val maxSiblingSortOrder = allFolders
            .asSequence()
            .filter { it.parentId == parentId }
            .maxOfOrNull { it.sortOrder } ?: -1

        val id = UUID.randomUUID().toString()
        val now = nowIsoProvider()
        dao.upsertFolder(
            FolderEntity(
                id = id,
                userId = vault.getSession()?.userId,
                parentId = parentId,
                name = trimmed,
                kind = FOLDER_KIND_USER,
                depth = depth,
                sortOrder = maxSiblingSortOrder + 1,
                includeInNotes = true,
                groupByDate = false,
                isEnabled = true,
                createdAt = now,
                updatedAt = now,
                serverUpdatedAt = null,
                dirty = true,
                decryptFailed = false,
            ),
        )
        return id
    }

    suspend fun renameFolder(folderId: String, newName: String) {
        val dao = folderDao ?: return
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        val existing = dao.getFolderById(folderId) ?: return
        if (existing.decryptFailed || existing.kind != FOLDER_KIND_USER) return
        if (existing.name == trimmed) return

        dao.upsertFolder(
            existing.copy(
                name = trimmed,
                updatedAt = nowIsoProvider(),
                dirty = true,
            ),
        )
    }

    suspend fun toggleFolderIncludeInNotes(folderId: String) {
        val dao = folderDao ?: return
        val existing = dao.getFolderById(folderId) ?: return
        if (existing.decryptFailed) return

        dao.upsertFolder(
            existing.copy(
                includeInNotes = !existing.includeInNotes,
                updatedAt = nowIsoProvider(),
                dirty = true,
            ),
        )
    }

    suspend fun toggleFolderGroupByDate(folderId: String) {
        val dao = folderDao ?: return
        val existing = dao.getFolderById(folderId) ?: return
        if (existing.decryptFailed) return

        dao.upsertFolder(
            existing.copy(
                groupByDate = !existing.groupByDate,
                updatedAt = nowIsoProvider(),
                dirty = true,
            ),
        )
    }

    suspend fun reorderTopLevelFolder(folderId: String, direction: Int) {
        val dao = folderDao ?: return
        if (direction == 0) return
        val step = if (direction > 0) 1 else -1

        val moving = dao.getFolderById(folderId) ?: return
        if (moving.parentId != null || moving.kind != FOLDER_KIND_USER || moving.decryptFailed) {
            return
        }

        val siblings = dao.getAllFolders()
            .filter {
                it.isEnabled &&
                    it.parentId == null &&
                    it.kind == FOLDER_KIND_USER &&
                    !it.decryptFailed
            }

        val index = siblings.indexOfFirst { it.id == folderId }
        val targetIndex = index + step
        if (index < 0 || targetIndex !in siblings.indices) return

        val a = siblings[index]
        val b = siblings[targetIndex]
        val now = nowIsoProvider()

        if (a.sortOrder == b.sortOrder) {
            val reordered = siblings.toMutableList().apply {
                set(index, b)
                set(targetIndex, a)
            }
            for ((seqIndex, folder) in reordered.withIndex()) {
                if (folder.sortOrder != seqIndex || folder.id == a.id || folder.id == b.id) {
                    dao.upsertFolder(
                        folder.copy(
                            sortOrder = seqIndex,
                            updatedAt = now,
                            dirty = true,
                        ),
                    )
                }
            }
        } else {
            dao.upsertFolder(
                a.copy(
                    sortOrder = b.sortOrder,
                    updatedAt = now,
                    dirty = true,
                ),
            )
            dao.upsertFolder(
                b.copy(
                    sortOrder = a.sortOrder,
                    updatedAt = now,
                    dirty = true,
                ),
            )
        }
    }

    suspend fun deleteFolderAndTrashNotes(folderId: String) {
        val dao = folderDao ?: return
        val root = dao.getFolderById(folderId) ?: return
        if (root.kind != FOLDER_KIND_USER || root.decryptFailed) return

        val allItems = dao.getAllFolders().map { it.toFolderItem() }
        val tree = FolderTree.buildTree(allItems, emptyMap())
        val subtreeIds = FolderTree.collectSubtreeIds(tree, folderId).ifEmpty { listOf(folderId) }

        val now = nowIsoProvider()
        val notesInSubtree = noteDao.getNotesInFolders(subtreeIds)
        for (note in notesInSubtree) {
            if (note.decryptFailed) {
                noteDao.upsertNote(note.copy(folderId = null))
                continue
            }
            val trashedAt = if (note.isTrashed && note.trashedAt != null) note.trashedAt else now
            val dirty = DirtyColumns.markDirty(
                note.dirtyColumns,
                NoteColumn.FOLDER_ID,
                NoteColumn.IS_TRASHED,
                NoteColumn.TRASHED_AT,
                NoteColumn.UPDATED_AT,
            )
            noteDao.updateMetadataFields(
                id = note.id,
                isPinned = note.isPinned,
                isTrashed = true,
                trashedAt = trashedAt,
                folderId = null,
                updatedAt = now,
                dirtyColumns = dirty,
                syncState = SyncState.DIRTY,
            )
        }

        if (syncEngine != null) {
            syncEngine.deleteFolderPermanently(subtreeIds, folderId)
        }
        dao.deleteByIds(subtreeIds)
    }

    suspend fun moveNotesToFolder(noteIds: List<String>, folderId: String?) {
        if (noteIds.isEmpty()) return
        val now = nowIsoProvider()
        for (noteId in noteIds) {
            val existing = noteDao.getNoteById(noteId) ?: continue
            if (existing.decryptFailed) continue
            val dirty = DirtyColumns.markDirty(
                existing.dirtyColumns,
                NoteColumn.FOLDER_ID,
                NoteColumn.UPDATED_AT,
            )
            noteDao.updateMetadataFields(
                id = noteId,
                isPinned = existing.isPinned,
                isTrashed = existing.isTrashed,
                trashedAt = existing.trashedAt,
                folderId = folderId,
                updatedAt = now,
                dirtyColumns = dirty,
                syncState = SyncState.DIRTY,
            )
        }
    }

    suspend fun emptyTrash() {
        for (note in noteDao.getTrashedNotes()) {
            if (note.decryptFailed) continue
            deleteNotePermanently(note.id)
        }
    }

    suspend fun purgeExpiredTrash(retentionDays: Long = SyncEngine.DEFAULT_TRASH_RETENTION_DAYS) {
        if (syncEngine != null) {
            syncEngine.purgeExpiredTrash(retentionDays)
        } else {
            val nowInstant = try {
                Instant.parse(nowIsoProvider())
            } catch (_: Exception) {
                Instant.now()
            }
            val cutoffIso = nowInstant.minusSeconds(retentionDays * 86_400L).toString()
            for (note in noteDao.getExpiredTrashedNotes(cutoffIso)) {
                if (note.decryptFailed) continue
                deleteNotePermanently(note.id)
            }
        }
    }

    suspend fun loadUndoHistory(noteId: String): String? =
        undoHistoryDao?.getHistory(noteId)?.historyJson

    suspend fun saveUndoHistory(noteId: String, historyJson: String) {
        val dao = undoHistoryDao ?: return
        dao.upsert(
            UndoHistoryEntity(
                noteId = noteId,
                historyJson = historyJson,
                usedAt = nowIsoProvider(),
            ),
        )
        dao.pruneOldestBeyond(UNDO_HISTORY_KEEP_LIMIT)
    }

    suspend fun clearAllUndoHistory() {
        undoHistoryDao?.deleteAll()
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
        const val UNDO_HISTORY_KEEP_LIMIT: Int = 50
    }
}
