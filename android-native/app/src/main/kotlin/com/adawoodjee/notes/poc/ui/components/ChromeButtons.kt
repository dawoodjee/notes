package com.adawoodjee.notes.poc.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens

/** Measured sizes matching lib/layout/chromeMetrics.ts. */
object ChromeMetrics {
    val Surface: Dp = 36.dp
    val TouchTarget: Dp = 44.dp
    val SlotWidth: Dp = 39.dp
    val CapsulePadding: Dp = 4.dp
    val GroupGap: Dp = 14.dp
    val GlyphSize: Dp = 20.dp
    val TopBarHeight: Dp = 64.dp
    val TitleInset = 22.dp
}

enum class ChromeButtonVariant {
    PLAIN,
    ACCENT,
    BARE,
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChromeCircleButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    glyphText: String? = null,
    variant: ChromeButtonVariant = ChromeButtonVariant.PLAIN,
    selected: Boolean = false,
    enabled: Boolean = true,
    surfaceSize: Dp = ChromeMetrics.Surface,
    circleSize: Dp = ChromeMetrics.Surface,
    inCapsule: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    customContent: (@Composable () -> Unit)? = null,
) {
    val colors = NotesThemeTokens.colors
    val reduceMotion = NotesThemeTokens.reduceMotion
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    // Finger-down haptic matching IconButton.tsx (fires on press-in, not release).
    LaunchedEffect(pressed, enabled) {
        if (pressed && enabled) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    val scale by animateFloatAsState(
        targetValue = if (!reduceMotion && pressed && enabled) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 900f),
        label = "chromePressScale",
    )

    // Brief brighter activation glow when toggled ON (skipped on initial mount).
    val flash = remember { Animatable(0f) }
    LaunchedEffect(selected) {
        if (selected && !reduceMotion) {
            flash.snapTo(1f)
            flash.animateTo(0f, animationSpec = tween(durationMillis = 220))
        }
    }

    val outerWidth = if (inCapsule) ChromeMetrics.SlotWidth else maxOf(ChromeMetrics.TouchTarget, surfaceSize)
    val outerHeight = if (inCapsule) ChromeMetrics.Surface else maxOf(ChromeMetrics.TouchTarget, surfaceSize)
    val paintedDiameter = if (inCapsule) circleSize.coerceAtMost(32.dp) else circleSize

    val surfaceBg = when {
        inCapsule || variant == ChromeButtonVariant.BARE -> Color.Transparent
        variant == ChromeButtonVariant.ACCENT -> colors.tintButton
        else -> colors.foreground.copy(alpha = 0.10f)
    }
    val tintColor = when {
        !enabled -> colors.mutedForeground.copy(alpha = 0.42f)
        variant == ChromeButtonVariant.ACCENT -> colors.onAccent
        selected -> colors.foreground
        else -> colors.foreground
    }
    val borderColor = if (!inCapsule && variant == ChromeButtonVariant.PLAIN) {
        colors.border.copy(alpha = 0.35f)
    } else {
        Color.Transparent
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(width = outerWidth, height = outerHeight)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .combinedClickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .semantics { contentDescription = label },
    ) {
        // Painted surface (36dp circle inside 44dp touch target)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(paintedDiameter)
                .clip(CircleShape)
                .background(surfaceBg)
                .border(0.5.dp, borderColor, CircleShape),
        ) {
            // Selected fill circle
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(paintedDiameter)
                        .clip(CircleShape)
                        .background(colors.tintFill.copy(alpha = 0.24f + flash.value * 0.28f)),
                )
            }
            // Press overlay
            if (pressed && enabled) {
                Box(
                    modifier = Modifier
                        .size(paintedDiameter)
                        .clip(CircleShape)
                        .background(colors.foreground.copy(alpha = 0.14f)),
                )
            }
            when {
                customContent != null -> customContent()
                icon != null -> Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tintColor,
                    modifier = Modifier.size(ChromeMetrics.GlyphSize),
                )
                glyphText != null -> Text(
                    text = glyphText,
                    color = tintColor,
                    fontSize = if (glyphText.length == 1) 17.sp else 15.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
fun ChromeCapsule(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = NotesThemeTokens.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .height(ChromeMetrics.Surface)
            .clip(RoundedCornerShape(ChromeMetrics.Surface / 2))
            .background(colors.foreground.copy(alpha = 0.10f))
            .border(0.5.dp, colors.border.copy(alpha = 0.35f), RoundedCornerShape(ChromeMetrics.Surface / 2))
            .padding(horizontal = ChromeMetrics.CapsulePadding),
        content = content,
    )
}

@Composable
fun ChromeTopScrim(
    height: Dp,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(
                Brush.verticalGradient(
                    0f to backgroundColor,
                    0.68f to backgroundColor.copy(alpha = 0.88f),
                    1f to Color.Transparent,
                ),
            ),
    )
}

@Composable
fun ChromeBottomScrim(
    height: Dp,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.35f to backgroundColor.copy(alpha = 0.85f),
                    1f to backgroundColor,
                ),
            ),
    )
}

@Composable
fun NotesTopBar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier.fillMaxWidth().height(ChromeMetrics.TopBarHeight).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        content = content,
    )
}

@Composable
fun NotesTitle(title: String, count: Int? = null) {
    val colors = NotesThemeTokens.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = ChromeMetrics.TitleInset).padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            title, color = colors.foreground, fontSize = 30.sp, fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
        )
        if (count != null) Text(
            count.toString(), color = colors.mutedForeground, fontSize = 20.sp,
            modifier = Modifier.alignByBaseline(),
        )
    }
}
