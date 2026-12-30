package com.adawoodjee.notes.poc.editor

import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.data.sync.StressDocument
import org.junit.Assert.assertEquals
import org.junit.Test

class ParagraphDeviceTest {
    @Test fun mountedSelectionCompositionListAndHistory() {
        val original = StressDocument.html(5000)
        val lines = checkNotNull(HtmlCodec.readLines(original))
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            lateinit var editor: NotesEditText
            scenario.onActivity { host ->
                editor = NotesEditText(host)
                host.setContentView(editor, ViewGroup.LayoutParams(-1, -1))
                editor.loadLines(lines)
                editor.requestFocus()
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity {
                fun checkExport(): String {
                    val html = editor.flushHtmlNow()
                    check(SpannableHtmlBridge.toHtml(editor.editableText) == html) { "Uncached HTML differs" }
                    return html
                }
                val first = editor.text.toString().indexOf("Standard prose line 9 ")
                val last = editor.text.toString().indexOf("Standard prose line 49 ") + 2
                check(first > 0 && last > first)
                editor.setSelection(last, first)
                val before = editor.selectionStart to editor.selectionEnd
                assertEquals(setOf(first, last), setOf(before.first, before.second))
                editor.editableText.replace(first, last, "left\nright")
                val replacement = checkExport()
                editor.undo()
                check(original == checkExport())
                assertEquals(before, editor.selectionStart to editor.selectionEnd)
                editor.redo()
                check(replacement == checkExport())
                editor.setSelection(first)
                val connection = checkNotNull(editor.onCreateInputConnection(EditorInfo()))
                connection.setComposingText("ca", 1)
                connection.commitText("café 🙂 ", 1)
                check(checkExport().contains("café 🙂 left"))
                val item = editor.text.toString().indexOf("Verify 60fps scroll and caret latency on line 52")
                check(item >= 0)
                val end = editor.text.toString().indexOf('\n', item)
                editor.setSelection(end)
                connection.commitText("!", 1)
                connection.commitText("\n", 1)
                val continued = checkExport()
                check(continued.contains("52!</li>\n<li>"))
                connection.commitText("\n", 1)
                val exited = checkExport()
                check(exited != continued)
                val history = editor.exportUndoHistoryJson()
                editor.loadHtml(exited)
                editor.restoreUndoHistoryJson(history)
                editor.undo()
                check(continued == checkExport())
                editor.redo()
                check(exited == checkExport())
                connection.closeConnection()
            }
        }
    }
}
