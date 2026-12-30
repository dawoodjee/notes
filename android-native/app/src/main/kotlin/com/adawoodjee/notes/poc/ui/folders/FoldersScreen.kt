package com.adawoodjee.notes.poc.ui.folders

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adawoodjee.notes.core.folder.FOLDER_KIND_SKILLS
import com.adawoodjee.notes.core.folder.FOLDER_KIND_USER
import com.adawoodjee.notes.core.folder.FolderItem
import com.adawoodjee.notes.core.folder.FolderNode
import com.adawoodjee.notes.core.folder.FolderSelection
import com.adawoodjee.notes.core.folder.FolderTree
import com.adawoodjee.notes.core.folder.MAX_FOLDER_DEPTH
import com.adawoodjee.notes.poc.ui.components.ChromeCircleButton
import com.adawoodjee.notes.poc.ui.components.ChromeMetrics
import com.adawoodjee.notes.poc.ui.components.NotesIcons
import com.adawoodjee.notes.poc.ui.list.AvatarHeaderButton
import com.adawoodjee.notes.poc.ui.list.ListPopoverMenu
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens

private sealed interface FolderDialogState {
    data class Create(val parentId: String?, val parentLabel: String?) : FolderDialogState
    data class Rename(val folder: FolderItem) : FolderDialogState
    data class ConfirmDelete(val node: FolderNode, val subtreeNoteCount: Int, val subfolderCount: Int) : FolderDialogState
}

/**
 * Full Folders screen mirroring OG `components/FolderSidebar.tsx`.
 * Order: `All Notes` -> nested user folders / `Skills` -> `Recently Deleted`.
 */
@Composable
fun FoldersScreen(
    folderTree: List<FolderNode>,
    scrollState: ScrollState,
    expandedIds: Set<String>,
    onExpandedIdsChange: (Set<String>) -> Unit,
    allNotesCount: Int,
    trashCount: Int,
    currentSelection: FolderSelection,
    sessionEmail: String?,
    initials: String,
    displayName: String,
    showSyncIssueLed: Boolean,
    onSelectFolder: (FolderSelection) -> Unit,
    onCreateFolder: (parentId: String?, name: String) -> Unit,
    onRenameFolder: (folderId: String, name: String) -> Unit,
    onToggleIncludeInNotes: (folderId: String) -> Unit,
    onToggleGroupByDate: (folderId: String) -> Unit,
    onReorderTopLevelFolder: (folderId: String, direction: Int) -> Unit,
    onDeleteFolder: (folderId: String) -> Unit,
    onOpenSync: (expandIssues: Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NotesThemeTokens.colors
    var menuOpen by remember { mutableStateOf(false) }
    var contextNode by remember { mutableStateOf<FolderNode?>(null) }
    var dialogState by remember { mutableStateOf<FolderDialogState?>(null) }

    BackHandler(enabled = contextNode != null || dialogState != null) {
        when {
            contextNode != null -> contextNode = null
            dialogState != null -> dialogState = null
        }
    }

    val isSignedIn = !sessionEmail.isNullOrBlank()

    // Count top-level siblings for Move Up / Move Down availability
    val topLevelIds = remember(folderTree) { folderTree.map { it.folder.id } }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.secondary)
            .statusBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(top = 10.dp, bottom = 32.dp),
        ) {
            // Top bar: + FolderPlus & 3B Avatar (+ L1 LED)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth(),
            ) {
                ChromeCircleButton(
                    label = "New Folder",
                    icon = NotesIcons.FolderPlus,
                    onClick = { dialogState = FolderDialogState.Create(parentId = null, parentLabel = null) },
                )
                Spacer(modifier = Modifier.width(ChromeMetrics.GroupGap - 6.dp))
                Box {
                    AvatarHeaderButton(
                        isSignedIn = isSignedIn,
                        initials = initials,
                        showIssueLed = showSyncIssueLed,
                        onClick = { menuOpen = true },
                    )
                    ListPopoverMenu(
                        expanded = menuOpen,
                        isSignedIn = isSignedIn,
                        initials = initials,
                        displayName = displayName,
                        showIssueLed = showSyncIssueLed,
                        showSelectRow = false,
                        onDismiss = { menuOpen = false },
                        onSync = {
                            menuOpen = false
                            onOpenSync(showSyncIssueLed)
                        },
                        onSelect = {},
                        onSettings = {
                            menuOpen = false
                            onOpenSettings()
                        },
                        onAbout = {
                            menuOpen = false
                            onOpenAbout()
                        },
                    )
                }
            }

            Text(
                text = "Folders",
                color = colors.foreground,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 14.dp),
            )

            // Grouped card: All Notes -> Folder tree -> Recently Deleted
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.card)
                    .border(0.5.dp, colors.border, RoundedCornerShape(14.dp)),
            ) {
                FolderNavRow(
                    label = "All Notes",
                    icon = NotesIcons.Folder,
                    iconTint = colors.tint,
                    count = allNotesCount,
                    selected = currentSelection == FolderSelection.AllNotes,
                    depth = 0,
                    hasChildren = false,
                    isExpanded = false,
                    onToggleExpand = null,
                    onClick = { onSelectFolder(FolderSelection.AllNotes) },
                    onLongClick = null,
                )

                // Flatten visible tree branches preserving expansion state
                fun flatten(nodes: List<FolderNode>, depth: Int): List<Pair<FolderNode, Int>> {
                    val out = mutableListOf<Pair<FolderNode, Int>>()
                    for (node in nodes) {
                        out.add(node to depth)
                        if (node.folder.id in expandedIds) {
                            out.addAll(flatten(node.children, depth + 1))
                        }
                    }
                    return out
                }
                val visibleNodes = remember(folderTree, expandedIds) { flatten(folderTree, 0) }
                for ((node, depth) in visibleNodes) {
                    val folder = node.folder
                    val hasChildren = node.children.isNotEmpty()
                    val isExpanded = folder.id in expandedIds
                    HorizontalDivider(
                        color = colors.border.copy(alpha = 0.6f),
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(start = (46 + depth * 18).dp),
                    )
                    FolderNavRow(
                        label = if (folder.decryptFailed) "Locked folder" else folder.name,
                        icon = when {
                            folder.decryptFailed -> NotesIcons.Lock
                            folder.kind == FOLDER_KIND_SKILLS -> NotesIcons.Scroll
                            else -> NotesIcons.Folder
                        },
                        iconTint = if (folder.decryptFailed) colors.destructive else colors.tint,
                        count = node.noteCount,
                        selected = currentSelection is FolderSelection.Folder && currentSelection.id == folder.id,
                        depth = depth,
                        hasChildren = hasChildren,
                        isExpanded = isExpanded,
                        mutedBadge = !folder.includeInNotes,
                        onToggleExpand = if (hasChildren) {
                            {
                                onExpandedIdsChange(if (isExpanded) expandedIds - folder.id else expandedIds + folder.id)
                            }
                        } else {
                            null
                        },
                        onClick = { onSelectFolder(FolderSelection.Folder(folder.id)) },
                        onLongClick = { contextNode = node },
                    )
                }

                HorizontalDivider(
                    color = colors.border.copy(alpha = 0.6f),
                    thickness = 0.5.dp,
                    modifier = Modifier.padding(start = 46.dp),
                )
                FolderNavRow(
                    label = "Recently Deleted",
                    icon = NotesIcons.Trash,
                    iconTint = colors.mutedForeground,
                    count = trashCount,
                    selected = currentSelection == FolderSelection.RecentlyDeleted,
                    depth = 0,
                    hasChildren = false,
                    isExpanded = false,
                    onToggleExpand = null,
                    onClick = { onSelectFolder(FolderSelection.RecentlyDeleted) },
                    onLongClick = null,
                )
            }
        }

        // Long-press folder context card
        contextNode?.let { node ->
            val topIndex = topLevelIds.indexOf(node.folder.id)
            FolderContextCardOverlay(
                node = node,
                canMoveUp = topIndex > 0,
                canMoveDown = topIndex >= 0 && topIndex < topLevelIds.lastIndex,
                onDismiss = { contextNode = null },
                onToggleInclude = {
                    contextNode = null
                    onToggleIncludeInNotes(node.folder.id)
                },
                onRename = {
                    contextNode = null
                    dialogState = FolderDialogState.Rename(node.folder)
                },
                onNewSubfolder = {
                    contextNode = null
                    dialogState = FolderDialogState.Create(parentId = node.folder.id, parentLabel = node.folder.name)
                },
                onToggleGroupByDate = {
                    contextNode = null
                    onToggleGroupByDate(node.folder.id)
                },
                onMoveUp = {
                    contextNode = null
                    onReorderTopLevelFolder(node.folder.id, -1)
                },
                onMoveDown = {
                    contextNode = null
                    onReorderTopLevelFolder(node.folder.id, 1)
                },
                onDelete = {
                    contextNode = null
                    val subtreeCount = FolderTree.collectSubtreeIds(folderTree, node.folder.id).size - 1
                    fun countNotes(n: FolderNode): Int = n.noteCount + n.children.sumOf(::countNotes)
                    dialogState = FolderDialogState.ConfirmDelete(
                        node = node,
                        subtreeNoteCount = countNotes(node),
                        subfolderCount = subtreeCount.coerceAtLeast(0),
                    )
                },
            )
        }

        // Create / Rename / Confirm Delete dialogs
        when (val dlg = dialogState) {
            is FolderDialogState.Create -> {
                FolderNameDialog(
                    title = "New Folder",
                    subtitle = dlg.parentLabel?.let { "Inside $it" },
                    initialName = "",
                    confirmLabel = "Save",
                    onCancel = { dialogState = null },
                    onConfirm = { name ->
                        onCreateFolder(dlg.parentId, name)
                        dlg.parentId?.let { onExpandedIdsChange(expandedIds + it) }
                        dialogState = null
                    },
                )
            }
            is FolderDialogState.Rename -> {
                FolderNameDialog(
                    title = "Rename Folder",
                    initialName = dlg.folder.name,
                    confirmLabel = "Save",
                    onCancel = { dialogState = null },
                    onConfirm = { name ->
                        onRenameFolder(dlg.folder.id, name)
                        dialogState = null
                    },
                )
            }
            is FolderDialogState.ConfirmDelete -> {
                ConfirmDeleteFolderOverlay(
                    folderName = dlg.node.folder.name,
                    noteCount = dlg.subtreeNoteCount,
                    subfolderCount = dlg.subfolderCount,
                    onCancel = { dialogState = null },
                    onConfirm = {
                        onDeleteFolder(dlg.node.folder.id)
                        dialogState = null
                    },
                )
            }
            null -> Unit
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderNavRow(
    label: String,
    icon: ImageVector,
    iconTint: Color,
    count: Int,
    selected: Boolean,
    depth: Int,
    hasChildren: Boolean,
    isExpanded: Boolean,
    mutedBadge: Boolean = false,
    onToggleExpand: (() -> Unit)?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    val colors = NotesThemeTokens.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) colors.foreground.copy(alpha = 0.06f) else Color.Transparent)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(
                start = (14 + depth * 18).dp,
                end = 14.dp,
                top = 13.dp,
                bottom = 13.dp,
            ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            color = colors.foreground,
            fontSize = 16.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (mutedBadge) {
            Icon(
                imageVector = NotesIcons.EyeOff,
                contentDescription = "Excluded from All Notes",
                tint = colors.mutedForeground.copy(alpha = 0.7f),
                modifier = Modifier
                    .padding(end = 6.dp)
                    .size(14.dp),
            )
        }
        Text(
            text = "$count",
            color = colors.mutedForeground,
            fontSize = 15.sp,
        )
        Spacer(modifier = Modifier.width(6.dp))
        if (hasChildren && onToggleExpand != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onToggleExpand),
            ) {
                Icon(
                    imageVector = if (isExpanded) NotesIcons.ChevronDown else NotesIcons.ChevronRight,
                    contentDescription = if (isExpanded) "Collapse" else "Expand",
                    tint = colors.mutedForeground,
                    modifier = Modifier.size(16.dp),
                )
            }
        } else {
            Icon(
                imageVector = NotesIcons.ChevronRight,
                contentDescription = null,
                tint = colors.mutedForeground.copy(alpha = 0.55f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun FolderContextCardOverlay(
    node: FolderNode,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onDismiss: () -> Unit,
    onToggleInclude: () -> Unit,
    onRename: () -> Unit,
    onNewSubfolder: () -> Unit,
    onToggleGroupByDate: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    val folder = node.folder
    val isUserFolder = folder.kind == FOLDER_KIND_USER
    val canNest = folder.depth < MAX_FOLDER_DEPTH

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.40f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .padding(horizontal = 36.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 276.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.popover)
                .border(0.5.dp, colors.border, RoundedCornerShape(16.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            FolderContextMenuRow(
                label = if (folder.includeInNotes) "Include in Notes" else "Excluded from Notes",
                icon = if (folder.includeInNotes) NotesIcons.Eye else NotesIcons.EyeOff,
                onClick = onToggleInclude,
            )
            if (isUserFolder && !folder.decryptFailed) {
                FolderContextMenuRow(label = "Rename", icon = NotesIcons.Pencil, onClick = onRename)
            }
            HorizontalDivider(color = colors.border.copy(alpha = 0.7f), thickness = 0.5.dp)
            FolderContextMenuRow(
                label = if (canNest) "New Folder" else "New Folder (max 5 levels)",
                icon = NotesIcons.FolderPlus,
                enabled = canNest,
                onClick = onNewSubfolder,
            )
            FolderContextMenuRow(
                label = "Group By Date",
                icon = NotesIcons.Calendar,
                trailing = if (folder.groupByDate) {
                    {
                        Icon(
                            imageVector = NotesIcons.Check,
                            contentDescription = "Enabled",
                            tint = colors.tint,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                } else {
                    null
                },
                onClick = onToggleGroupByDate,
            )
            if (canMoveUp || canMoveDown) {
                HorizontalDivider(color = colors.border.copy(alpha = 0.7f), thickness = 0.5.dp)
                if (canMoveUp) {
                    FolderContextMenuRow(label = "Move Up", icon = NotesIcons.ArrowUp, onClick = onMoveUp)
                }
                if (canMoveDown) {
                    FolderContextMenuRow(label = "Move Down", icon = NotesIcons.ArrowDown, onClick = onMoveDown)
                }
            }
            if (isUserFolder) {
                HorizontalDivider(color = colors.border.copy(alpha = 0.7f), thickness = 0.5.dp)
                FolderContextMenuRow(
                    label = "Delete",
                    icon = NotesIcons.Trash,
                    tint = colors.destructive,
                    onClick = onDelete,
                )
            }
        }
    }
}

@Composable
private fun FolderContextMenuRow(
    label: String,
    icon: ImageVector,
    enabled: Boolean = true,
    tint: Color? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    val textColor = when {
        !enabled -> colors.mutedForeground.copy(alpha = 0.5f)
        tint != null -> tint
        else -> colors.popoverForeground
    }
    val iconColor = when {
        !enabled -> colors.mutedForeground.copy(alpha = 0.5f)
        tint != null -> tint
        else -> colors.mutedForeground
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(18.dp))
        Text(text = label, color = textColor, fontSize = 15.sp, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
private fun ConfirmDeleteFolderOverlay(
    folderName: String,
    noteCount: Int,
    subfolderCount: Int,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    val detail = buildString {
        append("“$folderName” will be removed")
        if (subfolderCount > 0) {
            append(" along with $subfolderCount ${if (subfolderCount == 1) "subfolder" else "subfolders"}")
        }
        if (noteCount > 0) {
            append(". $noteCount ${if (noteCount == 1) "note moves" else "notes move"} to Recently Deleted.")
        } else {
            append(".")
        }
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
                text = "Delete Folder?",
                color = colors.popoverForeground,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = detail,
                color = colors.mutedForeground,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
            )
            Spacer(modifier = Modifier.height(18.dp))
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
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.destructive)
                        .clickable(onClick = onConfirm)
                        .padding(vertical = 10.dp),
                ) {
                    Text("Delete", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
