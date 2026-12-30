package com.adawoodjee.notes.poc.ui.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adawoodjee.notes.poc.editor.EditorLinkUtils
import com.adawoodjee.notes.poc.editor.TappedLink
import com.adawoodjee.notes.poc.ui.components.ChromeCircleButton
import com.adawoodjee.notes.poc.ui.components.NotesIcons
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens

/**
 * Compact bottom sheet shown when tapping a link in the note editor.
 * Offers Open, Copy link, and (for editable text links) Edit link and Remove link.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkOptionsSheet(
    link: TappedLink,
    canEdit: Boolean,
    onOpen: (String) -> Unit,
    onCopy: (String) -> Unit,
    onSaveEdit: (newText: String, newUrl: String) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var editing by remember(link) { mutableStateOf(false) }
    var textDraft by remember(link) { mutableStateOf(link.text) }
    var urlDraft by remember(link) { mutableStateOf(link.url) }
    var urlError by remember(link) { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null,
        containerColor = colors.popover,
        contentColor = colors.popoverForeground,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(top = 16.dp, bottom = 28.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = NotesIcons.Link,
                    contentDescription = null,
                    tint = colors.limeTint,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(10.dp))
                Text(
                    text = if (editing) "Edit link" else link.url,
                    fontSize = if (editing) 16.sp else 14.sp,
                    fontWeight = if (editing) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (editing) colors.popoverForeground else colors.mutedForeground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.size(8.dp))
                ChromeCircleButton(
                    label = "Close",
                    icon = NotesIcons.Close,
                    surfaceSize = 34.dp,
                    circleSize = 32.dp,
                    onClick = onDismiss,
                )
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = colors.border.copy(alpha = 0.7f), thickness = 0.5.dp)

            if (editing) {
                Spacer(Modifier.height(14.dp))
                val fieldColors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.limeTint,
                    unfocusedBorderColor = colors.border,
                    focusedTextColor = colors.popoverForeground,
                    unfocusedTextColor = colors.popoverForeground,
                    focusedLabelColor = colors.limeTint,
                    unfocusedLabelColor = colors.mutedForeground,
                    cursorColor = colors.limeTint,
                )
                OutlinedTextField(
                    value = textDraft,
                    onValueChange = { textDraft = it },
                    label = { Text("Text") },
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
                    label = { Text("URL") },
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
                        Text("Cancel", color = colors.mutedForeground)
                    }
                    Spacer(Modifier.size(8.dp))
                    Button(
                        onClick = {
                            val normalized = EditorLinkUtils.normalizeUrl(urlDraft)
                            if (normalized == null) {
                                urlError = "Enter a valid http, https, mailto, or tel link"
                            } else {
                                onSaveEdit(textDraft.trim().ifEmpty { normalized }, normalized)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.limeTint,
                            contentColor = colors.background,
                        ),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Save", fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                Spacer(Modifier.height(6.dp))
                LinkOptionRow(
                    icon = NotesIcons.ExternalLink,
                    label = "Open",
                    tint = colors.popoverForeground,
                    onClick = {
                        val safe = EditorLinkUtils.normalizeUrl(link.url)
                        if (safe != null) onOpen(safe)
                    },
                )
                LinkOptionRow(
                    icon = NotesIcons.Copy,
                    label = "Copy link",
                    tint = colors.popoverForeground,
                    onClick = { onCopy(link.url) },
                )
                if (canEdit && link.segmentId != null) {
                    LinkOptionRow(
                        icon = NotesIcons.Pencil,
                        label = "Edit link",
                        tint = colors.popoverForeground,
                        onClick = { editing = true },
                    )
                    if (link.isExplicitSpan) {
                        HorizontalDivider(
                            color = colors.border.copy(alpha = 0.7f),
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                        LinkOptionRow(
                            icon = NotesIcons.Trash,
                            label = "Remove link",
                            tint = colors.destructive,
                            onClick = onRemove,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkOptionRow(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 13.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(19.dp),
        )
        Text(
            text = label,
            fontSize = 15.sp,
            color = tint,
        )
    }
}
