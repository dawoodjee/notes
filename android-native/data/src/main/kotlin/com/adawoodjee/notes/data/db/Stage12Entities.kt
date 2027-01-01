package com.adawoodjee.notes.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Local-only per-note undo/redo snapshot history (retained for the 50 most recently edited notes).
 */
@Entity(tableName = "undo_history")
data class UndoHistoryEntity(
    @PrimaryKey
    @ColumnInfo(name = "note_id")
    val noteId: String,
    @ColumnInfo(name = "history_json")
    val historyJson: String,
    @ColumnInfo(name = "used_at")
    val usedAt: String,
)

/**
 * Synced per-account preference key-value entry (`user_settings`).
 */
@Entity(
    tableName = "user_settings",
    indices = [
        Index(value = ["user_id", "key"], unique = true),
    ],
)
data class UserSettingEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "user_id")
    val userId: String,
    @ColumnInfo(name = "key")
    val key: String,
    @ColumnInfo(name = "value")
    val value: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
    @ColumnInfo(name = "dirty", defaultValue = "0")
    val dirty: Boolean = false,
)

/**
 * Pending grace-period account deletion marker (`account_deletions`).
 */
@Entity(tableName = "account_deletions")
data class AccountDeletionEntity(
    @PrimaryKey
    @ColumnInfo(name = "user_id")
    val userId: String,
    @ColumnInfo(name = "requested_at")
    val requestedAt: String,
    @ColumnInfo(name = "purge_after")
    val purgeAfter: String,
)
