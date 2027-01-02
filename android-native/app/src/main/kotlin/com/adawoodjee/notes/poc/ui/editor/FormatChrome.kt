package com.adawoodjee.notes.poc.ui.editor

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.adawoodjee.notes.poc.R
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adawoodjee.notes.poc.editor.HighlightHue
import com.adawoodjee.notes.poc.editor.SelectionStyleState
import com.adawoodjee.notes.poc.ui.components.ChromeCircleButton
import com.adawoodjee.notes.poc.ui.components.NotesIcons
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens

/** Measured sizes matching lib/layout/formatPanel.ts. */
object FormatMetrics {
    val PillHeight = 48.dp
    val PillSide = 12.dp
    val PillAboveKeyboard = 13.dp
    val PillPitch = 46.dp
    val PillCircle = 38.dp
    val PanelSide = 8.dp
    val PanelRadius = 36.dp
    val PanelRowHeight = 43.dp
    val PanelRowGap = 12.dp
}

private val LIST_ORDER = listOf("ul", "dash", "ol", "checkbox")

@Composable
fun FloatingFormatPill(
    styleState: SelectionStyleState,
    lastUsedListKind: String,
    activeHue: HighlightHue,
    onOpenPanel: () -> Unit,
    onToggleBold: () -> Unit,
    onToggleItalic: () -> Unit,
    onToggleUnderline: () -> Unit,
    onToggleStrike: () -> Unit,
    onToggleHighlight: () -> Unit,
    onPickHue: (HighlightHue) -> Unit,
    onToggleList: (String) -> Unit,
    onIndent: () -> Unit,
    onOutdent: () -> Unit,
    onToggleQuote: () -> Unit,
    onToggleInlineCode: () -> Unit,
    onAddPicture: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NotesThemeTokens.colors
    var huesInlineOpen by remember { mutableStateOf(false) }

    val onListLine = styleState.listKind != null
    val remainingLists = LIST_ORDER.filter { it != lastUsedListKind || onListLine }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = FormatMetrics.PillSide, vertical = FormatMetrics.PillAboveKeyboard),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(FormatMetrics.PillHeight)
                .clip(RoundedCornerShape(FormatMetrics.PillHeight / 2))
                .background(colors.background)
                .border(1.dp, colors.border, RoundedCornerShape(FormatMetrics.PillHeight / 2))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp),
        ) {
            if (huesInlineOpen) {
                PillSlot {
                    PillIconButton(
                        label = "Back to formatting",
                        icon = NotesIcons.ChevronLeft,
                        selected = false,
                        onClick = { huesInlineOpen = false },
                    )
                }
                for (hue in HighlightHue.entries) {
                    PillSlot {
                        HueSwatchButton(
                            hue = hue,
                            selected = hue == activeHue,
                            onClick = {
                                onPickHue(hue)
                                huesInlineOpen = false
                            },
                        )
                    }
                }
            } else {
                // Fixed leading Aa
                PillSlot {
                    PillLetterButton(
                        label = "Text styles",
                        text = "Aa",
                        selected = false,
                        fontWeight = FontWeight.Medium,
                        onClick = onOpenPanel,
                    )
                }

                PillSlot {
                    PillIconButton(
                        label = stringResource(R.string.picture_add),
                        icon = NotesIcons.Image,
                        selected = false,
                        onClick = onAddPicture,
                    )
                }

                // Contextual slot after that (Decision #5): Outdent/Indent on list line, else last-used list
                if (onListLine) {
                    PillSlot {
                        PillIconButton(
                            label = "Outdent",
                            icon = NotesIcons.Outdent,
                            selected = false,
                            onClick = onOutdent,
                        )
                    }
                    PillSlot {
                        PillIconButton(
                            label = "Indent",
                            icon = NotesIcons.Indent,
                            selected = false,
                            onClick = onIndent,
                        )
                    }
                } else {
                    PillSlot {
                        PillIconButton(
                            label = listLabel(lastUsedListKind),
                            icon = listIcon(lastUsedListKind),
                            selected = false,
                            onClick = { onToggleList(lastUsedListKind) },
                        )
                    }
                }

                // B I U S
                PillSlot {
                    PillLetterButton(
                        label = "Bold",
                        text = "B",
                        selected = styleState.bold,
                        fontWeight = FontWeight.Bold,
                        onClick = onToggleBold,
                    )
                }
                PillSlot {
                    PillLetterButton(
                        label = "Italic",
                        text = "I",
                        selected = styleState.italic,
                        fontStyle = FontStyle.Italic,
                        fontFamily = FontFamily.Serif,
                        onClick = onToggleItalic,
                    )
                }
                PillSlot {
                    PillLetterButton(
                        label = "Underline",
                        text = "U",
                        selected = styleState.underline,
                        textDecoration = TextDecoration.Underline,
                        onClick = onToggleUnderline,
                    )
                }
                PillSlot {
                    PillLetterButton(
                        label = "Strikethrough",
                        text = "S",
                        selected = styleState.strike,
                        textDecoration = TextDecoration.LineThrough,
                        onClick = onToggleStrike,
                    )
                }

                // Highlighter (long-press opens hues) + current hue dot
                PillSlot {
                    PillIconButton(
                        label = "Highlight",
                        icon = NotesIcons.Highlighter,
                        selected = styleState.activeHighlightHue != null,
                        onClick = onToggleHighlight,
                        onLongClick = { huesInlineOpen = true },
                    )
                }
                PillSlot {
                    HueSwatchButton(
                        hue = activeHue,
                        selected = false,
                        dotSize = 14.dp,
                        onClick = { huesInlineOpen = true },
                    )
                }

                // Quote
                PillSlot {
                    PillIconButton(
                        label = "Block quote",
                        icon = NotesIcons.Quote,
                        selected = styleState.quote,
                        onClick = onToggleQuote,
                    )
                }

                // Remaining lists
                for (kind in remainingLists) {
                    PillSlot {
                        PillIconButton(
                            label = listLabel(kind),
                            icon = listIcon(kind),
                            selected = styleState.listKind == kind,
                            onClick = { onToggleList(kind) },
                        )
                    }
                }

                // Inline code at the end (matches BAR_ORDER)
                PillSlot {
                    PillIconButton(
                        label = "Code",
                        icon = NotesIcons.Code,
                        selected = styleState.inlineCode,
                        onClick = onToggleInlineCode,
                    )
                }
            }
        }
    }
}

@Composable
fun FormatPanel(
    styleState: SelectionStyleState,
    activeHue: HighlightHue,
    onBlockStyle: (String) -> Unit,
    onToggleBold: () -> Unit,
    onToggleItalic: () -> Unit,
    onToggleUnderline: () -> Unit,
    onToggleStrike: () -> Unit,
    onToggleHighlight: () -> Unit,
    onPickHue: (HighlightHue) -> Unit,
    onToggleList: (String) -> Unit,
    onOutdent: () -> Unit,
    onIndent: () -> Unit,
    onToggleQuote: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NotesThemeTokens.colors
    var huesExpanded by remember { mutableStateOf(false) }

    Column(
        verticalArrangement = Arrangement.spacedBy(FormatMetrics.PanelRowGap),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = FormatMetrics.PanelSide)
            .padding(bottom = FormatMetrics.PanelSide)
            .clip(RoundedCornerShape(FormatMetrics.PanelRadius))
            .background(colors.popover)
            .border(0.75.dp, colors.border, RoundedCornerShape(FormatMetrics.PanelRadius))
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        // Header: "Format" + ✕ circle
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "Format",
                color = colors.foreground,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
            ChromeCircleButton(
                label = "Close format panel",
                icon = NotesIcons.Close,
                surfaceSize = 34.dp,
                circleSize = 32.dp,
                onClick = onClose,
            )
        }

        // Row 1: Style pills (Title, Heading, Subheading, Body, Monostyled)
        val isBody = styleState.headingLevel == 0 && styleState.listKind == null && !styleState.quote && !styleState.codeBlock
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            StylePill("Title", fontSize = 19, fontWeight = FontWeight.Bold, selected = styleState.headingLevel == 1) {
                onBlockStyle("h1")
            }
            StylePill("Heading", fontSize = 17, fontWeight = FontWeight.Bold, selected = styleState.headingLevel == 2) {
                onBlockStyle("h2")
            }
            StylePill("Subheading", fontSize = 15, fontWeight = FontWeight.SemiBold, selected = styleState.headingLevel == 3) {
                onBlockStyle("h3")
            }
            StylePill("Body", fontSize = 15, fontWeight = FontWeight.Normal, selected = isBody) {
                onBlockStyle("p")
            }
            StylePill(
                "Monostyled",
                fontSize = 14,
                fontWeight = FontWeight.Normal,
                fontFamily = FontFamily.Monospace,
                selected = styleState.codeBlock,
            ) {
                onBlockStyle("codeblock")
            }
        }

        // Row 2: [ B | I | U | S ] + [ Highlighter | hue dot ]
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            PanelCapsule(modifier = Modifier.weight(4f)) {
                PanelLetterCell("Bold", "B", styleState.bold, fontWeight = FontWeight.Bold, onClick = onToggleBold, modifier = Modifier.weight(1f))
                PanelDivider()
                PanelLetterCell(
                    "Italic",
                    "I",
                    styleState.italic,
                    fontStyle = FontStyle.Italic,
                    fontFamily = FontFamily.Serif,
                    onClick = onToggleItalic,
                    modifier = Modifier.weight(1f),
                )
                PanelDivider()
                PanelLetterCell(
                    "Underline",
                    "U",
                    styleState.underline,
                    textDecoration = TextDecoration.Underline,
                    onClick = onToggleUnderline,
                    modifier = Modifier.weight(1f),
                )
                PanelDivider()
                PanelLetterCell(
                    "Strikethrough",
                    "S",
                    styleState.strike,
                    textDecoration = TextDecoration.LineThrough,
                    onClick = onToggleStrike,
                    modifier = Modifier.weight(1f),
                )
            }
            PanelCapsule(modifier = Modifier.weight(2f)) {
                PanelIconCell(
                    label = "Highlight",
                    icon = NotesIcons.Highlighter,
                    selected = styleState.activeHighlightHue != null,
                    onClick = onToggleHighlight,
                    modifier = Modifier.weight(1f),
                )
                PanelDivider()
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { huesExpanded = !huesExpanded },
                ) {
                    HueSwatchButton(
                        hue = activeHue,
                        selected = huesExpanded,
                        dotSize = 14.dp,
                        onClick = { huesExpanded = !huesExpanded },
                    )
                }
            }
        }

        // Expandable 5-hue swatch row
        AnimatedVisibility(
            visible = huesExpanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(FormatMetrics.PanelRowHeight)
                    .clip(RoundedCornerShape(FormatMetrics.PanelRowHeight / 2))
                    .background(colors.foreground.copy(alpha = 0.08f))
                    .padding(horizontal = 12.dp),
            ) {
                for (hue in HighlightHue.entries) {
                    HueSwatchButton(
                        hue = hue,
                        selected = hue == activeHue,
                        dotSize = 18.dp,
                        onClick = {
                            onPickHue(hue)
                            huesExpanded = false
                        },
                    )
                }
            }
        }

        // Row 3: [ Bullet | Dash | Number | Checklist ] + [ Outdent | Indent ] + [ Quote ]
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            PanelCapsule(modifier = Modifier.weight(4f)) {
                for ((i, kind) in LIST_ORDER.withIndex()) {
                    if (i > 0) PanelDivider()
                    PanelIconCell(
                        label = listLabel(kind),
                        icon = listIcon(kind),
                        selected = styleState.listKind == kind,
                        onClick = { onToggleList(kind) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            PanelCapsule(modifier = Modifier.weight(2f)) {
                PanelIconCell("Outdent", NotesIcons.Outdent, false, onClick = onOutdent, modifier = Modifier.weight(1f))
                PanelDivider()
                PanelIconCell("Indent", NotesIcons.Indent, false, onClick = onIndent, modifier = Modifier.weight(1f))
            }
            PanelCapsule(modifier = Modifier.weight(1f)) {
                PanelIconCell("Block quote", NotesIcons.Quote, styleState.quote, onClick = onToggleQuote, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PillSlot(content: @Composable () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.width(FormatMetrics.PillPitch),
    ) {
        content()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PillIconButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = NotesThemeTokens.colors
    val view = LocalView.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(FormatMetrics.PillCircle)
            .clip(CircleShape)
            .background(if (selected) colors.tintFill.copy(alpha = 0.25f) else Color.Transparent)
            .combinedClickable(
                role = Role.Button,
                onClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onClick()
                },
                onLongClick = onLongClick?.let { cb ->
                    {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        cb()
                    }
                },
            )
            .semantics { contentDescription = label },
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.foreground,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun PillLetterButton(
    label: String,
    text: String,
    selected: Boolean,
    fontWeight: FontWeight = FontWeight.Normal,
    fontStyle: FontStyle = FontStyle.Normal,
    fontFamily: FontFamily? = null,
    textDecoration: TextDecoration? = null,
    onClick: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    val view = LocalView.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(FormatMetrics.PillCircle)
            .clip(CircleShape)
            .background(if (selected) colors.tintFill.copy(alpha = 0.25f) else Color.Transparent)
            .clickable(role = Role.Button) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onClick()
            }
            .semantics { contentDescription = label },
    ) {
        Text(
            text = text,
            color = colors.foreground,
            fontSize = 16.sp,
            fontWeight = fontWeight,
            fontStyle = fontStyle,
            fontFamily = fontFamily,
            textDecoration = textDecoration,
        )
    }
}

@Composable
private fun HueSwatchButton(
    hue: HighlightHue,
    selected: Boolean,
    dotSize: androidx.compose.ui.unit.Dp = 16.dp,
    onClick: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    val view = LocalView.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onClick()
            }
            .semantics { contentDescription = "${hue.label} highlight" },
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .size(dotSize + 8.dp)
                    .clip(CircleShape)
                    .border(1.5.dp, colors.foreground, CircleShape),
            )
        }
        Box(
            modifier = Modifier
                .size(dotSize)
                .clip(CircleShape)
                .background(Color(0xFF000000.toInt() or hue.rgb)),
        )
    }
}

@Composable
private fun StylePill(
    label: String,
    fontSize: Int,
    fontWeight: FontWeight,
    fontFamily: FontFamily? = null,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    val view = LocalView.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(FormatMetrics.PanelRowHeight)
            .clip(RoundedCornerShape(FormatMetrics.PanelRowHeight / 2))
            .background(if (selected) colors.tintFill.copy(alpha = 0.34f) else Color.Transparent)
            .clickable(role = Role.Button) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onClick()
            }
            .padding(horizontal = 14.dp),
    ) {
        Text(
            text = label,
            color = colors.foreground,
            fontSize = fontSize.sp,
            fontWeight = fontWeight,
            fontFamily = fontFamily,
        )
    }
}

@Composable
private fun PanelCapsule(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    val colors = NotesThemeTokens.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(FormatMetrics.PanelRowHeight)
            .clip(RoundedCornerShape(FormatMetrics.PanelRowHeight / 2))
            .background(colors.foreground.copy(alpha = 0.09f)),
        content = content,
    )
}

@Composable
private fun PanelDivider() {
    val colors = NotesThemeTokens.colors
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(0.5.dp)
            .background(colors.border.copy(alpha = 0.7f)),
    )
}

@Composable
private fun PanelLetterCell(
    label: String,
    text: String,
    selected: Boolean,
    fontWeight: FontWeight = FontWeight.Normal,
    fontStyle: FontStyle = FontStyle.Normal,
    fontFamily: FontFamily? = null,
    textDecoration: TextDecoration? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NotesThemeTokens.colors
    val view = LocalView.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxHeight()
            .clickable(role = Role.Button) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onClick()
            }
            .semantics { contentDescription = label },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(FormatMetrics.PanelRowHeight - 7.dp)
                .clip(CircleShape)
                .background(if (selected) colors.tintFill.copy(alpha = 0.28f) else Color.Transparent),
        ) {
            Text(
                text = text,
                color = colors.foreground,
                fontSize = 16.sp,
                fontWeight = fontWeight,
                fontStyle = fontStyle,
                fontFamily = fontFamily,
                textDecoration = textDecoration,
            )
        }
    }
}

@Composable
private fun PanelIconCell(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NotesThemeTokens.colors
    val view = LocalView.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxHeight()
            .clickable(role = Role.Button) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onClick()
            }
            .semantics { contentDescription = label },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(FormatMetrics.PanelRowHeight - 7.dp)
                .clip(CircleShape)
                .background(if (selected) colors.tintFill.copy(alpha = 0.28f) else Color.Transparent),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.foreground,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

private fun listIcon(kind: String): ImageVector = when (kind) {
    "ul" -> NotesIcons.BulletedList
    "dash" -> NotesIcons.DashedList
    "ol" -> NotesIcons.NumberedList
    else -> NotesIcons.CircleChecklist
}

private fun listLabel(kind: String): String = when (kind) {
    "ul" -> "Bulleted list"
    "dash" -> "Dashed list"
    "ol" -> "Numbered list"
    else -> "Checklist"
}
