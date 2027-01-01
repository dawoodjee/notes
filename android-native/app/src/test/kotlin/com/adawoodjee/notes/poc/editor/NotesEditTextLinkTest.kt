package com.adawoodjee.notes.poc.editor

import android.app.Application
import android.content.Context
import com.adawoodjee.notes.core.document.NoteDocument
import com.adawoodjee.notes.core.document.TextBlockSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class NotesEditTextLinkTest {

    private fun createEditor(html: String): NotesEditText {
        val ctx: Context = RuntimeEnvironment.getApplication()
        val editor = NotesEditText(ctx)
        editor.editorSegmentId = "seg-0"
        val doc = NoteDocument.fromHtml(html)
        val lines = (doc.segments.first() as TextBlockSegment).lines
        editor.loadLines(lines)
        return editor
    }

    @Test
    fun detectEditRemoveAndUndoExplicitLink() {
        val initialHtml = "<h1>Title</h1><p>Check <a href=\"https://example.com\">Example</a> today</p>"
        val editor = createEditor(initialHtml)
        val ed = editor.editableText!!

        val linkOffset = ed.toString().indexOf("Example") + 2
        val hit = editor.findLinkAtOffset(ed, linkOffset)
        assertNotNull(hit)
        assertTrue(hit!!.isExplicitSpan)
        assertEquals("Example", hit.text)
        assertEquals("https://example.com", hit.url)

        // Plain word outside link should not hit
        assertNull(editor.findLinkAtOffset(ed, ed.toString().indexOf("today")))

        // Edit link text & URL
        assertTrue(editor.updateLink(hit.start, hit.end, "Docs", "https://docs.example.com"))
        val editedHtml = SpannableHtmlBridge.toHtml(editor.editableText!!)
        assertTrue(editedHtml.contains("<a href=\"https://docs.example.com\">Docs</a>"))

        // Undo restores original link
        assertTrue(editor.canUndo)
        editor.undo()
        val undoneHtml = SpannableHtmlBridge.toHtml(editor.editableText!!)
        assertTrue(undoneHtml.contains("<a href=\"https://example.com\">Example</a>"))

        // Remove link keeps label text and drops <a>
        val afterUndoHit = editor.findLinkAtOffset(editor.editableText!!, editor.editableText!!.toString().indexOf("Example"))!!
        assertTrue(editor.removeLink(afterUndoHit.start, afterUndoHit.end))
        val removedHtml = SpannableHtmlBridge.toHtml(editor.editableText!!)
        assertFalse(removedHtml.contains("<a "))
        assertTrue(removedHtml.contains("Check Example today"))

        // Undo restores removed link
        assertTrue(editor.canUndo)
        editor.undo()
        assertTrue(SpannableHtmlBridge.toHtml(editor.editableText!!).contains("<a href=\"https://example.com\">Example</a>"))
    }

    @Test
    fun detectAndPromotePlainUrl() {
        val editor = createEditor("<h1>Title</h1><p>Go to https://example.org/test. Thanks</p>")
        val ed = editor.editableText!!
        val hit = editor.findLinkAtOffset(ed, ed.toString().indexOf("example.org"))
        assertNotNull(hit)
        assertFalse(hit!!.isExplicitSpan)
        assertEquals("https://example.org/test", hit.url)

        assertTrue(editor.updateLink(hit.start, hit.end, "Example Org", "https://example.org/test"))
        assertTrue(SpannableHtmlBridge.toHtml(editor.editableText!!).contains("<a href=\"https://example.org/test\">Example Org</a>"))
    }

    @Test fun previewOnlyJoinsAnExplicitEdit() {
        val url = "https://alps.test"
        LinkPreviews.seed(url, LinkPreview("A & B", null, imageUrl = "$url/photo"))
        try {
            val editor = createEditor("""<p><a href="$url" data-notes-extra="old">Peak</a></p>""")
            fun html() = SpannableHtmlBridge.toHtml(editor.editableText!!)
            assertFalse(html().contains("data-notes-title"))
            editor.cycleLink(editor.findLinkAtOffset(editor.editableText!!, 1)!!, 1)
            assertTrue(html(), html().contains("A &amp; B"))
            assertTrue(html().contains("$url/photo"))
            assertTrue(html().contains("data-notes-extra"))
            editor.undo()
            assertFalse(html().contains("data-notes-title"))
            editor.redo()
            assertTrue(html().contains("data-notes-title"))
            editor.updateLink(0, 4, "Hill", "https://other.test")
            assertFalse(html().contains("data-notes-title"))
            assertFalse(html().contains("data-notes-image"))
            assertTrue(html().contains("data-notes-extra"))
        } finally {
            LinkPreviews.evict(url)
        }
    }
}
