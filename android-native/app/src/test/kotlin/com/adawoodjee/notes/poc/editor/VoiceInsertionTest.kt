package com.adawoodjee.notes.poc.editor

import android.app.Application
import com.adawoodjee.notes.core.document.NoteDocument
import com.adawoodjee.notes.core.document.TextBlockSegment
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class VoiceInsertionTest {
    private val controller = SegmentEditorController()

    private fun editor(body: String): NotesEditText {
        val doc = NoteDocument.fromHtml("<html>\n$body\n</html>")
        controller.bindDocument(doc)
        return doc.segments.filterIsInstance<TextBlockSegment>().map { block ->
            NotesEditText(RuntimeEnvironment.getApplication()).apply {
                loadLines(block.lines)
                controller.attachSegmentEditor(block.id, this, true)
            }
        }.last()
    }

    @Test fun stageAndUndo() {
        val view = editor("<h1>Heading</h1>\n<ul><li>First</li><li>Second</li></ul>\n<p><strong>End</strong></p>")
        val before = controller.flushHtmlNow()
        val index = view.text.toString().indexOf("First")
        view.setSelection(index, index + 5)
        val edit = checkNotNull(controller.prepareVoice(checkNotNull(controller.voiceAnchor("id")), "One", false))
        assertEquals(before, controller.flushHtmlNow())
        assertEquals(before.replace("First", "One"), edit.html)
        edit.display()
        assertEquals(edit.html, controller.flushHtmlNow())
        view.undo()
        assertEquals(before, controller.flushHtmlNow())
    }

    @Test fun doNotOverwriteMovedTarget() {
        val view = editor("<h1>Title</h1>\n<p><img src=\"photo\" alt=\"Pic\"></p>\n<p>Second</p>")
        view.setSelection(0)
        val anchor = checkNotNull(controller.voiceAnchor("id"))
        view.editableText.append(" edited")
        view.setSelection(view.length())
        assertNull(controller.prepareVoice(anchor, "words", false))
        val edit = checkNotNull(controller.prepareVoice(anchor, "words", true))
        assertTrue("photo" in edit.html && "Second edited words" in edit.html)
        edit.display()
        assertEquals(edit.html, controller.flushHtmlNow())
    }
}
