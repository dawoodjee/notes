package com.adawoodjee.notes.poc.editor

import android.util.Log
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.TextRange
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.adawoodjee.notes.core.document.DocLine
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.data.sync.StressDocument
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.ui.BasicRichTextEditor
import org.junit.Test
import kotlin.system.measureNanoTime

/** In-memory only. No note repository, network, or production activity. */
class EditorComparisonTest {
    private val args = InstrumentationRegistry.getArguments()
    private val count = args.getString("lines")?.toInt() ?: 5000
    private val burst = "FastTypingTest"
    private val lines by lazy { checkNotNull(HtmlCodec.readLines(StressDocument.html(count))) }
    private val original by lazy { HtmlCodec.writeLines(lines) }

    private class Holder(val editor: NotesEditText) : RecyclerView.ViewHolder(editor) {
        var index = -1
        var dirty = false
    }

    private class Blocks(
        lines: List<DocLine>,
        val size: Int,
        private val platformEmoji: Boolean,
    ) : RecyclerView.Adapter<Holder>() {
        val rows = lines.chunked(size).toMutableList()
        init { setHasStableIds(true) }
        override fun getItemId(position: Int) = position.toLong()
        override fun getItemCount() = rows.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(NotesEditText(parent.context).apply {
                if (platformEmoji) {
                    // Match the native long-note path's platform emoji rendering.
                    isEmojiCompatEnabled = false
                    setEditableFactory(android.text.Editable.Factory.getInstance())
                }
                layoutParams = RecyclerView.LayoutParams(-1, -2)
            })
        override fun onBindViewHolder(holder: Holder, position: Int) {
            save(holder)
            holder.index = position
            holder.editor.loadLines(rows[position])
        }
        override fun onViewRecycled(holder: Holder) = save(holder)
        fun save(holder: Holder) {
            if (holder.dirty) {
                rows[holder.index] = SpannableHtmlBridge.toDocLines(holder.editor.editableText)
                holder.dirty = false
            }
        }
    }

    private fun measure(label: String, action: () -> Unit) {
        val us = measureNanoTime(action) / 1000
        Log.i("Compare15", "$label us=$us")
    }

    @Test fun compare() {
        val names = args.getString("editors", "single,blocks,small,rich").split(',')
        val repeats = args.getString("runs")?.toInt() ?: 7
        val targets = listOf(19, count / 2 - 1, count - 1)
        val early = args.getString("position") == "early"
        require(count >= 100 && count % 100 == 0)
        check(original.isNotEmpty())
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            repeat(repeats) { run ->
                for (i in names.indices) {
                    val name = names[(i + run) % names.size]
                    val tag = "$count $run $name"
                    var single: NotesEditText? = null
                    var blocks: Blocks? = null
                    var list: RecyclerView? = null
                    var rich: RichTextState? = null
                    var expected = original
                    var output = ""
                    measure("$tag open") {
                        scenario.onActivity { host ->
                            val view = when (name) {
                                "single" -> NotesEditText(host).also { single = it; it.loadLines(lines) }
                                "blocks", "small", "smallCompat", "blocksPlatform" -> RecyclerView(host).apply {
                                    list = this
                                    layoutManager = LinearLayoutManager(host)
                                    setItemViewCacheSize(0)
                                    adapter = Blocks(
                                        lines,
                                        size = if (name.startsWith("small")) 10 else 50,
                                        platformEmoji = name == "small" || name == "blocksPlatform",
                                    ).also { blocks = it }
                                }
                                "rich" -> {
                                    val state = RichTextState().setHtml(original)
                                    rich = state
                                    ComposeView(host).apply { setContent { BasicRichTextEditor(state) } }
                                }
                                else -> error(name)
                            }
                            host.setContentView(view, FrameLayout.LayoutParams(-1, -1))
                        }
                        instrumentation.waitForIdleSync()
                    }
                    fun verify(stage: String) {
                        val reopened = HtmlCodec.readLines(output)
                        val canonical = reopened?.let { HtmlCodec.writeLines(it) }
                        if (stage == "import") {
                            if (reopened == null && run == 0) {
                                // Only the generated fixture is ever passed to this test.
                                Log.i("Compare15", "$tag unsupported HTML prefix=${output.take(450).replace('\n', ' ')}")
                            }
                            val checks = reopened.orEmpty().filter { it.kind == "checkbox" }
                            Log.i("Compare15", "$tag lines=${reopened?.size} checkboxes=${checks.size} checked=${checks.count { it.checked }}")
                        }
                        val match = canonical == expected
                        check(output.split(burst).size == expected.split(burst).size) { "$tag $stage dropped text" }
                        Log.i("Compare15", "$tag $stage exact=$match size=${output.length} edits=${output.split(burst).size - 1}")
                        check(match || name == "rich") { "$tag $stage format loss" }
                    }
                    if (rich != null) {
                        scenario.onActivity { output = rich!!.toHtml() }
                        verify("import")
                    }
                    for (j in targets.indices) {
                        val line = targets[(j + run) % targets.size] - if (early) 8 else 0
                        val needle = if (early) "Paragraph $line mixes " else "Standard prose line $line "
                        scenario.onActivity {
                            (list?.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(line / blocks!!.size, 0)
                        }
                        instrumentation.waitForIdleSync()
                        scenario.onActivity {
                            val holder = list?.let { it.findViewHolderForAdapterPosition(line / blocks!!.size) as Holder }
                            val editor = single ?: holder?.editor
                            val state = rich
                            val offset = (editor?.text?.toString() ?: state!!.annotatedString.text).indexOf(needle)
                            check(offset >= 0) { "Missing $needle in $tag" }
                            if (editor != null) editor.setSelection(offset) else state!!.selection = TextRange(offset)
                            measure("$tag type$line") {
                                if (editor != null) {
                                    for (ch in burst) editor.editableText.insert(editor.selectionStart, ch.toString())
                                    holder?.dirty = true
                                } else {
                                    for (ch in burst) state!!.addTextAtIndex(state.selection.start, ch.toString())
                                }
                            }
                            measure("$tag export$line") {
                                output = when {
                                    holder != null -> {
                                        blocks!!.save(holder)
                                        HtmlCodec.writeLines(blocks!!.rows.flatten())
                                    }
                                    editor != null -> editor.flushHtmlNow()
                                    else -> state!!.toHtml()
                                }
                            }
                        }
                        expected = expected.replace(needle, burst + needle)
                        verify("after$line")
                    }
                    scenario.onActivity { it.setContentView(FrameLayout(it)) }
                    instrumentation.waitForIdleSync()
                }
            }
        }
    }
}
