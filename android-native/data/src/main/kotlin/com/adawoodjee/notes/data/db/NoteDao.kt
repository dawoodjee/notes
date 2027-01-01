package com.adawoodjee.notes.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

@Dao
interface NoteDao {
    @androidx.room.Insert
    suspend fun beginVoice(draft: VoiceDraft)

    @Query("SELECT * FROM voice_drafts WHERE noteId = :id")
    suspend fun voiceDraft(id: String): VoiceDraft?

    @Query("UPDATE voice_drafts SET transcript = :text, seconds = :seconds WHERE noteId = :id AND token = :token")
    suspend fun checkpointVoice(id: String, token: String, text: String, seconds: Long): Int

    @Query("DELETE FROM voice_drafts WHERE noteId = :id AND token = :token")
    suspend fun removeVoice(id: String, token: String): Int


    @Query(
        """
        SELECT id, title, snippet, updated_at, is_pinned, folder_id, decrypt_failed, sync_state, is_trashed
        FROM notes
        WHERE is_trashed = 0
        ORDER BY is_pinned DESC, updated_at DESC
        """,
    )
    fun observeActiveListItems(): Flow<List<NoteListItem>>

    @Query(
        """
        SELECT id, title, snippet, updated_at, is_pinned, folder_id, decrypt_failed, sync_state, is_trashed
        FROM notes
        WHERE is_trashed = 1
        ORDER BY COALESCE(trashed_at, updated_at) DESC, updated_at DESC
        """,
    )
    fun observeTrashedListItems(): Flow<List<NoteListItem>>

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    fun observeNoteById(id: String): Flow<NoteEntity?>

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    suspend fun getNoteById(id: String): NoteEntity?

    @Upsert
    suspend fun upsertNote(note: NoteEntity)

    @Query(
        """
        UPDATE notes
        SET title = :title,
            snippet = :snippet,
            body_html = :bodyHtml,
            body_plain = :bodyPlain,
            updated_at = :updatedAt,
            dirty_columns = :dirtyColumns,
            sync_state = :syncState
        WHERE id = :id
        """,
    )
    suspend fun updateBodyFields(
        id: String,
        title: String,
        snippet: String,
        bodyHtml: String,
        bodyPlain: String,
        updatedAt: String,
        dirtyColumns: String,
        syncState: String,
    ): Int

    @Query(
        """
        UPDATE notes
        SET is_pinned = :isPinned,
            is_trashed = :isTrashed,
            trashed_at = :trashedAt,
            folder_id = :folderId,
            updated_at = :updatedAt,
            dirty_columns = :dirtyColumns,
            sync_state = :syncState
        WHERE id = :id
        """,
    )
    suspend fun updateMetadataFields(
        id: String,
        isPinned: Boolean,
        isTrashed: Boolean,
        trashedAt: String?,
        folderId: String?,
        updatedAt: String,
        dirtyColumns: String,
        syncState: String,
    ): Int

    @Query("SELECT * FROM notes WHERE dirty_columns != '' ORDER BY updated_at ASC")
    suspend fun getDirtyNotes(): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE user_id IS NULL ORDER BY updated_at ASC")
    suspend fun getUnownedNotes(): List<NoteEntity>

    @Query(
        """
        UPDATE notes
        SET user_id = :userId,
            updated_at = :nowIso,
            dirty_columns = '*',
            sync_state = 'dirty'
        WHERE user_id IS NULL AND decrypt_failed = 0
        """,
    )
    suspend fun claimUnownedNotes(userId: String, nowIso: String)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT id FROM notes")
    suspend fun getAllLocalIds(): List<String>

    @Query("SELECT * FROM notes ORDER BY created_at ASC")
    suspend fun getAllNotes(): List<NoteEntity>

    @Query("DELETE FROM notes")
    suspend fun deleteAll()

    @Query(
        """
        SELECT * FROM notes
        WHERE is_trashed = 1
          AND trashed_at IS NOT NULL
          AND trashed_at <= :cutoffIso
          AND decrypt_failed = 0
        """,
    )
    suspend fun getExpiredTrashedNotes(cutoffIso: String): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE is_trashed = 1")
    suspend fun getTrashedNotes(): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE folder_id IN (:folderIds)")
    suspend fun getNotesInFolders(folderIds: List<String>): List<NoteEntity>

    @RawQuery(observedEntities = [NoteEntity::class])
    fun rawObserveListItems(query: SupportSQLiteQuery): Flow<List<NoteListItem>>

    fun searchActiveListItems(rawQuery: String): Flow<List<NoteListItem>> {
        val query = FtsSupport.buildSearchQuery(rawQuery) ?: return flowOf(emptyList())
        return rawObserveListItems(query)
    }
}
