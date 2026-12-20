package com.swmansion.enriched.common.spans

import android.graphics.Color
import android.text.TextPaint
import android.text.style.StrikethroughSpan
import com.swmansion.enriched.common.EnrichedStyle
import com.swmansion.enriched.common.spans.interfaces.EnrichedInlineSpan

open class EnrichedStrikeThroughSpan(
  private val enrichedStyle: EnrichedStyle,
) : StrikethroughSpan(),
  EnrichedInlineSpan {
  /**
   * Vendored: struck text steps back. Only how it's drawn, never saved. Text
   * with a colour of its own (a highlight, a quote, a link) keeps it; the
   * platform draws the line in the letters' colour.
   */
  override fun updateDrawState(ds: TextPaint) {
    super.updateDrawState(ds)
    val color = ds.color
    if (ds.bgColor != 0 || color == enrichedStyle.blockquoteColor || color == enrichedStyle.aColor) return
    ds.color = Color.argb((Color.alpha(color) * 0.68f).toInt(), Color.red(color), Color.green(color), Color.blue(color))
  }
}
