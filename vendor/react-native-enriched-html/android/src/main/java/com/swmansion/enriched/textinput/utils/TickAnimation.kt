package com.swmansion.enriched.textinput.utils

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.text.Spannable
import android.text.Spanned
import android.text.style.UpdateAppearance
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import com.swmansion.enriched.textinput.spans.EnrichedInputCheckboxListSpan

private const val TICK_MS = 180L

/**
 * Vendored: grows a checkbox's fill in or out after it was toggled.
 *
 * Android keeps a drawing of each block of text and reuses it, so `invalidate()`
 * alone shows nothing new. Adding and removing an appearance span over the line
 * is the public way to say "draw this line again". It isn't one of the editor's
 * own spans, so no change is reported and nothing is saved.
 *
 * With animations turned off in Android's settings the animator ends at once.
 */
fun TextView.animateTick(span: EnrichedInputCheckboxListSpan) {
  fun redraw() {
    val text = text as? Spannable ?: return
    val start = text.getSpanStart(span)
    val end = text.getSpanEnd(span)
    if (start < 0 || end <= start) return
    val poke = object : UpdateAppearance {}
    text.setSpan(poke, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    text.removeSpan(poke)
  }

  ValueAnimator.ofFloat(0f, 1f).apply {
    duration = TICK_MS
    interpolator = DecelerateInterpolator()
    addUpdateListener {
      span.tickProgress = it.animatedValue as Float
      redraw()
    }
    addListener(
      object : AnimatorListenerAdapter() {
        override fun onAnimationEnd(animation: Animator) {
          span.tickProgress = null
          redraw()
        }
      },
    )
    start()
  }
}
