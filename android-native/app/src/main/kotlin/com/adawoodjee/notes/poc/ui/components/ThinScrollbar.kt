package com.adawoodjee.notes.poc.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.max

/**
 * Thin iOS-style rounded fading overlay scrollbar for [LazyColumn] lists.
 * Width: 3dp, right inset: 3dp, capsule ends, minimum thumb height: 36dp.
 */
fun Modifier.thinVerticalScrollbar(
    state: LazyListState,
    color: Color,
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 0.dp,
    width: Dp = 3.dp,
    endInset: Dp = 3.dp,
    minThumbHeight: Dp = 36.dp,
    reduceMotion: Boolean = false,
): Modifier = composed {
    val alphaAnim = remember { Animatable(0f) }

    LaunchedEffect(state, reduceMotion) {
        snapshotFlow { state.isScrollInProgress }.collectLatest { scrolling ->
            if (scrolling) {
                if (reduceMotion) {
                    alphaAnim.snapTo(1f)
                } else {
                    alphaAnim.animateTo(1f, animationSpec = tween(durationMillis = 120))
                }
            } else {
                delay(850L)
                if (reduceMotion) {
                    alphaAnim.snapTo(0f)
                } else {
                    alphaAnim.animateTo(0f, animationSpec = tween(durationMillis = 350))
                }
            }
        }
    }

    drawWithContent {
        drawContent()
        val currentAlpha = alphaAnim.value
        if (currentAlpha <= 0f) return@drawWithContent

        val layoutInfo = state.layoutInfo
        val visibleItems = layoutInfo.visibleItemsInfo
        val totalItemsCount = layoutInfo.totalItemsCount
        if (visibleItems.isEmpty() || totalItemsCount == 0) return@drawWithContent

        val viewportHeight = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).toFloat()
        if (viewportHeight <= 0f) return@drawWithContent

        val avgItemSize = visibleItems.sumOf { it.size }.toFloat() / visibleItems.size.toFloat()
        val stride = avgItemSize + layoutInfo.mainAxisItemSpacing
        val estimatedContentHeight = stride * totalItemsCount - layoutInfo.mainAxisItemSpacing +
            layoutInfo.beforeContentPadding + layoutInfo.afterContentPadding
        if (!state.canScrollForward && !state.canScrollBackward) return@drawWithContent
        if (estimatedContentHeight <= viewportHeight + 1f) return@drawWithContent

        val firstItem = visibleItems.first()
        val estimatedOffset = (firstItem.index * stride - firstItem.offset).coerceIn(
            0f,
            max(0f, estimatedContentHeight - viewportHeight),
        )

        val topPx = topPadding.toPx()
        val bottomPx = bottomPadding.toPx()
        val trackHeight = (size.height - topPx - bottomPx).coerceAtLeast(0f)
        if (trackHeight <= 0f) return@drawWithContent

        val minThumbPx = minThumbHeight.toPx().coerceAtMost(trackHeight)
        val thumbHeight = ((viewportHeight / estimatedContentHeight) * trackHeight)
            .coerceIn(minThumbPx, trackHeight)
        val scrollFraction = when {
            !state.canScrollBackward -> 0f
            !state.canScrollForward -> 1f
            else -> estimatedOffset / (estimatedContentHeight - viewportHeight)
        }
        val thumbTop = topPx + (trackHeight - thumbHeight) * scrollFraction
        val widthPx = width.toPx()
        val rightInsetPx = endInset.toPx()
        val cornerPx = widthPx * 0.5f

        drawRoundRect(
            color = color.copy(alpha = color.alpha * currentAlpha),
            topLeft = Offset(x = size.width - rightInsetPx - widthPx, y = thumbTop),
            size = Size(width = widthPx, height = thumbHeight),
            cornerRadius = CornerRadius(cornerPx, cornerPx),
        )
    }
}
