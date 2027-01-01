package com.adawoodjee.notes.poc.editor

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The sample notes every editor must keep: tests/fixtures/editorNotes.json. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SharedNotesTest {
    @Test
    fun aTypedLetterChangesNothingElse() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "tests/fixtures/editorNotes.json").exists() }
        val notes = JSONArray(File(root, "tests/fixtures/editorNotes.json").readText())
        for (i in 0 until notes.length()) {
            val note = notes.getJSONObject(i)
            val html = note.getString("html")
            val editor = NotesEditText(context)
            var writes = 0
            editor.onContentDirty = { writes++ }
            editor.loadHtml(html)
            assertEquals(note.getString("name"), html, editor.flushHtmlNow())
            assertEquals("opening must not write", 0, writes)
            val at = editor.text.toString().indexOf("Type here") + "Type here".length
            editor.setSelection(at)
            editor.editableText.insert(at, "x")
            assertEquals(html.replace("Type here", "Type herex"), editor.flushHtmlNow())
        }
    }
}
