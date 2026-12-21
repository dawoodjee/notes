package com.swmansion.enriched.textinput.spans

import android.graphics.Paint
import android.text.Spannable
import android.text.style.LineHeightSpan
import com.swmansion.enriched.common.pixelFromSpOrDp
import com.swmansion.enriched.common.spans.interfaces.EnrichedHeadingSpan

class EnrichedLineHeightSpan(
  val lineHeight: Float,
  val allowFontScaling: Boolean,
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
    if (lineHeightPx <= currentHeight) return

    val extra = (lineHeightPx - currentHeight).toInt()
    fm.ascent -= extra
    fm.top = minOf(fm.top, fm.ascent)
  }
}
