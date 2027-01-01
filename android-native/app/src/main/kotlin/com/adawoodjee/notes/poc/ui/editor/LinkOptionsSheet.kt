package com.adawoodjee.notes.poc.ui.editor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adawoodjee.notes.poc.R
import com.adawoodjee.notes.poc.editor.EditorLinkUtils
import com.adawoodjee.notes.poc.editor.TappedLink
import com.adawoodjee.notes.poc.ui.components.NotesIcons
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens

@Composable
fun LinkOptionsSheet(
    link: TappedLink,
    canEdit: Boolean,
    onOpen: (String) -> Unit,
    onCycle: () -> Unit,
    onCopy: (String) -> Unit,
    onSaveEdit: (newText: String, newUrl: String) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
    onRetry: (TappedLink) -> Unit = {},
) {
    val colors = NotesThemeTokens.colors
    var more by remember(link) { mutableStateOf(false) }
    var editing by remember(link) { mutableStateOf(false) }
    var textDraft by remember(link) { mutableStateOf(link.text) }
    var urlDraft by remember(link) { mutableStateOf(link.url) }
    var urlError by remember(link) { mutableStateOf<String?>(null) }
    val invalid = stringResource(R.string.link_invalid)

    LinkPrompt(onDismiss) {
        if (editing) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(14.dp)) {
                val fieldColors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.foreground,
                    unfocusedBorderColor = colors.border,
                    focusedTextColor = colors.foreground,
                    unfocusedTextColor = colors.foreground,
                    focusedLabelColor = colors.foreground,
                    unfocusedLabelColor = colors.mutedForeground,
                    cursorColor = colors.foreground,
                )
                OutlinedTextField(
                    value = textDraft,
                    onValueChange = { textDraft = it },
                    label = { Text(stringResource(R.string.link_label)) },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = urlDraft,
                    onValueChange = {
                        urlDraft = it
                        urlError = null
                    },
                    label = { Text(stringResource(R.string.link_address)) },
                    singleLine = true,
                    isError = urlError != null,
                    supportingText = urlError?.let { err ->
                        { Text(err, color = colors.destructive, fontSize = 12.sp) }
                    },
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    TextButton(onClick = { editing = false }) {
                        Text(stringResource(android.R.string.cancel), color = colors.mutedForeground)
                    }
                    Spacer(Modifier.size(8.dp))
                    Button(
                        onClick = {
                            val normalized = EditorLinkUtils.normalizeUrl(urlDraft)
                            if (normalized == null) {
                                urlError = invalid
                            } else {
                                onSaveEdit(textDraft.trim().ifEmpty { normalized }, normalized)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.foreground,
                            contentColor = colors.background,
                        ),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(stringResource(R.string.link_save), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else {
            Row(Modifier.heightIn(min = FormatMetrics.PillHeight).padding(horizontal = 5.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (more) {
                    IconButton(onClick = { more = false }) {
                        Icon(NotesIcons.ChevronLeft, stringResource(R.string.link_close), Modifier.size(19.dp))
                    }
                    if (com.adawoodjee.notes.poc.editor.LinkPreviews.cached(link.url)?.image == null) {
                        TextButton(onClick = { onRetry(link); more = false }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.link_retry), color = colors.foreground)
                        }
                    }
                    TextButton(onClick = { editing = true }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.link_edit), color = colors.foreground)
                    }
                    if (link.isExplicitSpan) {
                        VerticalDivider(Modifier.height(22.dp), color = colors.border)
                        TextButton(onClick = onRemove, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.link_remove), color = colors.destructive)
                        }
                    }
                } else {
                    val safe = EditorLinkUtils.normalizeUrl(link.url)
                    var opened by remember(link) { mutableStateOf(false) }
                    Row(Modifier.weight(1f).heightIn(min = 48.dp)
                        .clickable(enabled = safe != null, onClickLabel = stringResource(R.string.link_open)) {
                            if (safe != null && !opened) {
                                opened = true
                                onOpen(safe)
                            }
                        }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(EditorLinkUtils.host(link.url), Modifier.weight(1f, fill = false), maxLines = 1,
                            overflow = TextOverflow.Ellipsis, color = colors.mutedForeground, fontSize = 14.sp)
                        if (safe != null) {
                            Icon(NotesIcons.ExternalLink, null, Modifier.size(16.dp), tint = colors.mutedForeground)
                        }
                    }
                    VerticalDivider(Modifier.height(22.dp), color = colors.border)
                    if (canEdit && link.segmentId != null) {
                        val style = stringResource(link.layout.label)
                        val description = stringResource(R.string.link_cycle, style)
                        TextButton(onClick = onCycle, modifier = Modifier.widthIn(max = 104.dp).semantics {
                            contentDescription = description
                        }) { Text(style, color = colors.foreground, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    IconButton(onClick = { onCopy(link.url) }) {
                        Icon(NotesIcons.Copy, stringResource(R.string.link_copy), Modifier.size(19.dp))
                    }
                    if (canEdit && link.segmentId != null) {
                        IconButton(onClick = { more = true }) {
                            Icon(NotesIcons.MoreHorizontal, stringResource(R.string.link_more), Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}

// Share the editor window and its already-consumed system bars. A second Android
// window can lose the IME inset while the keyboard is moving on Samsung devices.
@Composable
private fun LinkPrompt(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val colors = NotesThemeTokens.colors
    val title = stringResource(R.string.link_more)
    BackHandler(onBack = onDismiss)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .12f)).clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onDismiss,
        ))
        Surface(
            modifier = Modifier.imePadding()
                .padding(horizontal = FormatMetrics.PillSide, vertical = FormatMetrics.PillAboveKeyboard)
                .widthIn(max = 480.dp).fillMaxWidth().semantics { paneTitle = title },
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, colors.border),
            color = colors.background,
            contentColor = colors.foreground,
            content = content,
        )
    }
}
