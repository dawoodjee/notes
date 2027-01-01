package com.adawoodjee.notes.data.db

import androidx.room.ColumnInfo

/**
 * Lightweight list projection for active/trashed/search note lists.
 * Deliberately omits `body_html` and `body_plain` so scrolling never loads large note bodies.
 */
data class NoteListItem(
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "snippet")
    val snippet: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
    @ColumnInfo(name = "is_pinned")
    val isPinned: Boolean,
    @ColumnInfo(name = "folder_id")
    val folderId: String?,
    @ColumnInfo(name = "decrypt_failed")
    val decryptFailed: Boolean,
    @ColumnInfo(name = "sync_state")
    val syncState: String,
    @ColumnInfo(name = "is_trashed")
    val isTrashed: Boolean,
)
