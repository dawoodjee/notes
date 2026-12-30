package com.adawoodjee.notes.poc.editor

import android.text.Editable
import android.text.SpanWatcher
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.UpdateLayout
import java.util.IdentityHashMap

/**
 * Android already shifts the layout's line offsets on a text edit. Reporting
 * each unchanged style further down the document as a separate layout change
 * additionally measures every styled paragraph twice per keystroke.
 */
internal class DocumentEditable(source: CharSequence) : SpannableStringBuilder(source) {
    private var shifting: Shift? = null

    private class Shift(val after: Int, val delta: Int) {
        val watchers = IdentityHashMap<SpanWatcher, SpanWatcher>()
    }

    override fun replace(start: Int, end: Int, text: CharSequence, from: Int, to: Int): SpannableStringBuilder {
        val previous = shifting
        val delta = (to - from) - (end - start)
        // Exclude the entire edited paragraph. Nested edits, such as smart
        // return, get their own window and restore the outer one on return.
        shifting = if (delta == 0 || length < LARGE_DOCUMENT) null else {
            val boundary = SpannableHtmlBridge.findParagraphEnd(this, end)
            Shift(boundary + minOf(0, delta), delta)
        }
        return try {
            super.replace(start, end, text, from, to)
        } finally {
            shifting = previous
        }
    }

    override fun <T : Any?> getSpans(start: Int, end: Int, type: Class<T>?): Array<T> {
        val spans = super.getSpans(start, end, type)
        val shift = shifting ?: return spans
        if (type != SpanWatcher::class.java || start <= shift.after) return spans
        for (i in spans.indices) {
            val listener = spans[i] as SpanWatcher
            @Suppress("UNCHECKED_CAST")
            spans[i] = shift.watchers.getOrPut(listener) {
                object : SpanWatcher by listener {
                    override fun onSpanChanged(
                        buffer: Spannable, what: Any, oldStart: Int, oldEnd: Int, newStart: Int, newEnd: Int,
                    ) {
                        if (what is UpdateLayout &&
                            (what is HeadingSpan || what is InlineMarkSpan || what is CodeBlockMonoSpan) &&
                            newStart - oldStart == shift.delta && newEnd - oldEnd == shift.delta
                        ) return
                        listener.onSpanChanged(buffer, what, oldStart, oldEnd, newStart, newEnd)
                    }
                }
            } as T
        }
        return spans
    }

    companion object {
        const val LARGE_DOCUMENT = 32_768
        val factory = object : Editable.Factory() {
            override fun newEditable(source: CharSequence): Editable = DocumentEditable(source)
        }
    }
}
