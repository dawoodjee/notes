package com.adawoodjee.notes.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncDao {
    @Query("SELECT * FROM note_sync_base WHERE note_id = :noteId LIMIT 1")
    suspend fun getSyncBase(noteId: String): NoteSyncBaseEntity?

    @Upsert
    suspend fun setSyncBase(base: NoteSyncBaseEntity)

    @Query("DELETE FROM note_sync_base WHERE note_id = :noteId")
    suspend fun clearSyncBase(noteId: String)

    @Query("DELETE FROM note_sync_base")
    suspend fun clearAllSyncBases()

    @Query("SELECT * FROM sync_issues WHERE key = :key LIMIT 1")
    suspend fun getIssue(key: String): SyncIssueEntity?

    @Upsert
    suspend fun upsertIssue(issue: SyncIssueEntity)

    @Query("DELETE FROM sync_issues WHERE key = :key")
    suspend fun clearIssue(key: String)

    @Query("DELETE FROM sync_issues")
    suspend fun clearAllIssues()

    @Query("SELECT * FROM sync_issues ORDER BY occurred_at DESC")
    fun observeIssues(): Flow<List<SyncIssueEntity>>

    @Query("SELECT value FROM sync_meta WHERE key = :key LIMIT 1")
    suspend fun getMeta(key: String): String?

    @Upsert
    suspend fun setMeta(meta: SyncMetaEntity)

    @Query("DELETE FROM sync_meta WHERE key = :key")
    suspend fun clearMeta(key: String)

    @Query("DELETE FROM sync_meta")
    suspend fun clearAllMeta()
}
