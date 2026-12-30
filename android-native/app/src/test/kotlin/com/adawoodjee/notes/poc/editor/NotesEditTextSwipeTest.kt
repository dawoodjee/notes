package com.adawoodjee.notes.poc.editor

import android.app.Application
import android.content.Context
import com.adawoodjee.notes.core.document.NoteDocument
import com.adawoodjee.notes.core.document.TextBlockSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class NotesEditTextSwipeTest {

    private fun createEditor(html: String): NotesEditText {
        val ctx: Context = RuntimeEnvironment.getApplication()
        val editor = NotesEditText(ctx)
        val doc = NoteDocument.fromHtml(html)
        val lines = (doc.segments.first() as TextBlockSegment).lines
        editor.loadLines(lines)
        return editor
    }

    @Test
    fun swipeListItemIndentsOutdentsAndSupportsUndo() {
        val editor = createEditor("<h1>Title</h1><ul><li>First</li><li>Second</li></ul>")
        val ed = editor.editableText!!
        val secondOffset = ed.toString().indexOf("Second")

        // Outdent at level 0 is a no-op
        assertFalse(editor.swipeLineAt(secondOffset, -1))

        // Swipe right indents Second to level 1
        assertTrue(editor.swipeLineAt(secondOffset, 1))
        val indentedLines = SpannableHtmlBridge.toDocLines(editor.editableText!!)
        assertEquals("ul", indentedLines[2].kind)
        assertEquals(1, indentedLines[2].level)
        assertEquals(0, indentedLines[1].level)

        // Swipe left outdents Second back to level 0
        assertTrue(editor.swipeLineAt(secondOffset, -1))
        val outdentedLines = SpannableHtmlBridge.toDocLines(editor.editableText!!)
        assertEquals(0, outdentedLines[2].level)

        // Undo restores level 1
        assertTrue(editor.canUndo)
        editor.undo()
        assertEquals(1, SpannableHtmlBridge.toDocLines(editor.editableText!!)[2].level)
    }

    @Test
    fun swipeNonBulletCyclesBlockLayoutAndClampsAtEnds() {
        val editor = createEditor("<h1>Title</h1><p>Body line</p><codeblock><p>val x = 1</p></codeblock>")
        val ed = editor.editableText!!
        val bodyOffset = ed.toString().indexOf("Body line")
        val codeOffset = ed.toString().indexOf("val x = 1")

        // p -> blockquote on swipe right; clamped at blockquote
        assertTrue(editor.swipeLineAt(bodyOffset, 1))
        assertEquals("blockquote", SpannableHtmlBridge.toDocLines(editor.editableText!!)[1].box)
        assertFalse(editor.swipeLineAt(bodyOffset, 1))

        // blockquote -> p -> h3 -> h2 -> h1 on swipe left; clamped at h1
        assertTrue(editor.swipeLineAt(bodyOffset, -1))
        val backToBody = SpannableHtmlBridge.toDocLines(editor.editableText!!)[1]
        assertEquals("p", backToBody.kind)
        assertEquals("", backToBody.box)

        assertTrue(editor.swipeLineAt(bodyOffset, -1))
        assertEquals("h3", SpannableHtmlBridge.toDocLines(editor.editableText!!)[1].kind)

        assertTrue(editor.swipeLineAt(bodyOffset, -1))
        assertEquals("h2", SpannableHtmlBridge.toDocLines(editor.editableText!!)[1].kind)

        assertTrue(editor.swipeLineAt(bodyOffset, -1))
        assertEquals("h1", SpannableHtmlBridge.toDocLines(editor.editableText!!)[1].kind)

        assertFalse(editor.swipeLineAt(bodyOffset, -1))

        // Undo steps back to h2
        editor.undo()
        assertEquals("h2", SpannableHtmlBridge.toDocLines(editor.editableText!!)[1].kind)

        // Code block stays untouched on swipe in either direction
        assertFalse(editor.swipeLineAt(codeOffset, 1))
        assertFalse(editor.swipeLineAt(codeOffset, -1))
        assertEquals("codeblock", SpannableHtmlBridge.toDocLines(editor.editableText!!)[2].box)
    }
}
