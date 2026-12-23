package com.swmansion.enriched.textinput.spans

import android.graphics.Paint
import android.text.Spanned
import android.text.style.LineHeightSpan
import com.swmansion.enriched.common.pixelFromSpOrDp
import com.swmansion.enriched.common.spans.interfaces.EnrichedHeadingSpan
import com.swmansion.enriched.common.spans.interfaces.EnrichedListSpan

class EnrichedLineHeightSpan(
  val lineHeight: Float,
  val allowFontScaling: Boolean,
  // Vendored (0028): px of space under a heading and under a list's last item.
  val blockSpacingPx: Int = 0,
) : LineHeightSpan {
  // Vendored (0017): not a MetricAffectingSpan. It covers the whole note, so
  // as one, every key re-laid out the whole note twice. applyLineSpacing
  // forces the one re-layout it needs when it's set.

  override fun chooseHeight(
    text: CharSequence,
    start: Int,
    end: Int,
    spanstartv: Int,
    v: Int,
    fm: Paint.FontMetricsInt,
  ) {
    val lineHeightPx = pixelFromSpOrDp(lineHeight, allowFontScaling)
    val currentHeight = (fm.descent - fm.ascent).toFloat()
    if (lineHeightPx > currentHeight) {
      val extra = (lineHeightPx - currentHeight).toInt()
      fm.ascent -= extra
      fm.top = minOf(fm.top, fm.ascent)
    }

    val below = spaceBelow(text, start, end)
    fm.descent += below
    fm.bottom += below
  }

  /** Space under the line `start..end`: only when it ends a block. */
  fun spaceBelow(
    text: CharSequence,
    start: Int,
    end: Int,
  ): Int {
    if (blockSpacingPx == 0 || text !is Spanned) return 0
    // The last line of the note has nothing under it to be kept away from.
    if (end <= start || text[end - 1] != '\n') return 0
    val endsBlock =
      if (hasSpan<EnrichedListSpan>(text, start)) {
        !hasSpan<EnrichedListSpan>(text, end)
      } else {
        hasSpan<EnrichedHeadingSpan>(text, start)
      }
    return if (endsBlock) blockSpacingPx else 0
  }

  private inline fun <reified T : Any> hasSpan(
    text: Spanned,
    at: Int,
  ): Boolean = at < text.length && text.getSpans(at, at + 1, T::class.java).isNotEmpty()
}
