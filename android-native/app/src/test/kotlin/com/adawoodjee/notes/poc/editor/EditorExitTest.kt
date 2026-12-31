package com.adawoodjee.notes.poc.editor

import android.app.Application
import android.view.View
import android.view.ViewGroup
import com.adawoodjee.notes.core.document.NoteDocument
import com.adawoodjee.notes.core.document.TextBlockSegment
import org.robolectric.RuntimeEnvironment
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.adawoodjee.notes.data.db.NoteEntity
import com.adawoodjee.notes.poc.ui.editor.NoteEditorScreen
import com.adawoodjee.notes.poc.ui.theme.NotesTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp")
class EditorExitTest {
    @get:Rule val compose = createComposeRule()
    private val events = CopyOnWriteArrayList<String>()
    @Volatile private var failSave = true
    private var failTrash = false

    private fun findEditor(view: View): NotesEditText? {
        if (view is NotesEditText) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) {
            findEditor(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    private fun mountDraft() {
        val note = NoteEntity("test", null, "", "", "<html>\n<h1></h1>\n</html>",
            "", null, false, false, null, false, "", "", null, "", "clean", false)
        lateinit var root: View
        compose.setContent {
            root = LocalView.current
            NotesTheme {
                NoteEditorScreen(note, emptyList(), null, "ul", HighlightHue.PURPLE,
                    onRememberListKind = {}, onSelectHue = {},
                    onSaveBody = { _, body ->
                        check("Draft" in body)
                        if (failSave) throw IOException("storage full")
                        events.add("saved")
                    },
                    onSaveUndoHistory = { _, _ -> throw IOException("no history space") },
                    onDeleteIfBlank = { events.add("blank") }, onMoveNote = { _, _ -> },
                    onCreateFolder = { _, _ -> }, onTogglePin = {},
                    onTrash = {
                        if (failTrash) throw IOException("trash failed")
                        events.add("trash")
                    },
                    onNavigateBack = { events.add("back") })
            }
        }
        compose.runOnIdle { checkNotNull(findEditor(root.rootView)).editableText.insert(0, "Draft") }
    }

    @Test fun failedBackKeepsDraftUntilRetry() {
        mountDraft()
        compose.onNodeWithContentDescription("Back to notes").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("Retry").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(events.isEmpty())
        failSave = false
        compose.onNodeWithText("Retry").performClick()
        compose.waitUntil(5000) { "saved" in events }
        compose.onNodeWithContentDescription("Back to notes").performClick()
        compose.waitUntil(5000) { "back" in events }
        assertEquals(listOf("saved", "back"), events.toList())
    }

    @Test fun trashWaitsForSaveAndDoesNotLeaveOnFailure() {
        mountDraft()
        failSave = false
        failTrash = true
        compose.onNodeWithContentDescription("Note options").performClick()
        compose.onNodeWithText("Delete").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("Retry").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf("saved"), events.toList())
        failTrash = false
        compose.onNodeWithText("Retry").performClick()
        compose.waitUntil(5000) { "back" in events }
        assertEquals(listOf("saved", "trash", "back"), events.toList())
    }

    @Test fun historyIsIsolatedAcrossImagesAndRejectedForChangedText() {
        val doc = NoteDocument.fromHtml("<html>\n<h1>First</h1>\n<p><img src=\"photo\" alt=\"Pic\"></p>\n<p>Second</p>\n</html>")
        val controller = SegmentEditorController()
        controller.bindDocument(doc)
        val blocks = doc.segments.filterIsInstance<TextBlockSegment>()
        assertEquals(2, blocks.size)
        val editors = blocks.mapIndexed { index, block ->
            NotesEditText(RuntimeEnvironment.getApplication()).apply {
                loadLines(block.lines)
                controller.attachSegmentEditor(block.id, this, index == 0)
                editableText.append(" changed")
            }
        }
        val saved = controller.flushHtmlNow()
        assertTrue(saved.contains("photo"))
        val history = checkNotNull(controller.captureUndoHistory()).encode()
        val updated = NoteDocument.fromHtml(saved).segments.filterIsInstance<TextBlockSegment>()
        for ((index, block) in updated.withIndex()) {
            val editor = NotesEditText(RuntimeEnvironment.getApplication())
            editor.loadLines(block.lines)
            editor.restoreUndoHistoryJson(checkNotNull(segmentHistory(history, block)))
            editor.undo()
            assertEquals(if (index == 0) "First" else "Second", editor.text.toString())
            assertNull(segmentHistory(history, blocks[index]))
            assertTrue(editors[index].text.toString().endsWith(" changed"))
        }
    }
}
