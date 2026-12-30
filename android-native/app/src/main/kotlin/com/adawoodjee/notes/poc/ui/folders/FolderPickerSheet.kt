package com.adawoodjee.notes.poc.ui.folders

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adawoodjee.notes.core.folder.FOLDER_KIND_SKILLS
import com.adawoodjee.notes.core.folder.FolderItem
import com.adawoodjee.notes.core.folder.SharedFolderState
import com.adawoodjee.notes.poc.ui.components.ChromeCircleButton
import com.adawoodjee.notes.poc.ui.components.NotesIcons
import com.adawoodjee.notes.poc.ui.components.thinVerticalScrollbar
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens

/**
 * Shared "Select a Folder" bottom sheet used by list context card, bulk Move, and editor `•••`.
 * Port of `components/FolderPickerSheet.tsx`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderPickerSheet(
    label: String?,
    noteCount: Int,
    folders: List<FolderItem>,
    currentFolderState: SharedFolderState,
    onDismiss: () -> Unit,
    onSelect: (folderId: String?) -> Unit,
    onCreateFolder: (parentId: String?, name: String) -> Unit,
) {
    val colors = NotesThemeTokens.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val currentId = (currentFolderState as? SharedFolderState.Uniform)?.folderId
    var expandedIds by remember(folders, currentId) {
        val byId = folders.associateBy { it.id }
        val ancestors = mutableSetOf<String>()
        var parent = byId[currentId]?.parentId
        while (parent != null && ancestors.add(parent)) parent = byId[parent]?.parentId
        mutableStateOf<Set<String>>(ancestors)
    }
    val scrollState = rememberLazyListState()
    var namingNewFolder by remember { mutableStateOf(false) }

    val childrenOf = remember(folders) {
        val map = LinkedHashMap<String?, MutableList<FolderItem>>()
        for (folder in folders.sortedWith(compareBy<FolderItem> { it.sortOrder }.thenBy { it.createdAt })) {
            map.getOrPut(folder.parentId) { mutableListOf() }.add(folder)
        }
        map
    }

    val visibleRows = remember(childrenOf, expandedIds) {
        buildList {
            fun visit(parentId: String?, depth: Int) {
                for (folder in childrenOf[parentId].orEmpty()) {
                    add(folder to depth)
                    if (folder.id in expandedIds) visit(folder.id, depth + 1)
                }
            }
            visit(null, 0)
        }
    }
    val allNotesDisabled = currentFolderState is SharedFolderState.Uniform && currentFolderState.folderId == null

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
                .heightIn(max = 620.dp)
                .padding(horizontal = 18.dp)
                .padding(top = 16.dp, bottom = 28.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                ChromeCircleButton(
                    label = "Cancel",
                    icon = NotesIcons.Close,
                    surfaceSize = 34.dp,
                    circleSize = 32.dp,
                    onClick = onDismiss,
                )
                Text(
                    text = "Select a Folder",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.popoverForeground,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.size(44.dp))
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 10.dp),
            ) {
                if (!label.isNullOrBlank()) {
                    Text(
                        text = label,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.foreground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "$noteCount ${if (noteCount == 1) "Note" else "Notes"}",
                    fontSize = 13.sp,
                    color = colors.mutedForeground,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.card)
                    .border(0.5.dp, colors.border, RoundedCornerShape(14.dp)),
            ) {
                LazyColumn(
                    state = scrollState,
                    modifier = Modifier.weight(1f, fill = false)
                        .thinVerticalScrollbar(
                            scrollState, colors.foreground.copy(alpha = 0.35f),
                            reduceMotion = NotesThemeTokens.reduceMotion,
                        ),
                ) {
                    item(key = "all") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .alpha(if (allNotesDisabled) 0.45f else 1f)
                                .clickable(enabled = !allNotesDisabled) {
                                    onSelect(null)
                                    onDismiss()
                                }
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                        ) {
                            Icon(
                                imageVector = NotesIcons.Folder,
                                contentDescription = null,
                                tint = colors.mutedForeground,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "All Notes",
                                fontSize = 15.sp,
                                color = if (allNotesDisabled) colors.mutedForeground else colors.foreground,
                                modifier = Modifier.weight(1f),
                            )
                            if (allNotesDisabled) {
                                Icon(NotesIcons.Check, "Current folder", tint = colors.tint, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    items(visibleRows, key = { "folder:${it.first.id}" }) { (folder, depth) ->
                        val hasChildren = childrenOf[folder.id]?.isNotEmpty() == true
                        val isExpanded = folder.id in expandedIds
                        val isCurrentUniform =
                            currentFolderState is SharedFolderState.Uniform && currentFolderState.folderId == folder.id
                        val isDisabled = isCurrentUniform || folder.kind == FOLDER_KIND_SKILLS || folder.decryptFailed

                        HorizontalDivider(
                            color = colors.border.copy(alpha = 0.6f),
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(start = (16 + depth.coerceAtMost(8) * 18).dp),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !isDisabled) {
                                    onSelect(folder.id)
                                    onDismiss()
                                }
                                .padding(
                                    start = (8 + depth.coerceAtMost(8) * 18).dp,
                                    end = 14.dp,
                                    top = 10.dp,
                                    bottom = 10.dp,
                                ),
                        ) {
                            if (hasChildren) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable {
                                            expandedIds = if (isExpanded) {
                                                expandedIds - folder.id
                                            } else {
                                                expandedIds + folder.id
                                            }
                                        },
                                ) {
                                    Icon(
                                        imageVector = if (isExpanded) NotesIcons.ChevronDown else NotesIcons.ChevronRight,
                                        contentDescription = if (isExpanded) "Collapse" else "Expand",
                                        tint = colors.mutedForeground,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            } else {
                                Spacer(modifier = Modifier.width(26.dp))
                            }
                            Icon(
                                imageVector = when {
                                    folder.decryptFailed -> NotesIcons.Lock
                                    folder.kind == FOLDER_KIND_SKILLS -> NotesIcons.Scroll
                                    else -> NotesIcons.Folder
                                },
                                contentDescription = null,
                                tint = if (folder.decryptFailed) colors.destructive else colors.mutedForeground,
                                modifier = Modifier
                                    .size(18.dp)
                                    .alpha(if (isDisabled) 0.5f else 1f),
                            )
                            Text(
                                text = if (folder.decryptFailed) "Locked folder" else folder.name,
                                fontSize = 15.sp,
                                color = if (isDisabled) colors.mutedForeground else colors.foreground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .alpha(if (isDisabled) 0.55f else 1f),
                            )
                            if (isCurrentUniform) {
                                Icon(NotesIcons.Check, "Current folder", tint = colors.tint, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                HorizontalDivider(
                    color = colors.border.copy(alpha = 0.6f),
                    thickness = 0.5.dp,
                    modifier = Modifier.padding(start = 16.dp),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { namingNewFolder = true }
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                ) {
                    Icon(
                        imageVector = NotesIcons.FolderPlus,
                        contentDescription = null,
                        tint = colors.tint,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "New Folder",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.tint,
                    )
                }
            }
        }
    }

    if (namingNewFolder) {
        FolderNameDialog(
            title = "New Folder",
            initialName = "",
            confirmLabel = "Save",
            onCancel = { namingNewFolder = false },
            onConfirm = { name ->
                onCreateFolder(null, name)
                namingNewFolder = false
            },
        )
    }
}

@Composable
internal fun FolderNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    subtitle: String? = null,
    onCancel: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val colors = NotesThemeTokens.colors
    var value by remember { mutableStateOf(initialName) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCancel,
            )
            .imePadding()
            .padding(horizontal = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 340.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(colors.popover)
                .border(0.5.dp, colors.border, RoundedCornerShape(18.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(22.dp),
        ) {
            Text(
                text = title,
                color = colors.popoverForeground,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    color = colors.mutedForeground,
                    fontSize = 13.sp,
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.secondary)
                    .border(0.75.dp, colors.border, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 11.dp),
            ) {
                if (value.isEmpty()) {
                    Text("Name", color = colors.mutedForeground, fontSize = 15.sp)
                }
                BasicTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    textStyle = TextStyle(color = colors.foreground, fontSize = 15.sp),
                    cursorBrush = SolidColor(colors.tint),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            val trimmed = value.trim()
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.secondary)
                        .border(0.5.dp, colors.border, RoundedCornerShape(999.dp))
                        .clickable(onClick = onCancel)
                        .padding(vertical = 10.dp),
                ) {
                    Text("Cancel", color = colors.foreground, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .alpha(if (trimmed.isNotEmpty()) 1f else 0.5f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.tintButton)
                        .clickable(enabled = trimmed.isNotEmpty()) { onConfirm(trimmed) }
                        .padding(vertical = 10.dp),
                ) {
                    Text(confirmLabel, color = colors.onAccent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
