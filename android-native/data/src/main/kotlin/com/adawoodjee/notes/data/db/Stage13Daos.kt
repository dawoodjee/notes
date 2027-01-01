package com.adawoodjee.notes.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface UserSettingDao {
    @Query("SELECT * FROM user_settings WHERE user_id = :userId ORDER BY key ASC")
    fun observeSettingsForUser(userId: String): Flow<List<UserSettingEntity>>

    @Query("SELECT * FROM user_settings WHERE user_id = :userId ORDER BY key ASC")
    suspend fun getSettingsForUser(userId: String): List<UserSettingEntity>

    @Query("SELECT * FROM user_settings WHERE user_id = :userId AND key = :key LIMIT 1")
    suspend fun getSetting(userId: String, key: String): UserSettingEntity?

    @Query("SELECT * FROM user_settings WHERE dirty = 1 ORDER BY updated_at ASC")
    suspend fun getDirtySettings(): List<UserSettingEntity>

    @Upsert
    suspend fun upsert(setting: UserSettingEntity)

    @Query("DELETE FROM user_settings")
    suspend fun deleteAll()
}

@Dao
interface AccountDeletionDao {
    @Query("SELECT * FROM account_deletions WHERE user_id = :userId LIMIT 1")
    fun observePendingDeletion(userId: String): Flow<AccountDeletionEntity?>

    @Query("SELECT * FROM account_deletions WHERE user_id = :userId LIMIT 1")
    suspend fun getPendingDeletion(userId: String): AccountDeletionEntity?

    @Upsert
    suspend fun upsert(deletion: AccountDeletionEntity)

    @Query("DELETE FROM account_deletions WHERE user_id = :userId")
    suspend fun deleteForUser(userId: String)

    @Query("DELETE FROM account_deletions")
    suspend fun deleteAll()
}
