package com.adawoodjee.notes.poc.editor

import android.util.Log
import android.view.View.MeasureSpec
import androidx.test.platform.app.InstrumentationRegistry
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.document.NoteDocument
import com.adawoodjee.notes.core.document.TextBlockSegment
import com.adawoodjee.notes.data.sync.StressDocument
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.system.measureTimeMillis

class LongNoteDeviceTest {
    @Test
    fun openAndEditMixedDocument() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val html = StressDocument.html(5000)
        lateinit var editor: NotesEditText
        instrumentation.runOnMainSync {
            editor = NotesEditText(instrumentation.targetContext).apply {
                layoutParams = android.view.ViewGroup.LayoutParams(1080, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
            }
        }
        val colors = editor.styleColors
        val lines = timed("parse") { (NoteDocument.fromHtml(html).segments.single() as TextBlockSegment).lines }
        assertEquals(5000, lines.size)
        val canonical = timed("encode") { HtmlCodec.writeLines(lines) }
        val styled = timed("spans") { SpannableHtmlBridge.buildSpannable(lines, colors) }
        val results = mutableListOf<String>()
        instrumentation.runOnMainSync {
            timed("mount") { editor.loadLines(lines, canonical, styled) }
            timed("layout") {
                editor.measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
                editor.layout(0, 0, 1080, editor.measuredHeight)
            }
            for (line in listOf(19, 2499, 4999)) {
                val offset = editor.text.toString().indexOf("Standard prose line $line ")
                check(offset >= 0)
                editor.setSelection(offset)
                timed("type14-line$line") {
                    for (ch in "FastTypingTest") editor.editableText.insert(editor.selectionStart, ch.toString())
                }
                results += timed("flush-line$line") { editor.flushHtmlNow() }
            }
        }
        var expected = canonical
        for ((i, line) in listOf(19, 2499, 4999).withIndex()) {
            expected = expected.replace("Standard prose line $line ", "FastTypingTestStandard prose line $line ")
            assertEquals(expected, results[i])
        }
    }

    private inline fun <T> timed(label: String, block: () -> T): T {
        val value: T
        val ms = measureTimeMillis { value = block() }
        Log.i("LongNoteTest", "$label ${ms}ms")
        return value
    }
}
