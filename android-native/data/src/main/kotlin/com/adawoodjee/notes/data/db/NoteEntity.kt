package com.adawoodjee.notes.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object SyncState {
    const val CLEAN: String = "clean"
    const val DIRTY: String = "dirty"
    const val CONFLICT: String = "conflict"
    const val DECRYPT_FAILED: String = "decrypt_failed"
}

/**
 * Local decrypted note storage inside the SQLCipher-encrypted Room database.
 */
@Entity(
    tableName = "notes",
    indices = [
        Index(value = ["is_trashed", "is_pinned", "updated_at"]),
    ],
)
data class NoteEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "user_id")
    val userId: String?,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "snippet")
    val snippet: String,
    @ColumnInfo(name = "body_html")
    val bodyHtml: String,
    @ColumnInfo(name = "body_plain")
    val bodyPlain: String,
    @ColumnInfo(name = "folder_id")
    val folderId: String?,
    @ColumnInfo(name = "is_pinned")
    val isPinned: Boolean,
    @ColumnInfo(name = "is_trashed")
    val isTrashed: Boolean,
    @ColumnInfo(name = "trashed_at")
    val trashedAt: String?,
    @ColumnInfo(name = "is_hidden_from_api")
    val isHiddenFromApi: Boolean,
    @ColumnInfo(name = "created_at")
    val createdAt: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
    @ColumnInfo(name = "server_updated_at")
    val serverUpdatedAt: String?,
    @ColumnInfo(name = "dirty_columns")
    val dirtyColumns: String,
    @ColumnInfo(name = "sync_state")
    val syncState: String,
    @ColumnInfo(name = "decrypt_failed")
    val decryptFailed: Boolean,
)
