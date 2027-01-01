package com.adawoodjee.notes.poc.editor

import android.text.SpanWatcher
import android.util.Log
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.data.sync.StressDocument
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.system.measureNanoTime

/** Run against both revisions with identical generated content and device settings. */
class TypingLatencyTest {
    @Test fun individualKeys() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val paced = InstrumentationRegistry.getArguments().getString("pace") == "frame"
        val original = StressDocument.html(5000)
        val lines = checkNotNull(HtmlCodec.readLines(original))
        val modes = listOf("direct", "commit", "compose")
        val targets = listOf(19, 2499, 4999)
        val word = "FastTypingTest"
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            lateinit var editor: NotesEditText
            scenario.onActivity { host ->
                editor = NotesEditText(host)
                val scroll = NotesScrollContainer(host)
                scroll.attachEditor(editor)
                host.setContentView(scroll, ViewGroup.LayoutParams(-1, -1))
                editor.loadLines(lines)
                editor.requestFocus()
            }
            instrumentation.waitForIdleSync()
            scenario.onActivity {
                val text = editor.editableText
                Log.i("Typing17", "watchers=" + text.getSpans(0, text.length, SpanWatcher::class.java)
                    .joinToString { "${it.javaClass.simpleName}:${text.getSpanStart(it)}..${text.getSpanEnd(it)}" })
            }
            var expected = original
            repeat(7) { pass ->
                for (index in modes.indices) {
                    val mode = modes[(pass + index) % modes.size]
                    val line = targets[(pass + 2 * index) % targets.size]
                    val needle = "Standard prose line $line "
                    scenario.onActivity {
                        val start = editor.text.toString().indexOf(needle)
                        check(start >= 0)
                        editor.setSelection(start)
                    }
                    instrumentation.waitForIdleSync()
                    val times = LongArray(word.length)
                    lateinit var input: InputConnection
                    fun keyAt(i: Int) {
                        val key = word[i].toString()
                        val composition = word.substring(0, i + 1)
                        times[i] = measureNanoTime {
                            when (mode) {
                                "direct" -> editor.editableText.insert(editor.selectionStart, key)
                                "commit" -> check(input.commitText(key, 1))
                                else -> check(input.setComposingText(composition, 1))
                            }
                        } / 1000
                    }
                    scenario.onActivity {
                        check(editor.hasFocus())
                        input = checkNotNull(editor.onCreateInputConnection(EditorInfo()))
                        if (!paced) word.indices.forEach(::keyAt)
                    }
                    if (paced) {
                        // Yield to Android between keys. Only the input call is timed.
                        for (i in word.indices) {
                            val frame = CountDownLatch(1)
                            scenario.onActivity { editor.postOnAnimation { frame.countDown() } }
                            check(frame.await(5, TimeUnit.SECONDS)) { "Frame timed out" }
                            scenario.onActivity { keyAt(i) }
                        }
                    }
                    scenario.onActivity {
                        if (mode == "compose") check(input.finishComposingText())
                        input.closeConnection()
                        expected = expected.replace(needle, word + needle)
                        check(editor.flushHtmlNow() == expected) { "Saved text mismatch at $pass $mode" }
                        check(SpannableHtmlBridge.toHtml(editor.editableText) == expected)
                    }
                    Log.i("Latency17", "$pass $mode $line " + times.joinToString(" "))
                }
            }
        }
    }
}
