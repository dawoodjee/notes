package com.adawoodjee.notes.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import androidx.room.withTransaction

/** Local only. No PCM, recognition credentials or synced note fields. */
@Entity(tableName = "voice_drafts", foreignKeys = [ForeignKey(
    entity = NoteEntity::class, parentColumns = ["id"], childColumns = ["noteId"],
    onDelete = ForeignKey.CASCADE,
)])
data class VoiceDraft(
    @PrimaryKey val noteId: String,
    val token: String,
    val transcript: String,
    val seconds: Long,
    val segment: String,
    val start: Int,
    val end: Int,
    val fingerprint: String,
)

/** A crash can leave either the draft or the new body, never a committed copy of both. */
suspend fun NotesDatabase.commitVoice(draft: VoiceDraft, expectedHtml: String, save: suspend () -> Unit) {
    withTransaction {
        val note = checkNotNull(noteDao().getNoteById(draft.noteId))
        check(!note.isTrashed && !note.decryptFailed && note.bodyHtml == expectedHtml)
        check(noteDao().removeVoice(draft.noteId, draft.token) == 1)
        save()
    }
}
