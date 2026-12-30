package com.adawoodjee.notes.data.sync

import com.adawoodjee.notes.core.dataio.ArchiveLayout
import com.adawoodjee.notes.core.dataio.ExportScope
import com.adawoodjee.notes.core.dataio.ImportDir
import com.adawoodjee.notes.core.dataio.ImportFile
import com.adawoodjee.notes.core.dataio.ImportZipEntry
import com.adawoodjee.notes.core.dataio.LayoutFolder
import com.adawoodjee.notes.core.dataio.LayoutNote
import com.adawoodjee.notes.core.dataio.MarkdownCodec
import com.adawoodjee.notes.core.document.DocLine
import com.adawoodjee.notes.core.document.DocUnit
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.document.Mark
import com.adawoodjee.notes.core.folder.FOLDER_KIND_USER
import com.adawoodjee.notes.core.folder.FolderTree
import com.adawoodjee.notes.core.folder.MAX_FOLDER_DEPTH
import com.adawoodjee.notes.core.settings.isValidSettingKey
import com.adawoodjee.notes.core.settings.settingRowId
import com.adawoodjee.notes.core.sync.DirtyColumns
import com.adawoodjee.notes.core.sync.NoteColumn
import com.adawoodjee.notes.data.db.AccountDeletionDao
import com.adawoodjee.notes.data.db.AccountDeletionEntity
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
import com.adawoodjee.notes.data.db.UserSettingDao
import com.adawoodjee.notes.data.db.UserSettingEntity
import com.adawoodjee.notes.data.db.toFolderItem
import com.adawoodjee.notes.data.security.Vault
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

enum class ImportPlacement {
    NEW_FOLDER,
    ROOT,
}

data class ImportSummary(
    val importedNotes: Int,
    val importedTrashed: Int,
    val createdFolders: Int,
    val skippedCount: Int,
    val fromThisApp: Boolean,
)

data class ExportSummary(
    val noteCount: Int,
    val trashedCount: Int,
    val skippedCount: Int,
    val simplifiedCount: Int,
)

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
    private val userSettingDao: UserSettingDao? = null,
    private val accountDeletionDao: AccountDeletionDao? = null,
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

    fun observeUserSettings(userId: String): Flow<List<UserSettingEntity>> =
        userSettingDao?.observeSettingsForUser(userId) ?: flowOf(emptyList())

    suspend fun getUserSettings(userId: String): List<UserSettingEntity> =
        userSettingDao?.getSettingsForUser(userId) ?: emptyList()

    suspend fun saveSyncedSetting(userId: String, key: String, valueJson: String) {
        require(userId.isNotBlank()) { "userId must not be blank" }
        require(isValidSettingKey(key)) { "Invalid setting key: $key" }
        require(valueJson.length <= MAX_SETTING_VALUE_LENGTH) {
            "Setting value exceeds $MAX_SETTING_VALUE_LENGTH characters"
        }
        val dao = userSettingDao ?: return
        dao.upsert(
            UserSettingEntity(
                id = settingRowId(userId, key),
                userId = userId,
                key = key,
                value = valueJson,
                updatedAt = nowIsoProvider(),
                dirty = true,
            ),
        )
    }

    fun observePendingDeletion(userId: String): Flow<AccountDeletionEntity?> =
        accountDeletionDao?.observePendingDeletion(userId) ?: flowOf(null)

    suspend fun getPendingDeletion(userId: String): AccountDeletionEntity? =
        accountDeletionDao?.getPendingDeletion(userId)

    suspend fun clearAllSyncIssues() {
        syncDao.clearAllIssues()
    }

    suspend fun wipeLocalDataOnSignOut() {
        vault.clearSessionAndAccountKey()
        if (syncEngine != null) {
            syncEngine.clearAllLocalTables()
        }
        noteDao.deleteAll()
        folderDao?.deleteAll()
        syncDao.clearAllSyncBases()
        syncDao.clearAllIssues()
        syncDao.clearAllMeta()
        undoHistoryDao?.deleteAll()
        userSettingDao?.deleteAll()
        accountDeletionDao?.deleteAll()
    }

    /**
     * Exports local decrypted notes and folder hierarchy to [outputStream] as a UTF-8 ZIP archive.
     * Calls [ZipOutputStream.finish] in `finally` without closing [outputStream].
     */
    suspend fun exportNotesZip(
        outputStream: OutputStream,
        scope: ExportScope = ExportScope.Everything,
    ): ExportSummary {
        val folders = folderDao?.getAllFolders().orEmpty().filter { it.isEnabled }
        val notes = noteDao.getAllNotes()

        val layoutFolders = folders.map { f ->
            LayoutFolder(
                id = f.id,
                name = if (f.decryptFailed) "Unreadable folder" else f.name,
                parentId = f.parentId,
                includeInNotes = f.includeInNotes,
            )
        }
        val layoutNotes = notes.map { n ->
            LayoutNote(
                id = n.id,
                title = n.title,
                body = n.bodyHtml,
                folderId = n.folderId,
                isTrashed = n.isTrashed,
                decryptFailed = n.decryptFailed,
            )
        }

        val plan = ArchiveLayout.planExport(
            folders = layoutFolders,
            notes = layoutNotes,
            scope = scope,
            exportedAt = nowIsoProvider(),
        )

        val zos = ZipOutputStream(outputStream, StandardCharsets.UTF_8)
        try {
            for (entry in plan.entries) {
                zos.putNextEntry(ZipEntry(entry.path))
                if (!entry.path.endsWith("/") && entry.content.isNotEmpty()) {
                    zos.write(entry.content.toByteArray(StandardCharsets.UTF_8))
                }
                zos.closeEntry()
            }
        } finally {
            zos.finish()
        }

        return ExportSummary(
            noteCount = plan.noteCount,
            trashedCount = plan.trashedCount,
            skippedCount = plan.skipped.size,
            simplifiedCount = plan.simplified.size,
        )
    }

    /**
     * Imports notes and folders from a UTF-8 Markdown/text ZIP stream with zip-slip and
     * decompression size guards (> 10 MB per entry or > 50 MB total rejected).
     */
    suspend fun importNotesZip(
        inputStream: InputStream,
        placement: ImportPlacement = ImportPlacement.NEW_FOLDER,
        rootFolderName: String = "Imported Notes",
    ): ImportSummary {
        val rawEntries = readGuardedZipEntries(inputStream)
        val tree = ArchiveLayout.buildImportTree(rawEntries)

        var importedNotes = 0
        var importedTrashed = 0
        var createdFolders = 0
        var skippedCount = tree.ignored.size

        val existingFolders = folderDao?.getAllFolders().orEmpty().filter { !it.decryptFailed }
        val folderIndex = HashMap<String, FolderEntity>(existingFolders.size + 8)
        fun folderKey(parentId: String?, name: String): String =
            "${parentId.orEmpty()}/${name.trim().lowercase()}"
        for (f in existingFolders) {
            folderIndex[folderKey(f.parentId, f.name)] = f
        }

        suspend fun ensureFolder(parentId: String?, name: String): FolderEntity? {
            val dao = folderDao ?: return null
            val trimmed = name.trim()
            if (trimmed.isEmpty()) return null
            val key = folderKey(parentId, trimmed)
            val existing = folderIndex[key]
            if (existing != null) return existing

            val createdId = createFolder(parentId = parentId, name = trimmed) ?: return null
            val created = dao.getFolderById(createdId) ?: return null
            folderIndex[key] = created
            createdFolders++
            return created
        }

        val hasAnyContent =
            tree.root.files.isNotEmpty() || tree.root.dirs.isNotEmpty() || tree.trash.isNotEmpty()
        val baseFolder: FolderEntity? = if (
            placement == ImportPlacement.NEW_FOLDER &&
            folderDao != null &&
            hasAnyContent
        ) {
            val safeRoot = rootFolderName.trim().ifEmpty { "Imported Notes" }
            ensureFolder(parentId = null, name = safeRoot)
        } else {
            null
        }

        fun convertFileToHtml(file: ImportFile): String {
            val markdown = if (tree.fromThisApp) {
                file.text
            } else {
                ArchiveLayout.withTitleHeading(file.text, file.stem)
            }
            return MarkdownCodec.markdownToHtml(markdown)
        }

        suspend fun insertImportedNote(bodyHtml: String, folderId: String?, isTrashed: Boolean) {
            val enriched = HtmlCodec.toEnrichedHtml(bodyHtml)
            val parsed = HtmlCodec.parseTitleAndSnippet(enriched)
            val plain = HtmlCodec.toPlainText(enriched)
            val now = nowIsoProvider()
            noteDao.upsertNote(
                NoteEntity(
                    id = UUID.randomUUID().toString(),
                    userId = vault.getSession()?.userId,
                    title = parsed.title,
                    snippet = parsed.snippet,
                    bodyHtml = enriched,
                    bodyPlain = plain,
                    folderId = folderId,
                    isPinned = false,
                    isTrashed = isTrashed,
                    trashedAt = if (isTrashed) now else null,
                    isHiddenFromApi = false,
                    createdAt = now,
                    updatedAt = now,
                    serverUpdatedAt = null,
                    dirtyColumns = DirtyColumns.encode(setOf(NoteColumn.ALL)),
                    syncState = SyncState.DIRTY,
                    decryptFailed = false,
                ),
            )
        }

        fun flattenDir(dir: ImportDir): ImportDir {
            val collected = ArrayList<ImportFile>()
            fun collect(d: ImportDir) {
                collected.addAll(d.files)
                for (sub in d.dirs) collect(sub)
            }
            collect(dir)
            return ImportDir(name = dir.name, files = collected, dirs = emptyList())
        }

        suspend fun walk(dir: ImportDir, currentFolder: FolderEntity?, currentDepth: Int) {
            for (file in dir.files) {
                val html = convertFileToHtml(file)
                if (html.isBlank() || HtmlCodec.isBlankNote(html)) {
                    skippedCount++
                    continue
                }
                insertImportedNote(
                    bodyHtml = html,
                    folderId = currentFolder?.id,
                    isTrashed = false,
                )
                importedNotes++
            }

            for (sub in dir.dirs) {
                val nextDepth = currentDepth + 1
                if (folderDao == null || nextDepth > MAX_IMPORT_FOLDER_DEPTH) {
                    walk(flattenDir(sub), currentFolder, currentDepth)
                    continue
                }
                val child = ensureFolder(parentId = currentFolder?.id, name = sub.name)
                if (child == null) {
                    walk(flattenDir(sub), currentFolder, currentDepth)
                } else {
                    walk(sub, child, child.depth)
                }
            }
        }

        val startDepth = baseFolder?.depth ?: -1
        walk(tree.root, baseFolder, startDepth)

        fun existingFolderForPath(path: List<String>): FolderEntity? {
            if (path.isEmpty()) return null
            var current: FolderEntity? = baseFolder
            for (segment in path) {
                val next = folderIndex[folderKey(current?.id, segment)] ?: return null
                current = next
            }
            return current
        }

        for (trashed in tree.trash) {
            val html = convertFileToHtml(trashed.toImportFile())
            if (html.isBlank() || HtmlCodec.isBlankNote(html)) {
                skippedCount++
                continue
            }
            val resolvedFolder = existingFolderForPath(trashed.folderPath)
            insertImportedNote(
                bodyHtml = html,
                folderId = resolvedFolder?.id,
                isTrashed = true,
            )
            importedTrashed++
        }

        return ImportSummary(
            importedNotes = importedNotes,
            importedTrashed = importedTrashed,
            createdFolders = createdFolders,
            skippedCount = skippedCount,
            fromThisApp = tree.fromThisApp,
        )
    }

    private fun readGuardedZipEntries(inputStream: InputStream): List<ImportZipEntry> {
        val entries = ArrayList<ImportZipEntry>()
        val zis = ZipInputStream(inputStream, StandardCharsets.UTF_8)
        val buffer = ByteArray(8 * 1024)
        var totalBytes = 0L

        var zipEntry = zis.nextEntry
        while (zipEntry != null) {
            val rawName = zipEntry.name
            validateSafeZipPath(rawName)
            if (entries.size >= MAX_IMPORT_ENTRY_COUNT) {
                throw IllegalArgumentException("ZIP archive contains too many entries (> $MAX_IMPORT_ENTRY_COUNT)")
            }

            if (zipEntry.isDirectory || rawName.endsWith("/") || rawName.endsWith("\\")) {
                entries.add(ImportZipEntry(path = rawName, text = null))
            } else {
                if (zipEntry.size > MAX_IMPORT_ENTRY_BYTES) {
                    throw IllegalArgumentException("ZIP entry '$rawName' exceeds 10 MB limit")
                }
                val entryOut = ByteArrayOutputStream()
                var entryBytes = 0L
                while (true) {
                    val read = zis.read(buffer)
                    if (read == -1) break
                    entryBytes += read
                    totalBytes += read
                    if (entryBytes > MAX_IMPORT_ENTRY_BYTES) {
                        throw IllegalArgumentException("ZIP entry '$rawName' exceeds 10 MB limit")
                    }
                    if (totalBytes > MAX_IMPORT_TOTAL_BYTES) {
                        throw IllegalArgumentException("ZIP archive expands beyond 50 MB total limit")
                    }
                    entryOut.write(buffer, 0, read)
                }
                val text = String(entryOut.toByteArray(), StandardCharsets.UTF_8)
                entries.add(ImportZipEntry(path = rawName, text = text))
            }

            zis.closeEntry()
            zipEntry = zis.nextEntry
        }

        return entries
    }

    private fun validateSafeZipPath(rawPath: String) {
        if (rawPath.contains('\u0000')) {
            throw IllegalArgumentException("Invalid NUL character in ZIP entry path")
        }
        val normalized = rawPath.replace('\\', '/')
        if (normalized.startsWith("/") || WINDOWS_DRIVE_PREFIX_RE.containsMatchIn(normalized)) {
            throw IllegalArgumentException("Absolute ZIP entry path rejected: $rawPath")
        }
        if (normalized.split('/').any { it == ".." }) {
            throw IllegalArgumentException("Zip-slip traversal path rejected: $rawPath")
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
        const val UNDO_HISTORY_KEEP_LIMIT: Int = 50
        const val MAX_SETTING_VALUE_LENGTH: Int = 4096
        const val MAX_IMPORT_ENTRY_BYTES: Long = 10L * 1024L * 1024L
        const val MAX_IMPORT_TOTAL_BYTES: Long = 50L * 1024L * 1024L
        const val MAX_IMPORT_FOLDER_DEPTH: Int = MAX_FOLDER_DEPTH
        private const val MAX_IMPORT_ENTRY_COUNT: Int = 10_000
        private val WINDOWS_DRIVE_PREFIX_RE: Regex = Regex("^[A-Za-z]:")
    }
}
