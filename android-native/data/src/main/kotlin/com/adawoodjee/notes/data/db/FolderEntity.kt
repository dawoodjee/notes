package com.adawoodjee.notes.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.adawoodjee.notes.core.folder.FOLDER_KIND_USER
import com.adawoodjee.notes.core.folder.FolderItem

/**
 * Local decrypted folder storage inside the SQLCipher-encrypted Room database.
 */
@Entity(
    tableName = "folders",
    indices = [
        Index(value = ["parent_id", "sort_order"]),
    ],
)
data class FolderEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "user_id")
    val userId: String? = null,
    @ColumnInfo(name = "parent_id")
    val parentId: String? = null,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "kind", defaultValue = "user")
    val kind: String = FOLDER_KIND_USER,
    @ColumnInfo(name = "depth", defaultValue = "0")
    val depth: Int = 0,
    @ColumnInfo(name = "sort_order", defaultValue = "0")
    val sortOrder: Int = 0,
    @ColumnInfo(name = "include_in_notes", defaultValue = "1")
    val includeInNotes: Boolean = true,
    @ColumnInfo(name = "group_by_date", defaultValue = "0")
    val groupByDate: Boolean = false,
    @ColumnInfo(name = "is_enabled", defaultValue = "1")
    val isEnabled: Boolean = true,
    @ColumnInfo(name = "created_at")
    val createdAt: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
    @ColumnInfo(name = "server_updated_at")
    val serverUpdatedAt: String? = null,
    @ColumnInfo(name = "dirty", defaultValue = "0")
    val dirty: Boolean = false,
    @ColumnInfo(name = "decrypt_failed", defaultValue = "0")
    val decryptFailed: Boolean = false,
)

fun FolderEntity.toFolderItem(): FolderItem = FolderItem(
    id = id,
    userId = userId,
    parentId = parentId,
    name = name,
    kind = kind,
    depth = depth,
    sortOrder = sortOrder,
    includeInNotes = includeInNotes,
    groupByDate = groupByDate,
    isEnabled = isEnabled,
    createdAt = createdAt,
    updatedAt = updatedAt,
    decryptFailed = decryptFailed,
)
