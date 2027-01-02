package com.adawoodjee.notes.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

/** One image. The picture is an encrypted file beside the database (ImageStore). */
@Entity(tableName = "images")
data class ImageEntity(
    @PrimaryKey val id: String,
    /** The image's own key, base64. Kept open like the notes here: the whole database is encrypted. */
    val key: String,
    val bytes: Int,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "sent_at") val sentAt: String? = null,
    @ColumnInfo(name = "wanted_at") val wantedAt: String? = null,
    @ColumnInfo(name = "saved_at") val savedAt: String? = null,
    /** The server doesn't have this row yet. */
    @ColumnInfo(name = "is_new") val isNew: Boolean = false,
    /** Since when no note here has shown it. */
    @ColumnInfo(name = "unused_since") val unusedSince: Long? = null,
)

@Dao
interface ImageDao {
    @Query("SELECT * FROM images")
    suspend fun all(): List<ImageEntity>

    @Query("SELECT * FROM images WHERE id = :id")
    suspend fun get(id: String): ImageEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun add(image: ImageEntity)

    @Query("UPDATE images SET sent_at = :sentAt, wanted_at = :wantedAt, saved_at = :savedAt, is_new = 0 WHERE id = :id")
    suspend fun setTimes(id: String, sentAt: String?, wantedAt: String?, savedAt: String?)

    @Query("UPDATE images SET unused_since = :since WHERE id = :id")
    suspend fun setUnused(id: String, since: Long?)

    @Query("DELETE FROM images")
    suspend fun deleteAll()

    @Query("SELECT body_html FROM notes WHERE body_html LIKE '%notes-image:%'")
    suspend fun notesWithImages(): List<String>

    @Query("SELECT COUNT(*) FROM notes WHERE decrypt_failed = 1")
    suspend fun unreadableNotes(): Int
}
