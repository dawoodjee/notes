package com.adawoodjee.notes.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface FolderDao {
    @Query(
        """
        SELECT * FROM folders
        WHERE is_enabled = 1
        ORDER BY sort_order ASC, created_at ASC
        """,
    )
    fun observeEnabledFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders ORDER BY sort_order ASC, created_at ASC")
    fun observeAllFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders ORDER BY sort_order ASC, created_at ASC")
    suspend fun getAllFolders(): List<FolderEntity>

    @Query("SELECT * FROM folders WHERE id = :id LIMIT 1")
    suspend fun getFolderById(id: String): FolderEntity?

    @Query(
        """
        SELECT * FROM folders
        WHERE dirty = 1
        ORDER BY depth ASC, sort_order ASC
        """,
    )
    suspend fun getDirtyFolders(): List<FolderEntity>

    @Upsert
    suspend fun upsertFolder(folder: FolderEntity)

    @Query("DELETE FROM folders WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query(
        """
        UPDATE folders
        SET user_id = :userId,
            updated_at = :nowIso,
            dirty = 1
        WHERE user_id IS NULL AND decrypt_failed = 0
        """,
    )
    suspend fun claimUnownedFolders(userId: String, nowIso: String)

    @Query("SELECT id FROM folders")
    suspend fun getAllFolderIds(): List<String>

    @Query("DELETE FROM folders")
    suspend fun deleteAll()
}
