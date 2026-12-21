package com.swmansion.enriched.common.spans

import android.graphics.Canvas
import android.graphics.Paint
import android.text.Layout
import android.text.Spanned
import android.text.style.LeadingMarginSpan
import com.swmansion.enriched.common.EnrichedStyle
import com.swmansion.enriched.common.ListIndentUtils
import com.swmansion.enriched.common.spans.interfaces.EnrichedListSpan
import com.swmansion.enriched.textinput.spans.EnrichedSpans

// https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/text/style/BulletSpan.java
open class EnrichedUnorderedListSpan(
  private val enrichedStyle: EnrichedStyle,
  override var ancestorListStyles: List<String> = emptyList(),
) : LeadingMarginSpan,
  EnrichedListSpan {
  override val listStyle: String = EnrichedSpans.UNORDERED_LIST

  // Vendored (0017): not a MetricAffectingSpan. Android re-lays out every
  // such span after the cursor on each key; the span watcher forces the
  // one re-layout this needs when the span is added or removed.

  private fun ancestorsIndent(): Int = ListIndentUtils.ancestorsIndent(ancestorListStyles, enrichedStyle)

  override fun getLeadingMargin(p0: Boolean): Int = ancestorsIndent() + levelIndent(enrichedStyle)

  override fun drawLeadingMargin(
    canvas: Canvas,
    paint: Paint,
    x: Int,
    dir: Int,
    top: Int,
    baseline: Int,
    bottom: Int,
    text: CharSequence,
    start: Int,
    end: Int,
    first: Boolean,
    layout: Layout?,
  ) {
    val spannedText = text as Spanned

    if (spannedText.getSpanStart(this) == start) {
      val style = paint.style
      val oldColor = paint.color
      paint.color = enrichedStyle.ulBulletColor
      paint.style = Paint.Style.FILL

      val bulletRadius = enrichedStyle.ulBulletSize / 2f
      val fm = paint.fontMetricsInt
      val yPosition = baseline + (fm.ascent + fm.descent) / 2f
      val xPosition = x + dir * bulletRadius + enrichedStyle.ulMarginLeft + ancestorsIndent()

      canvas.drawCircle(xPosition, yPosition, bulletRadius, paint)

      paint.color = oldColor
      paint.style = style
    }
  }

  companion object {
    fun levelIndent(enrichedStyle: EnrichedStyle): Int = enrichedStyle.ulBulletSize + enrichedStyle.ulGapWidth + enrichedStyle.ulMarginLeft
  }
}
