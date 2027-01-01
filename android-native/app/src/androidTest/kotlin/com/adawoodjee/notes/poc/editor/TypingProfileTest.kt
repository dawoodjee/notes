package com.adawoodjee.notes.poc.editor

import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.data.sync.StressDocument
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** Diagnostic only. Stack sampling perturbs timing, so run separately from benchmarks. */
class TypingProfileTest {
    @Test fun sampleTyping() {
        val lines = checkNotNull(HtmlCodec.readLines(StressDocument.html(5000)))
        val main = Looper.getMainLooper().thread
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            lateinit var editor: NotesEditText
            scenario.onActivity { host ->
                editor = NotesEditText(host)
                host.setContentView(editor, ViewGroup.LayoutParams(-1, -1))
                editor.loadLines(lines)
                editor.requestFocus()
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            for (ime in listOf(false, true)) {
                val active = AtomicBoolean(true)
                val counts = mutableMapOf<String, Int>()
                var samples = 0
                val sampler = thread {
                    while (active.get()) {
                        val frames = main.stackTrace
                        if (frames.any { it.className == "android.text.SpannableStringBuilder" && it.methodName == "replace" } ||
                            frames.any { it.className.endsWith("InputConnectionWrapper") }) {
                            samples++
                            frames.map { it.className.substringAfterLast('.') + "." + it.methodName }
                                .distinct().forEach { counts[it] = (counts[it] ?: 0) + 1 }
                        }
                        Thread.sleep(2)
                    }
                }
                try {
                    for (line in listOf(19, 2499, 4999)) {
                        scenario.onActivity {
                            editor.setSelection(editor.text.toString().indexOf("Standard prose line $line "))
                            val connection = if (ime) checkNotNull(editor.onCreateInputConnection(EditorInfo())) else null
                            for (ch in "FastTypingTest") {
                                if (connection == null) editor.editableText.insert(editor.selectionStart, ch.toString())
                                else connection.commitText(ch.toString(), 1)
                            }
                            connection?.closeConnection()
                        }
                    }
                } finally {
                    active.set(false)
                    sampler.join()
                }
                Log.i("Typing17", "ime=$ime samples=$samples " +
                    counts.entries.sortedByDescending { it.value }.take(45).joinToString(" "))
            }
        }
    }
}
