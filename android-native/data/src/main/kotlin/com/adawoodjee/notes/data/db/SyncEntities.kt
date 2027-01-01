package com.adawoodjee.notes.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Last decrypted `body_html` this device and the server agreed on, used as the
 * common ancestor for 3-way merges (`NoteMerger.planUpload`).
 */
@Entity(tableName = "note_sync_base")
data class NoteSyncBaseEntity(
    @PrimaryKey
    @ColumnInfo(name = "note_id")
    val noteId: String,
    @ColumnInfo(name = "body_html")
    val bodyHtml: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
)

/**
 * Durable per-note or app-level sync issue surfaced in Settings > Advanced.
 */
@Entity(tableName = "sync_issues")
data class SyncIssueEntity(
    @PrimaryKey
    @ColumnInfo(name = "key")
    val key: String,
    @ColumnInfo(name = "note_id")
    val noteId: String?,
    @ColumnInfo(name = "message")
    val message: String,
    @ColumnInfo(name = "occurred_at")
    val occurredAt: String,
    @ColumnInfo(name = "occurrences", defaultValue = "1")
    val occurrences: Int = 1,
    @ColumnInfo(name = "first_occurred_at", defaultValue = "")
    val firstOccurredAt: String = occurredAt,
)

/**
 * Key-value metadata for sync state (such as `last_pull_cursor`).
 */
@Entity(tableName = "sync_meta")
data class SyncMetaEntity(
    @PrimaryKey
    @ColumnInfo(name = "key")
    val key: String,
    @ColumnInfo(name = "value")
    val value: String,
)
