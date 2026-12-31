package com.adawoodjee.notes.poc.ui.voice

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.adawoodjee.notes.poc.R
import com.adawoodjee.notes.poc.ui.components.NotesIcons
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens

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
@OptIn(ExperimentalLayoutApi::class)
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
    val canReview = !busy && liveDraft.isNotBlank()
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

    Box(
        modifier = modifier.fillMaxWidth().imePadding().padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = if (collapsed) {
                Modifier.widthIn(max = 360.dp)
            } else {
                Modifier.widthIn(max = 460.dp).fillMaxWidth()
            },
            shape = if (collapsed && shownError == null) CircleShape else RoundedCornerShape(24.dp),
            color = colors.card,
            contentColor = colors.foreground,
            border = BorderStroke(1.dp, colors.border),
            shadowElevation = 4.dp,
        ) {
            Column(
                modifier = if (collapsed) Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                else Modifier.verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (collapsed) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        VoiceIconButton(NotesIcons.ChevronUp, stringResource(R.string.voice_expand)) {
                            collapsed = false
                        }
                        Box(
                            Modifier.padding(end = 6.dp).size(6.dp).background(
                                if (recording && !busy) colors.tint else colors.mutedForeground,
                                CircleShape,
                            ),
                        )
                        VoiceTimer(
                            seconds,
                            modifier = Modifier.weight(1f, fill = false),
                            status = status,
                        )
                        VoiceIconButton(
                            if (recording) VoicePause else VoicePlay,
                            toggleLabel,
                            enabled = !busy,
                            onClick = toggleRecording,
                        )
                        if (quickInsert && !reviewing) {
                            VoiceIconButton(
                                NotesIcons.Check,
                                insertLabel,
                                tint = colors.tint,
                                enabled = canInsert,
                                onClick = insertDraft,
                            )
                        } else {
                            VoiceIconButton(
                                NotesIcons.Pencil,
                                reviewLabel,
                                tint = colors.tint,
                                enabled = reviewing || canReview,
                            ) {
                                if (reviewing) collapsed = false else openReview()
                            }
                        }
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.size(36.dp).background(colors.secondary, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(VoiceWave, null, Modifier.size(20.dp), tint = colors.mutedForeground)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                status,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                style = MaterialTheme.typography.labelLarge,
                            )
                            VoiceTimer(seconds)
                        }
                        VoiceIconButton(NotesIcons.ChevronDown, stringResource(R.string.voice_compact)) {
                            collapsed = true
                        }
                    }
                    if (reviewing) {
                        OutlinedTextField(
                            value = reviewValue,
                            onValueChange = { value ->
                                val textChanged = value.text != reviewValue.text
                                reviewValue = value
                                if (textChanged) onEdit(value.text)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            readOnly = busy || recording,
                            label = { Text(stringResource(R.string.voice_draft)) },
                            minLines = 2,
                            maxLines = 5,
                            shape = RoundedCornerShape(16.dp),
                            textStyle = MaterialTheme.typography.bodyMedium,
                        )
                    } else {
                        Text(
                            text = liveDraft.ifBlank { stringResource(R.string.voice_empty_draft) },
                            modifier = Modifier.fillMaxWidth()
                                .background(colors.secondary, RoundedCornerShape(16.dp))
                                .heightIn(min = 56.dp, max = 108.dp)
                                .verticalScroll(rememberScrollState(), reverseScrolling = true)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            color = colors.mutedForeground,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }

                if (shownError != null) {
                    Text(
                        shownError,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                            .heightIn(max = 80.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        color = colors.mutedForeground,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                if (!collapsed) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                    ) {
                        VoiceIconButton(
                            NotesIcons.Trash,
                            stringResource(R.string.voice_discard),
                            enabled = !busy,
                        ) { confirmingDiscard = true }
                        TextButton(onClick = toggleRecording, enabled = !busy) { Text(toggleLabel) }
                        if (!reviewing && quickInsert) {
                            TextButton(onClick = openReview, enabled = canReview) { Text(reviewLabel) }
                        }
                        val showInsert = reviewing || quickInsert
                        Button(
                            onClick = if (showInsert) insertDraft else openReview,
                            enabled = if (showInsert) canInsert else canReview,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.tintButton,
                                contentColor = colors.onAccent,
                            ),
                        ) {
                            Text(if (showInsert) insertLabel else reviewLabel)
                        }
                    }
                }
            }
        }
    }

    if (confirmingDiscard) {
        AlertDialog(
            onDismissRequest = { confirmingDiscard = false },
            title = { Text(stringResource(R.string.voice_discard_title)) },
            text = { Text(stringResource(R.string.voice_discard_message)) },
            containerColor = colors.popover,
            titleContentColor = colors.popoverForeground,
            textContentColor = colors.popoverForeground,
            dismissButton = {
                TextButton(onClick = { confirmingDiscard = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        confirmingDiscard = false
                        onDiscard()
                    },
                ) {
                    Text(
                        stringResource(R.string.voice_discard),
                        color = if (busy) colors.mutedForeground else colors.destructive,
                    )
                }
            },
        )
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
    IconButton(onClick = onClick, enabled = enabled) {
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
