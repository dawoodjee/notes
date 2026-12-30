package com.adawoodjee.notes.poc.editor

import android.text.Editable
import android.text.SpanWatcher
import android.text.Spannable
import android.text.SpannableStringBuilder

/**
 * Android already shifts the layout's line offsets on a text edit. Reporting
 * each unchanged style further down the document as a separate layout change
 * additionally measures every styled paragraph twice per keystroke.
 */
internal class DocumentEditable(source: CharSequence) : SpannableStringBuilder(source) {
    // Nullable during the SpannableStringBuilder constructor's virtual calls.
    internal var snapshot: ParagraphSnapshot? = null

    fun snapshotHtml(): String {
        val cache = snapshot ?: ParagraphSnapshot().also { snapshot = it }
        return cache.html(this)
    }

    fun spanChanged(span: Any) {
        val cache = snapshot ?: return
        if (span !is DocumentStyle) return
        val start = getSpanStart(span)
        if (start >= 0) cache.changed(start, getSpanEnd(span), length)
    }

    override fun clearSpans() {
        snapshot = null
        super.clearSpans()
    }

    private var shifting: Shift? = null

    private class Shift(val after: Int, val delta: Int) {
        var globalListeners: Array<SpanWatcher>? = null
        var dispatcher: SpanWatcher? = null
        var checkedListeners = false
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

    fun textChanged(start: Int, count: Int) {
        snapshot?.changed(start, start + count, length)
    }

    override fun setSpan(what: Any, start: Int, end: Int, flags: Int) {
        if (what is SpanWatcher) shifting?.checkedListeners = false
        spanChanged(what)
        super.setSpan(what, start, end, flags)
        spanChanged(what)
    }

    override fun removeSpan(what: Any) {
        if (what is SpanWatcher) shifting?.checkedListeners = false
        spanChanged(what)
        super.removeSpan(what)
    }

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any?> getSpans(start: Int, end: Int, type: Class<T>?): Array<T> {
        val shift = shifting
        if (shift == null || type != SpanWatcher::class.java || start <= shift.after) {
            return super.getSpans(start, end, type)
        }
        // Android queries the same watchers for every shifted span. Cache only
        // for this replace and only when all watchers cover the entire buffer.
        if (!shift.checkedListeners) {
            val all = super.getSpans(0, length, SpanWatcher::class.java)
            shift.globalListeners = if (all.all { getSpanStart(it) == 0 && getSpanEnd(it) == length }) {
                dispatchers(all, shift.delta)
            } else null
            shift.dispatcher = shift.globalListeners?.firstOrNull()
            shift.checkedListeners = true
        }
        val global = shift.globalListeners
        if (global != null) {
            // Framework dispatch only reads this array. Reuse it within this
            // replacement, but recover if a nested caller modified its slot.
            val expected = shift.dispatcher
            if (expected != null && global[0] !== expected) {
                shift.globalListeners = arrayOf(expected)
                return shift.globalListeners as Array<T>
            }
            return global as Array<T>
        }
        return dispatchers(super.getSpans(start, end, SpanWatcher::class.java), shift.delta) as Array<T>
    }

    // Android sends each downstream span to every listener. Classify the
    // movement once per span. Preserve the platform's order for real changes.
    private fun dispatchers(listeners: Array<SpanWatcher>, delta: Int): Array<SpanWatcher> =
        if (listeners.isEmpty()) listeners else arrayOf(ShiftDispatcher(listeners, delta))

    private class ShiftDispatcher(
        private val listeners: Array<SpanWatcher>,
        private val delta: Int,
    ) : SpanWatcher {
        override fun onSpanAdded(text: Spannable, what: Any, start: Int, end: Int) {
            for (listener in listeners) listener.onSpanAdded(text, what, start, end)
        }

        override fun onSpanRemoved(text: Spannable, what: Any, start: Int, end: Int) {
            for (listener in listeners) listener.onSpanRemoved(text, what, start, end)
        }

        override fun onSpanChanged(
            text: Spannable, what: Any, oldStart: Int, oldEnd: Int, newStart: Int, newEnd: Int,
        ) {
            if (newStart - oldStart == delta && newEnd - oldEnd == delta &&
                (what is DocumentStyle || what is CodeBlockMonoSpan || what is BlockSpacingSpan)
            ) return
            for (listener in listeners) {
                listener.onSpanChanged(text, what, oldStart, oldEnd, newStart, newEnd)
            }
        }
    }

    companion object {
        const val LARGE_DOCUMENT = 32_768
        val factory = object : Editable.Factory() {
            override fun newEditable(source: CharSequence): Editable = DocumentEditable(source)
        }
    }
}
