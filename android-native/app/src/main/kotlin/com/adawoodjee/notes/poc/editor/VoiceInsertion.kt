package com.adawoodjee.notes.poc.editor

import com.adawoodjee.notes.core.document.FindMatch
import com.adawoodjee.notes.core.document.NoteDocument
import com.adawoodjee.notes.core.document.TextBlockSegment
import com.adawoodjee.notes.data.db.VoiceDraft
import java.security.MessageDigest
import java.util.UUID

private fun String.fingerprint() = android.util.Base64.encodeToString(
    MessageDigest.getInstance("SHA-256").digest(toByteArray()), android.util.Base64.NO_WRAP,
)

internal fun SegmentEditorController.voiceAnchor(noteId: String, appendIfUnfocused: Boolean = false): VoiceDraft? {
    val target = voiceEditor() ?: return null
    val append = appendIfUnfocused && !target.hasFocus() && target.selectionStart == 0 && target.selectionEnd == 0
    val a = if (append) target.length() else target.selectionStart.coerceAtLeast(0)
    val b = if (append) a else target.selectionEnd.coerceAtLeast(0)
    return VoiceDraft(noteId, UUID.randomUUID().toString(), "", 0,
        target.editorSegmentId ?: return null, minOf(a, b), maxOf(a, b), flushHtmlNow().fingerprint())
}

internal class VoiceInsertion(val html: String, val display: () -> Unit)

/** Stage the edit off the live buffer. A failed transaction leaves the cursor and undo stack intact. */
internal fun SegmentEditorController.prepareVoice(
    draft: VoiceDraft, words: String, useCursor: Boolean,
): VoiceInsertion? {
    val original = flushHtmlNow()
    val anchor = if (useCursor) {
        val current = voiceAnchor(draft.noteId) ?: return null
        // Retargeting must never replace a selection made after recording began.
        current.copy(start = current.end)
    } else draft
    if (original.fingerprint() != anchor.fingerprint) return null
    val editor = voiceEditor(anchor.segment) ?: return null
    val doc = NoteDocument.fromHtml(original)
    val block = doc.segments.filterIsInstance<TextBlockSegment>().singleOrNull { it.id == anchor.segment } ?: return null
    val staged = NotesEditText(editor.context)
    staged.loadLines(block.lines)
    if (staged.text.toString() != editor.text.toString()) return null
    staged.insertDictation(anchor.start, anchor.end, words)
    val replacement = block.copy(lines = SpannableHtmlBridge.toDocLines(staged.editableText))
    val next = NoteDocument(doc.segments.map { if (it === block) replacement else it })
    val segmentHtml = staged.flushHtmlNow()
    val cursor = staged.selectionEnd
    return VoiceInsertion(next.toHtml()) {
        editor.setSelection(anchor.start, anchor.end)
        editor.replaceDocumentHtml(segmentHtml)
        editor.setSelection(cursor.coerceIn(0, editor.length()))
        editor.post {
            if (editor.isAttachedToWindow && editor.selectionEnd == cursor) {
                editor.scrollToFindMatch(FindMatch(cursor, cursor), onlyIfHidden = true)
            }
        }
    }
}
