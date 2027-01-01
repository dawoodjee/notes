package com.adawoodjee.notes.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface UndoHistoryDao {
    @Query("SELECT * FROM undo_history WHERE note_id = :noteId LIMIT 1")
    suspend fun getHistory(noteId: String): UndoHistoryEntity?

    @Upsert
    suspend fun upsert(entity: UndoHistoryEntity)

    @Query("DELETE FROM undo_history WHERE note_id = :noteId")
    suspend fun deleteByNoteId(noteId: String)

    @Query("DELETE FROM undo_history")
    suspend fun deleteAll()

    @Query(
        """
        DELETE FROM undo_history
        WHERE note_id NOT IN (
            SELECT note_id FROM undo_history
            ORDER BY used_at DESC, note_id ASC
            LIMIT :limit
        )
        """,
    )
    suspend fun pruneOldestBeyond(limit: Int)
}
