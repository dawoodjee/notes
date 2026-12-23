package com.swmansion.enriched.textinput.watchers

import android.text.SpanWatcher
import android.text.Spannable
import android.text.style.MetricAffectingSpan
import android.text.style.ParagraphStyle
import com.facebook.react.bridge.ReactContext
import com.facebook.react.uimanager.UIManagerHelper
import com.swmansion.enriched.common.ForceRedrawSpan
import com.swmansion.enriched.common.parser.EnrichedParser
import com.swmansion.enriched.common.spans.EnrichedBlockQuoteSpan
import com.swmansion.enriched.common.spans.interfaces.EnrichedHeadingSpan
import com.swmansion.enriched.common.spans.interfaces.EnrichedInlineSpan
import com.swmansion.enriched.common.spans.interfaces.EnrichedListSpan
import com.swmansion.enriched.textinput.EnrichedTextInputView
import com.swmansion.enriched.textinput.events.OnChangeHtmlEvent
import com.swmansion.enriched.textinput.spans.EnrichedInputOrderedListSpan
import com.swmansion.enriched.textinput.spans.interfaces.EnrichedInputSpan
import com.swmansion.enriched.textinput.utils.getSafeSpanBoundaries

class EnrichedSpanWatcher(
  private val view: EnrichedTextInputView,
) : SpanWatcher {
  private var previousHtml: String? = null

  override fun onSpanAdded(
    text: Spannable,
    what: Any,
    start: Int,
    end: Int,
  ) {
    updateNextLineLayout(what, text, end)
    relayoutParagraphSpan(what, text, start, end)
    updateUnorderedListSpans(what, text, end)
    emitEvent(text, what)
  }

  override fun onSpanRemoved(
    text: Spannable,
    what: Any,
    start: Int,
    end: Int,
  ) {
    updateNextLineLayout(what, text, end)
    relayoutParagraphSpan(what, text, start, end)
    updateUnorderedListSpans(what, text, end)
    emitEvent(text, what)
  }

  override fun onSpanChanged(
    text: Spannable,
    what: Any,
    ostart: Int,
    oend: Int,
    nstart: Int,
    nend: Int,
  ) {
    // Do nothing for now
  }

  // Vendored (0017): list and quote spans no longer extend MetricAffectingSpan,
  // because Android re-lays out every such span after the cursor on each key
  // (two passes each), which made typing in a long list take ~0.5 s a key.
  // Without it, adding or removing one doesn't re-lay out its lines, so a
  // throwaway MetricAffectingSpan over the same range does that, once.
  private fun relayoutParagraphSpan(
    what: Any,
    text: Spannable,
    start: Int,
    end: Int,
  ) {
    if (what !is EnrichedListSpan && what !is EnrichedBlockQuoteSpan) return
    val safeStart = start.coerceIn(0, text.length)
    val safeEnd = end.coerceIn(safeStart, text.length)
    val redraw = ForceRedrawSpan()
    text.setSpan(redraw, safeStart, safeEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    text.removeSpan(redraw)
    // Vendored (0028): the line above may have just become, or stopped being,
    // the end of its list.
    if (what is EnrichedListSpan) view.relayoutParagraphBefore(safeStart)
  }

  private fun updateUnorderedListSpans(
    what: Any,
    text: Spannable,
    end: Int,
  ) {
    if (what is EnrichedInputOrderedListSpan) {
      view.listStyles?.updateOrderedListIndexes(text, end)
    }
  }

  // After adding/removing heading or inline MetricAffectingSpan spans, we have to manually set empty paragraph span to the following text
  // This allows us to update the layout (as it's not updated automatically - looks like an Android issue)
  private fun updateNextLineLayout(
    what: Any,
    text: Spannable,
    end: Int,
  ) {
    class EmptySpan : ParagraphStyle

    if (what is EnrichedHeadingSpan || (what is EnrichedInlineSpan && what is MetricAffectingSpan)) {
      val finalStart = (end + 1)
      val finalEnd = text.length
      val (safeStart, safeEnd) = text.getSafeSpanBoundaries(finalStart, finalEnd)
      text.setSpan(EmptySpan(), safeStart, safeEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
  }

  fun emitEvent(
    s: Spannable,
    what: Any?,
  ) {
    // Do not parse spannable and emit event if onChangeHtml is not provided
    if (!view.shouldEmitHtml) return

    // Emit event only if we change one of ours spans
    if (what != null && what !is EnrichedInputSpan) return

    val html = EnrichedParser.toHtml(s)
    if (html == previousHtml) return

    previousHtml = html
    val context = view.context as ReactContext
    val surfaceId = UIManagerHelper.getSurfaceId(context)
    val dispatcher = UIManagerHelper.getEventDispatcherForReactTag(context, view.id)
    dispatcher?.dispatchEvent(
      OnChangeHtmlEvent(
        surfaceId,
        view.id,
        html,
        view.experimentalSynchronousEvents,
      ),
    )
  }
}
