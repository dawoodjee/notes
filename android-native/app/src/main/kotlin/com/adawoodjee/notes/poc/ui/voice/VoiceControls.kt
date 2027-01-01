package com.adawoodjee.notes.poc.ui.voice

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.gestures.draggable2D
import androidx.compose.foundation.gestures.rememberDraggable2DState
import androidx.compose.foundation.layout.height
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.State
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import com.adawoodjee.notes.poc.ui.editor.FormatMetrics
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.adawoodjee.notes.poc.R
import com.adawoodjee.notes.poc.ui.components.NotesIcons
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens
import kotlinx.coroutines.launch

private const val QuickInsertSeconds = 30L
private const val QuickInsertCharacters = 400

@Composable
fun VoiceButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = NotesThemeTokens.colors
    Surface(modifier.size(48.dp), shape = CircleShape, color = colors.background,
        border = BorderStroke(1.dp, colors.border)) {
        IconButton(onClick) {
            Icon(VoiceWave, stringResource(R.string.voice_start), Modifier.size(21.dp), tint = colors.mutedForeground)
        }
    }
}

/**
 * Place at the bottom of the host layout. The controls consume any remaining IME inset.
 * Keep one instance mounted per voice session. [text] is the confirmed draft and [partial]
 * is the recognizer's current hypothesis. Resolve the hypothesis into [text] or clear it
 * before exposing a paused, ready session. While recording, insertion requests finalization.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun VoiceControls(
    text: String,
    partial: String,
    recording: Boolean,
    busy: Boolean,
    seconds: Long,
    error: String?,
    onToggle: () -> Unit,
    onDiscard: () -> Unit,
    onInsert: (String) -> Unit,
    modifier: Modifier = Modifier,
    onEdit: (String) -> Unit = {},
    preparing: Boolean = false,
    level: State<Float>? = null,
) {
    val colors = NotesThemeTokens.colors
    var collapsed by rememberSaveable { mutableStateOf(false) }
    var reviewing by rememberSaveable { mutableStateOf(false) }
    var confirmingDiscard by rememberSaveable { mutableStateOf(false) }
    var reviewValue by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }

    LaunchedEffect(text) {
        if (reviewValue.text != text) {
            reviewValue = TextFieldValue(text, TextRange(text.length))
        }
    }

    val liveDraft = remember(text, partial) {
        when {
            partial.isBlank() -> text
            text.isBlank() -> partial
            text.last().isWhitespace() || partial.first().isWhitespace() -> text + partial
            else -> "$text $partial"
        }
    }
    val quickInsert = seconds <= QuickInsertSeconds &&
        liveDraft.codePointCount(0, liveDraft.length) <= QuickInsertCharacters
    val canReview = !busy
    val canInsert = !busy && liveDraft.isNotBlank() &&
        if (reviewing) !recording && reviewValue.text.isNotBlank()
        else recording || text.isNotBlank()
    val shownError = error?.takeIf { it.isNotBlank() }

    val status = stringResource(
        when {
            busy -> R.string.voice_processing
            preparing -> R.string.voice_preparing
            recording -> R.string.voice_listening
            reviewing -> R.string.voice_review_title
            else -> R.string.voice_paused
        },
    )
    val toggleLabel = stringResource(if (recording) R.string.voice_pause else R.string.voice_resume)
    val insertLabel = stringResource(R.string.voice_insert)
    val reviewLabel = stringResource(R.string.voice_review)
    val discardLabel = stringResource(R.string.voice_discard)
    val toggleRecording: () -> Unit = {
        if (!recording) reviewing = false
        onToggle()
    }
    val openReview: () -> Unit = {
        reviewing = true
        collapsed = false
        if (recording) onToggle()
    }
    val insertDraft: () -> Unit = { onInsert(if (reviewing) reviewValue.text else text) }

    val expandedReview = reviewing && !collapsed
    val lineHeight = 19.sp
    val textHeight = with(LocalDensity.current) { lineHeight.toDp() * 2 }
    val reduceMotion = NotesThemeTokens.reduceMotion
    val scope = rememberCoroutineScope()
    val dragOffset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val dismissThreshold = with(LocalDensity.current) { 56.dp.toPx() }
    val requestDismiss by rememberUpdatedState {
        if (!busy) {
            if (liveDraft.isBlank()) onDiscard() else confirmingDiscard = true
        }
    }
    // If a discard could not be saved, the draft still exists: bring its pill back.
    LaunchedEffect(shownError, busy, confirmingDiscard, expandedReview) {
        if (shownError != null || busy || confirmingDiscard || expandedReview) dragOffset.snapTo(Offset.Zero)
    }
    BackHandler(enabled = !busy) {
        if (confirmingDiscard) confirmingDiscard = false else requestDismiss()
    }
    // Review mode keeps its text field scroll; the draft row and pill drag away.
    val dragModifier = if (expandedReview || confirmingDiscard) Modifier else Modifier
        .graphicsLayer {
            translationX = dragOffset.value.x
            translationY = dragOffset.value.y
            alpha = 1f - (dragOffset.value.getDistance() / (dismissThreshold * 2)).coerceIn(0f, 1f)
        }
        .draggable2D(
            state = rememberDraggable2DState { delta ->
                scope.launch {
                    val next = dragOffset.value + delta
                    dragOffset.snapTo(next.copy(y = next.y.coerceAtLeast(0f)))
                }
            },
            enabled = !busy,
            onDragStopped = {
                scope.launch {
                    val offset = dragOffset.value
                    val horizontal = kotlin.math.abs(offset.x) > offset.y
                    val dismiss = maxOf(kotlin.math.abs(offset.x), offset.y) > dismissThreshold
                    when {
                        reduceMotion -> dragOffset.snapTo(Offset.Zero)
                        dismiss && liveDraft.isBlank() -> {
                            val target = if (horizontal) Offset(kotlin.math.sign(offset.x), 0f) else Offset(0f, 1f)
                            dragOffset.animateTo(offset + target * (dismissThreshold * 2), tween(120))
                        }
                        else -> dragOffset.animateTo(Offset.Zero, spring())
                    }
                    if (dismiss) requestDismiss()
                }
            },
        )
    Box(
        modifier = modifier.fillMaxWidth().imePadding().padding(
            horizontal = FormatMetrics.PillSide, vertical = FormatMetrics.PillAboveKeyboard,
        ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = dragModifier.then(if (collapsed && !confirmingDiscard) Modifier.widthIn(max = 340.dp) else Modifier.fillMaxWidth()),
            shape = RoundedCornerShape(FormatMetrics.PillHeight / 2),
            color = colors.background,
            contentColor = colors.foreground,
            border = BorderStroke(1.dp, colors.border),
        ) {
            Column(
                if (expandedReview) Modifier.verticalScroll(rememberScrollState()).padding(10.dp)
                else Modifier.padding(horizontal = 4.dp),
            ) {
                if (expandedReview) {
                    OutlinedTextField(
                        value = reviewValue,
                        onValueChange = { value ->
                            val changed = value.text != reviewValue.text
                            reviewValue = value
                            if (changed) onEdit(value.text)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        readOnly = busy || recording,
                        label = { Text(stringResource(R.string.voice_draft)) },
                        minLines = 2, maxLines = 5,
                        shape = RoundedCornerShape(16.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.foreground),
                    )
                    if (confirmingDiscard) {
                        DiscardRow(busy, { confirmingDiscard = false }, onDiscard)
                    } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        VoiceIconButton(NotesIcons.Trash, stringResource(R.string.voice_discard),
                            enabled = !busy) { confirmingDiscard = true }
                        VoiceIconButton(if (recording) VoicePause else VoicePlay, toggleLabel,
                            enabled = !busy, onClick = toggleRecording)
                        androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                        TextButton(onClick = insertDraft, enabled = canInsert) {
                            Text(insertLabel, color = if (canInsert) colors.foreground else colors.mutedForeground)
                        }
                        VoiceIconButton(NotesIcons.ChevronDown, stringResource(R.string.voice_compact)) {
                            collapsed = true
                        }
                    }
                } else if (confirmingDiscard) {
                    DiscardRow(busy, { confirmingDiscard = false }, onDiscard)
                } else {
                    Row(
                        modifier = Modifier.semantics {
                            customActions = listOf(CustomAccessibilityAction(discardLabel) {
                                if (!busy) requestDismiss()
                                !busy
                            })
                        }.heightIn(min = FormatMetrics.PillHeight),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SoundWave(level, recording, status)
                        if (collapsed) {
                            VoiceTimer(seconds, Modifier.padding(horizontal = 8.dp), status)
                        } else {
                            // Pin the last two lines to the bottom as provisional words change.
                            Box(Modifier.weight(1f).heightIn(min = 44.dp)
                                .clickable(enabled = canReview, onClickLabel = reviewLabel, onClick = openReview)
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                                contentAlignment = Alignment.CenterStart) {
                                Text(
                                    liveDraft.ifBlank { stringResource(R.string.voice_swipe_hint) },
                                    modifier = Modifier.heightIn(max = textHeight)
                                        .verticalScroll(rememberScrollState(), reverseScrolling = true, enabled = false),
                                    color = colors.mutedForeground,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        lineHeight = lineHeight, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
                                )
                            }
                        }
                        VerticalDivider(Modifier.height(22.dp), color = colors.border)
                        VoiceIconButton(if (recording) VoicePause else VoicePlay, toggleLabel,
                            enabled = !busy, onClick = toggleRecording)
                        if (!collapsed) {
                            VoiceIconButton(NotesIcons.Check, if (quickInsert) insertLabel else reviewLabel,
                                enabled = canInsert, tint = colors.foreground,
                                onClick = if (quickInsert) insertDraft else openReview)
                        }
                        VoiceIconButton(
                            if (collapsed) NotesIcons.ChevronUp else NotesIcons.ChevronDown,
                            stringResource(if (collapsed) R.string.voice_expand else R.string.voice_compact),
                        ) { collapsed = !collapsed }
                    }
                }
                if (shownError != null) {
                    Text(shownError, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                        .heightIn(max = 80.dp).verticalScroll(rememberScrollState())
                        .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                        color = colors.mutedForeground, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** Asks in the pill itself, at the same height, so nothing jumps or covers the note. */
@Composable
private fun DiscardRow(busy: Boolean, onKeep: () -> Unit, onDiscard: () -> Unit) {
    val colors = NotesThemeTokens.colors
    Row(Modifier.fillMaxWidth().heightIn(min = FormatMetrics.PillHeight),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.voice_discard_title),
            Modifier.weight(1f).padding(start = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
            color = colors.foreground, style = MaterialTheme.typography.bodyMedium)
        TextButton(onKeep) {
            Text(stringResource(R.string.voice_keep_dictation), color = colors.mutedForeground)
        }
        TextButton(onDiscard, enabled = !busy) {
            Text(stringResource(R.string.voice_discard),
                color = if (busy) colors.mutedForeground else colors.destructive)
        }
    }
}

@Composable
private fun SoundWave(level: State<Float>?, recording: Boolean, status: String) {
    val color = NotesThemeTokens.colors.mutedForeground
    val reduceMotion = NotesThemeTokens.reduceMotion
    val bars = remember { floatArrayOf(.28f, .67f, 1f, .45f, .83f, .37f) }
    Canvas(Modifier.padding(start = 9.dp, end = 4.dp).size(22.dp)
        .semantics { contentDescription = status }) {
        val amplitude = when {
            !recording -> 0f
            reduceMotion -> .55f
            else -> level?.value?.coerceIn(0f, 1f) ?: 0f
        }
        bars.forEachIndexed { i, weight ->
            val x = (i + .5f) * size.width / bars.size
            val height = 1.dp.toPx() + (size.height / 2 - 2.dp.toPx()) * amplitude * weight
            drawLine(color, Offset(x, center.y - height), Offset(x, center.y + height),
                1.8.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
private fun VoiceTimer(seconds: Long, modifier: Modifier = Modifier, status: String? = null) {
    val elapsed = seconds.coerceAtLeast(0)
    val minutes = elapsed / 60
    val remainingSeconds = elapsed % 60
    val locale = LocalConfiguration.current.locales[0]
    val measureFormat = remember(locale) {
        MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE)
    }
    val duration = remember(measureFormat, elapsed) {
        measureFormat.formatMeasures(
            Measure(minutes, MeasureUnit.MINUTE),
            Measure(remainingSeconds, MeasureUnit.SECOND),
        )
    }
    val description = if (status == null) duration
    else stringResource(R.string.voice_status_time, status, duration)
    Text(
        stringResource(R.string.voice_timer, minutes, remainingSeconds),
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        color = NotesThemeTokens.colors.mutedForeground,
        style = MaterialTheme.typography.labelMedium.copy(
            fontFeatureSettings = "tnum",
            textDirection = TextDirection.Ltr,
        ),
        maxLines = 1,
    )
}

@Composable
private fun VoiceIconButton(
    icon: ImageVector,
    label: String,
    tint: Color = NotesThemeTokens.colors.mutedForeground,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(44.dp)) {
        Icon(icon, label, Modifier.size(20.dp), tint = if (enabled) tint else tint.copy(alpha = 0.38f))
    }
}

private val VoiceWave by lazy {
    voiceIcon("M3 10v4 M6.6 6v12 M10.2 3v18 M13.8 8v8 M17.4 5v14 M21 10v4")
}

private val VoicePause by lazy { voiceIcon("M9 5v14 M15 5v14") }
private val VoicePlay by lazy { voiceIcon("M8 5.5 18 12 8 18.5Z") }

private fun voiceIcon(vararg paths: String): ImageVector =
    ImageVector.Builder(
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
        .apply {
            paths.forEach { path ->
                addPath(
                    pathData = PathParser().parsePathString(path).toNodes(),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = NotesIcons.STROKE,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }
        .build()
