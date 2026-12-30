package com.adawoodjee.notes.poc.ui.editor

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import kotlinx.coroutines.flow.first
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adawoodjee.notes.poc.ui.components.ChromeButtonVariant
import com.adawoodjee.notes.poc.ui.components.ChromeCapsule
import com.adawoodjee.notes.poc.ui.components.ChromeCircleButton
import com.adawoodjee.notes.poc.ui.components.NotesIcons
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens

/**
 * Docked mobile Find & Replace bar replacing [FloatingFormatPill] while open.
 * Port of `components/FindBar.tsx` (compact mobile layout).
 */
@Composable
fun FindBar(
    query: String,
    onQueryChange: (String) -> Unit,
    replacement: String,
    onReplacementChange: (String) -> Unit,
    replaceOpen: Boolean,
    onToggleReplace: () -> Unit,
    matchCount: Int,
    currentMatch: Int,
    onStep: (direction: Int) -> Unit,
    onReplaceOne: () -> Unit,
    onReplaceAll: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NotesThemeTokens.colors
    val view = LocalView.current
    val focusRequester = remember { FocusRequester() }

    val window = LocalWindowInfo.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(focusRequester) {
        // The dropdown owns window focus until its exit animation finishes.
        androidx.compose.runtime.withFrameNanos { }
        androidx.compose.runtime.snapshotFlow { window.isWindowFocused }.first { it }
        focusRequester.requestFocus()
        keyboard?.show()
    }

    val statusText = when {
        query.isEmpty() -> ""
        matchCount == 0 -> "No results"
        currentMatch < 0 -> "$matchCount ${if (matchCount == 1) "match" else "matches"}"
        else -> "${currentMatch + 1} of $matchCount"
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .background(colors.background.copy(alpha = 0.96f))
            .border(0.5.dp, colors.border.copy(alpha = 0.6f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        // Row 1: Find capsule + Prev/Next capsule + Replace toggle + Done
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.foreground.copy(alpha = 0.10f))
                    .padding(horizontal = 12.dp),
            ) {
                Icon(
                    imageVector = NotesIcons.Search,
                    contentDescription = null,
                    tint = colors.mutedForeground,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text("Find", color = colors.mutedForeground, fontSize = 15.sp)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(color = colors.foreground, fontSize = 15.sp),
                        cursorBrush = SolidColor(colors.tint),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { if (matchCount > 0) onStep(1) }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .semantics { contentDescription = "Find in note" },
                    )
                }
                if (statusText.isNotEmpty()) {
                    Text(
                        text = statusText,
                        color = colors.mutedForeground,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
                if (query.isNotEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(colors.mutedForeground.copy(alpha = 0.6f))
                            .clickable {
                                onQueryChange("")
                                runCatching { focusRequester.requestFocus() }
                            }
                            .semantics { contentDescription = "Clear search" },
                    ) {
                        Icon(
                            imageVector = NotesIcons.Close,
                            contentDescription = null,
                            tint = colors.background,
                            modifier = Modifier.size(11.dp),
                        )
                    }
                }
            }

            ChromeCapsule {
                ChromeCircleButton(
                    label = "Previous match",
                    icon = NotesIcons.ChevronUp,
                    enabled = matchCount > 0,
                    inCapsule = true,
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onStep(-1)
                    },
                )
                ChromeCircleButton(
                    label = "Next match",
                    icon = NotesIcons.ChevronDown,
                    enabled = matchCount > 0,
                    inCapsule = true,
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onStep(1)
                    },
                )
            }

            ChromeCircleButton(
                label = "Replace",
                icon = NotesIcons.Pencil,
                selected = replaceOpen,
                surfaceSize = 36.dp,
                circleSize = 34.dp,
                onClick = onToggleReplace,
            )

            ChromeCircleButton(
                label = "Done",
                icon = NotesIcons.Check,
                variant = ChromeButtonVariant.ACCENT,
                surfaceSize = 36.dp,
                circleSize = 34.dp,
                onClick = onClose,
            )
        }

        // Row 2: Replace input + Replace + All pills
        if (replaceOpen) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.foreground.copy(alpha = 0.10f))
                        .padding(horizontal = 12.dp),
                ) {
                    Icon(
                        imageVector = NotesIcons.Pencil,
                        contentDescription = null,
                        tint = colors.mutedForeground,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (replacement.isEmpty()) {
                            Text("Replace", color = colors.mutedForeground, fontSize = 15.sp)
                        }
                        BasicTextField(
                            value = replacement,
                            onValueChange = onReplacementChange,
                            singleLine = true,
                            textStyle = TextStyle(color = colors.foreground, fontSize = 15.sp),
                            cursorBrush = SolidColor(colors.tint),
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDescription = "Replacement text" },
                        )
                    }
                }
                val canReplace = matchCount > 0 && query.isNotEmpty()
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(36.dp)
                        .alpha(if (canReplace) 1f else 0.45f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.foreground.copy(alpha = 0.10f))
                        .clickable(enabled = canReplace, onClick = onReplaceOne)
                        .padding(horizontal = 14.dp),
                ) {
                    Text("Replace", color = colors.foreground, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(36.dp)
                        .alpha(if (canReplace) 1f else 0.45f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.foreground.copy(alpha = 0.10f))
                        .clickable(enabled = canReplace, onClick = onReplaceAll)
                        .padding(horizontal = 14.dp),
                ) {
                    Text("All", color = colors.foreground, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}
