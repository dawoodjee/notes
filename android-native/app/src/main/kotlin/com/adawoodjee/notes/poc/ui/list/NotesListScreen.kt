package com.adawoodjee.notes.poc.ui.list

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adawoodjee.notes.core.folder.FolderItem
import com.adawoodjee.notes.core.folder.FolderSelection
import com.adawoodjee.notes.core.folder.FolderTree
import com.adawoodjee.notes.data.db.NoteListItem
import com.adawoodjee.notes.poc.BuildConfig
import com.adawoodjee.notes.poc.ui.components.ChromeBottomScrim
import com.adawoodjee.notes.poc.ui.components.ChromeButtonVariant
import com.adawoodjee.notes.poc.ui.components.NotesTitle
import com.adawoodjee.notes.poc.ui.components.NotesTopBar
import com.adawoodjee.notes.poc.ui.components.ChromeCircleButton
import com.adawoodjee.notes.poc.ui.components.ChromeMetrics
import com.adawoodjee.notes.poc.ui.components.EmptySmileWatermark
import com.adawoodjee.notes.poc.ui.components.NotesIcons
import com.adawoodjee.notes.poc.ui.components.thinVerticalScrollbar
import com.adawoodjee.notes.poc.ui.folders.FolderPickerSheet
import com.adawoodjee.notes.poc.ui.getInitials
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens
import kotlin.math.roundToInt

private val BOTTOM_CONTROL_HEIGHT = 44.dp
private val SWIPE_PIN_THRESHOLD = 72.dp
private val SWIPE_ACTION_WIDTH = 72.dp
private val SWIPE_LEFT_OPEN_WIDTH = SWIPE_ACTION_WIDTH * 3
internal val ISSUE_LED_AMBER = Color(0xFFE5A93B)

@Composable
fun NotesListScreen(
    notes: List<NoteListItem>,
    preparedSections: List<NoteGroupSection>?,
    loading: Boolean = false,
    listState: LazyListState = rememberLazyListState(),
    folderTitle: String,
    selection: FolderSelection,
    folders: List<FolderItem>,
    groupByDate: Boolean,
    searchQuery: String,
    sessionEmail: String?,
    profileFullName: String? = null,
    profileUsername: String? = null,
    showSyncIssueLed: Boolean,
    onOpenFolders: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onOpenNote: (String) -> Unit,
    onCreateNote: () -> Unit,
    onTogglePin: (String) -> Unit,
    onShareNote: (String) -> Unit,
    onDuplicateNote: (String) -> Unit,
    onMoveNotes: (noteIds: List<String>, folderId: String?) -> Unit,
    onCreateFolder: (parentId: String?, name: String) -> Unit,
    onTrashNote: (String) -> Unit,
    onTrashNotes: (List<String>) -> Unit,
    onOpenSync: (expandIssues: Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    showMidnightHeaderIcon: Boolean = false,
    isMidnightActive: Boolean = false,
    onToggleMidnight: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = NotesThemeTokens.colors
    val reduceMotion = NotesThemeTokens.reduceMotion
    val focus = LocalFocusManager.current
    val isSearching = searchQuery.isNotBlank()
    val sections = preparedSections ?: remember(notes, groupByDate, isSearching) {
        groupNoteListItems(notes, groupByDate = groupByDate && !isSearching)
    }
    val folderNameById = remember(folders) {
        folders.associate { it.id to if (it.decryptFailed) "Locked folder" else it.name }
    }
    val showFolderLine = selection == FolderSelection.AllNotes || isSearching
    val showEmptySmile = !loading && sections.isEmpty() && !isSearching
    val screenBackground = if (showEmptySmile) colors.background else colors.secondary

    var openSwipeNoteId by remember(selection, searchQuery) { mutableStateOf<String?>(null) }
    LaunchedEffect(listState, selection, searchQuery) {
        snapshotFlow { listState.isScrollInProgress }.collect { if (it) openSwipeNoteId = null }
    }
    var menuOpen by remember { mutableStateOf(false) }
    var isSelectMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var deleteTargets by remember { mutableStateOf<List<String>>(emptyList()) }
    var contextTarget by remember { mutableStateOf<NoteListItem?>(null) }
    var moveTargetIds by remember { mutableStateOf<List<String>>(emptyList()) }

    val isSignedIn = !sessionEmail.isNullOrBlank()
    val initials = remember(profileFullName, profileUsername, sessionEmail) {
        if (isSignedIn) getInitials(profileFullName, profileUsername, sessionEmail) else ""
    }
    val displayName = remember(profileFullName, sessionEmail) {
        profileFullName?.takeIf { it.isNotBlank() }
            ?: sessionEmail?.substringBefore('@')?.takeIf { it.isNotBlank() }
            ?: sessionEmail.orEmpty()
    }

    val exitSelectMode = {
        isSelectMode = false
        selectedIds = emptySet()
    }

    val toggleChecked: (String) -> Unit = { id ->
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    BackHandler(enabled = isSearching || openSwipeNoteId != null) {
        if (openSwipeNoteId != null) openSwipeNoteId = null else {
            focus.clearFocus()
            onSearchQueryChange("")
        }
    }
    BackHandler(enabled = contextTarget != null || moveTargetIds.isNotEmpty() || isSelectMode) {
        when {
            contextTarget != null -> contextTarget = null
            moveTargetIds.isNotEmpty() -> moveTargetIds = emptyList()
            isSelectMode -> exitSelectMode()
        }
    }

    val headerTitle = when {
        isSelectMode -> "${selectedIds.size} Selected"
        isSearching -> "Search"
        else -> folderTitle
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(screenBackground)
            .statusBarsPadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            NotesTopBar {
                if (isSelectMode) {
                    Spacer(modifier = Modifier.size(ChromeMetrics.TouchTarget))
                } else {
                    ChromeCircleButton(
                        label = "Back to folders",
                        icon = NotesIcons.ChevronLeft,
                        onClick = {
                            openSwipeNoteId = null
                            onOpenFolders()
                        },
                    )
                }

                if (isSelectMode) {
                    ChromeCircleButton(
                        label = "Done",
                        icon = NotesIcons.Check,
                        variant = ChromeButtonVariant.ACCENT,
                        onClick = exitSelectMode,
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (showMidnightHeaderIcon) {
                            ChromeCircleButton(
                                label = if (isMidnightActive) "Exit Midnight mode" else "Switch to Midnight mode",
                                icon = NotesIcons.Moon,
                                variant = if (isMidnightActive) ChromeButtonVariant.ACCENT else ChromeButtonVariant.PLAIN,
                                onClick = {
                                    openSwipeNoteId = null
                                    onToggleMidnight()
                                },
                            )
                        }
                        Box {
                            AvatarHeaderButton(
                                isSignedIn = isSignedIn,
                                initials = initials,
                                showIssueLed = showSyncIssueLed,
                                onClick = {
                                    openSwipeNoteId = null
                                    menuOpen = true
                                },
                            )

                            ListPopoverMenu(
                                expanded = menuOpen,
                                showSelectRow = notes.isNotEmpty(),
                                isSignedIn = isSignedIn,
                                initials = initials,
                                displayName = displayName,
                                showIssueLed = showSyncIssueLed,
                                onDismiss = { menuOpen = false },
                                onSync = {
                                    menuOpen = false
                                    onOpenSync(showSyncIssueLed)
                                },
                                onSelect = {
                                    menuOpen = false
                                    openSwipeNoteId = null
                                    focus.clearFocus()
                                    isSelectMode = true
                                },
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
                }
            }

            NotesTitle(headerTitle, notes.size.takeUnless { isSelectMode || loading })

            // List content
            if (loading) {
                EmptySmileWatermark(loading = true)
            } else if (sections.isEmpty()) {
                if (isSearching) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 32.dp, end = 32.dp, bottom = 96.dp),
                    ) {
                        Text(
                            text = "No results",
                            color = colors.mutedForeground,
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                        )
                    }
                } else {
                    EmptySmileWatermark(bottomOffset = 120.dp)
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                        .imePadding()
                        .thinVerticalScrollbar(
                            state = listState,
                            color = colors.foreground.copy(alpha = 0.35f),
                            topPadding = 6.dp,
                            bottomPadding = 92.dp,
                            reduceMotion = reduceMotion,
                        ),
                ) {
                    for (section in sections) {
                        if (section.header.isNotEmpty()) {
                            item(key = "header:${section.header}", contentType = "header") {
                                Text(
                                    text = section.header,
                                    color = colors.foreground,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.2).sp,
                                    modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 7.dp),
                                )
                            }
                        } else {
                            item(key = "spacer:${section.items.firstOrNull()?.id.orEmpty()}", contentType = "spacer") {
                                Spacer(modifier = Modifier.height(6.dp))
                            }
                        }
                        itemsIndexed(
                            items = section.items,
                            key = { _, item -> item.id },
                            contentType = { _, _ -> "note" },
                        ) { index, item ->
                            val isFirst = index == 0
                            val isLast = index == section.items.lastIndex
                            SwipeableNoteCardRow(
                                item = item,
                                folderName = if (showFolderLine && item.folderId != null) {
                                    folderNameById[item.folderId]
                                } else {
                                    null
                                },
                                isFirst = isFirst,
                                isLast = isLast,
                                isSelectMode = isSelectMode,
                                isChecked = item.id in selectedIds,
                                isLeftRevealed = !isSelectMode && openSwipeNoteId == item.id,
                                onSetLeftRevealed = { reveal ->
                                    openSwipeNoteId = if (reveal) {
                                        item.id
                                    } else if (openSwipeNoteId == item.id) {
                                        null
                                    } else {
                                        openSwipeNoteId
                                    }
                                },
                                onOpen = {
                                    if (isSelectMode) {
                                        toggleChecked(item.id)
                                    } else if (openSwipeNoteId != null) {
                                        openSwipeNoteId = null
                                    } else {
                                        onOpenNote(item.id)
                                    }
                                },
                                onLongPress = {
                                    openSwipeNoteId = null
                                    contextTarget = item
                                },
                                onTogglePin = {
                                    openSwipeNoteId = null
                                    onTogglePin(item.id)
                                },
                                onShare = {
                                    openSwipeNoteId = null
                                    onShareNote(item.id)
                                },
                                onMove = {
                                    openSwipeNoteId = null
                                    moveTargetIds = listOf(item.id)
                                },
                                onTrash = {
                                    openSwipeNoteId = null
                                    onTrashNote(item.id)
                                },
                            )
                        }
                    }
                }
            }
        }

        // Soft bottom fade scrim under floating controls
        ChromeBottomScrim(
            height = 104.dp,
            backgroundColor = screenBackground,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .imePadding(),
        )

        if (isSelectMode) {
            val moveLabel = if (selectedIds.isNotEmpty()) "Move" else "Move All"
            val deleteLabel = if (selectedIds.isNotEmpty()) "Delete" else "Delete All"
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                BulkActionPill(label = moveLabel) {
                    val ids = if (selectedIds.isNotEmpty()) selectedIds.toList() else notes.map { it.id }
                    if (ids.isNotEmpty()) moveTargetIds = ids
                }
                BulkActionPill(label = deleteLabel) {
                    deleteTargets = if (selectedIds.isNotEmpty()) selectedIds.toList() else notes.map { it.id }
                }
            }
        } else {
            // 3A Floating bottom search pill + matching 44dp SquarePen circle
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                FloatingSearchPill(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(BOTTOM_CONTROL_HEIGHT)
                        .clip(CircleShape)
                        .background(colors.background)
                        .border(1.dp, colors.border, CircleShape)
                        .clickable(onClick = onCreateNote)
                        .semantics { contentDescription = "New note" },
                ) {
                    Icon(
                        imageVector = NotesIcons.SquarePen,
                        contentDescription = null,
                        tint = colors.foreground,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        // OG touch long-press context card: Share | Move | Delete above Pin & Duplicate
        contextTarget?.let { target ->
            NoteContextCardOverlay(
                item = target,
                onDismiss = { contextTarget = null },
                onShare = {
                    contextTarget = null
                    onShareNote(target.id)
                },
                onMove = {
                    contextTarget = null
                    moveTargetIds = listOf(target.id)
                },
                onDelete = {
                    contextTarget = null
                    onTrashNote(target.id)
                },
                onTogglePin = {
                    contextTarget = null
                    onTogglePin(target.id)
                },
                onDuplicate = {
                    contextTarget = null
                    onDuplicateNote(target.id)
                },
            )
        }

        // Move folder picker sheet
        if (moveTargetIds.isNotEmpty()) {
            val notesById = remember(notes) { notes.associateBy { it.id } }
            val currentFolderState = remember(moveTargetIds, notesById) {
                FolderTree.sharedFolderState(moveTargetIds.map { notesById[it]?.folderId })
            }
            val singleLabel = if (moveTargetIds.size == 1) {
                notesById[moveTargetIds.first()]?.title?.ifBlank { "New Note" }
            } else {
                null
            }
            FolderPickerSheet(
                label = singleLabel,
                noteCount = moveTargetIds.size,
                folders = folders,
                currentFolderState = currentFolderState,
                onDismiss = { moveTargetIds = emptyList() },
                onSelect = { targetFolderId ->
                    onMoveNotes(moveTargetIds, targetFolderId)
                    moveTargetIds = emptyList()
                    exitSelectMode()
                },
                onCreateFolder = onCreateFolder,
            )
        }

        // Bulk delete confirmation dialog (matches NoteListPane.tsx)
        if (deleteTargets.isNotEmpty()) {
            ConfirmBulkDeleteOverlay(
                count = deleteTargets.size,
                onCancel = { deleteTargets = emptyList() },
                onConfirm = {
                    onTrashNotes(deleteTargets)
                    deleteTargets = emptyList()
                    exitSelectMode()
                },
            )
        }
    }
}

@Composable
private fun BulkActionPill(
    label: String,
    onClick: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(colors.foreground.copy(alpha = 0.10f))
            .border(0.75.dp, colors.border, RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp)
            .semantics { contentDescription = label },
    ) {
        Text(
            text = label,
            color = colors.foreground,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
internal fun AvatarHeaderButton(
    isSignedIn: Boolean,
    initials: String,
    showIssueLed: Boolean,
    onClick: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(ChromeMetrics.TouchTarget)
            .clickable(
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .semantics {
                contentDescription = if (showIssueLed) "Account and settings, sync issue" else "Account and settings"
            },
    ) {
        Box(modifier = Modifier.size(ChromeMetrics.Surface)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(if (isSignedIn) colors.foreground.copy(alpha = 0.10f) else Color.Transparent)
                    .then(
                        if (isSignedIn) {
                            Modifier
                        } else {
                            Modifier.border(1.dp, colors.border, CircleShape)
                        },
                    ),
            ) {
                if (isSignedIn) {
                    Text(
                        text = initials,
                        color = colors.foreground,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                } else {
                    Icon(
                        imageVector = NotesIcons.UserRound,
                        contentDescription = null,
                        tint = colors.mutedForeground,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            // L1 LED: visible ONLY when real sync issues trigger escalation
            if (showIssueLed) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 1.dp, y = (-1).dp)
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(colors.secondary)
                        .padding(1.5.dp)
                        .clip(CircleShape)
                        .background(ISSUE_LED_AMBER),
                )
            }
        }
    }
}

@Composable
internal fun ListPopoverMenu(
    expanded: Boolean,
    isSignedIn: Boolean,
    initials: String,
    displayName: String,
    showIssueLed: Boolean,
    onDismiss: () -> Unit,
    onSync: () -> Unit,
    onSelect: () -> Unit,
    onSettings: () -> Unit,
    onAbout: () -> Unit,
    showSelectRow: Boolean = true,
) {
    val colors = NotesThemeTokens.colors
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        containerColor = colors.popover,
        modifier = Modifier.widthIn(min = 224.dp),
    ) {
        if (isSignedIn) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onSync)
                    .padding(horizontal = 16.dp, vertical = 11.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(colors.foreground.copy(alpha = 0.10f)),
                ) {
                    Text(
                        text = initials,
                        color = colors.foreground,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayName,
                        color = colors.popoverForeground,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Sync & Devices",
                        color = colors.mutedForeground,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                    )
                }
                if (showIssueLed) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(ISSUE_LED_AMBER),
                    )
                }
            }
        } else {
            PopoverMenuRow(
                label = "Sync",
                icon = NotesIcons.CloudOff,
                iconTint = colors.destructive,
                badgeColumn = false,
                trailingDot = showIssueLed,
                onClick = onSync,
            )
        }

        if (showSelectRow) {
            HorizontalDivider(color = colors.border.copy(alpha = 0.7f), thickness = 0.5.dp)
            PopoverMenuRow(
                label = "Select",
                icon = NotesIcons.CircleCheck,
                iconTint = colors.mutedForeground,
                badgeColumn = isSignedIn,
                onClick = onSelect,
            )
        }

        HorizontalDivider(color = colors.border.copy(alpha = 0.7f), thickness = 0.5.dp)

        PopoverMenuRow(
            label = "Settings",
            icon = NotesIcons.Settings,
            iconTint = colors.mutedForeground,
            badgeColumn = isSignedIn,
            onClick = onSettings,
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onAbout)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.width(if (isSignedIn) 30.dp else 18.dp),
            ) {
                androidx.compose.foundation.Image(
                    painter = androidx.compose.ui.res.painterResource(
                        if (colors.isDark) com.adawoodjee.notes.poc.R.drawable.smile_dark
                        else com.adawoodjee.notes.poc.R.drawable.smile_light,
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
            }
            Text(
                text = "Notes ${BuildConfig.VERSION_NAME}",
                color = colors.mutedForeground,
                fontSize = 15.sp,
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.foreground.copy(alpha = 0.10f))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "Beta",
                    color = colors.mutedForeground,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun PopoverMenuRow(
    label: String,
    icon: ImageVector,
    iconTint: Color,
    badgeColumn: Boolean,
    trailingDot: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.width(if (badgeColumn) 30.dp else 18.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = label,
            color = colors.popoverForeground,
            fontSize = 15.sp,
            modifier = Modifier.weight(1f),
        )
        if (trailingDot) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(ISSUE_LED_AMBER),
            )
        }
    }
}

@Composable
private fun NoteContextCardOverlay(
    item: NoteListItem,
    onDismiss: () -> Unit,
    onShare: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onTogglePin: () -> Unit,
    onDuplicate: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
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
                .widthIn(max = 280.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.popover)
                .border(0.5.dp, colors.border, RoundedCornerShape(16.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
            ) {
                ContextIconAction(
                    label = "Share",
                    icon = NotesIcons.Share,
                    tint = colors.popoverForeground,
                    onClick = onShare,
                    modifier = Modifier.weight(1f),
                )
                ContextIconAction(
                    label = "Move",
                    icon = NotesIcons.Folder,
                    tint = colors.popoverForeground,
                    onClick = onMove,
                    modifier = Modifier.weight(1f),
                )
                ContextIconAction(
                    label = "Delete",
                    icon = NotesIcons.Trash,
                    tint = colors.destructive,
                    onClick = onDelete,
                    modifier = Modifier.weight(1f),
                )
            }
            HorizontalDivider(color = colors.border.copy(alpha = 0.7f), thickness = 0.5.dp)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onTogglePin)
                    .padding(horizontal = 16.dp, vertical = 13.dp),
            ) {
                Icon(
                    imageVector = if (item.isPinned) NotesIcons.PinOff else NotesIcons.Pin,
                    contentDescription = null,
                    tint = colors.mutedForeground,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = if (item.isPinned) "Unpin" else "Pin",
                    color = colors.popoverForeground,
                    fontSize = 15.sp,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onDuplicate)
                    .padding(horizontal = 16.dp, vertical = 13.dp),
            ) {
                Icon(
                    imageVector = NotesIcons.Copy,
                    contentDescription = null,
                    tint = colors.mutedForeground,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Duplicate",
                    color = colors.popoverForeground,
                    fontSize = 15.sp,
                )
            }
        }
    }
}

@Composable
private fun ContextIconAction(
    label: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
        Text(
            text = label,
            color = tint,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun ConfirmBulkDeleteOverlay(
    count: Int,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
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
                text = "Delete $count ${if (count == 1) "Note" else "Notes"}?",
                color = colors.popoverForeground,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "They move to Recently Deleted and are removed permanently after 30 days.",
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

@Composable
private fun FloatingSearchPill(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NotesThemeTokens.colors
    val focus = LocalFocusManager.current
    val shape = RoundedCornerShape(BOTTOM_CONTROL_HEIGHT / 2)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(BOTTOM_CONTROL_HEIGHT)
            .clip(shape)
            .background(colors.background)
            .border(1.dp, colors.border, shape)
            .padding(horizontal = 14.dp),
    ) {
        Icon(
            imageVector = NotesIcons.Search,
            contentDescription = null,
            tint = colors.mutedForeground,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = "Search",
                    color = colors.mutedForeground,
                    fontSize = 15.sp,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                singleLine = true,
                textStyle = TextStyle(color = colors.foreground, fontSize = 15.sp),
                cursorBrush = SolidColor(colors.tint),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Search notes" },
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                imageVector = NotesIcons.Close,
                contentDescription = "Clear search",
                tint = colors.mutedForeground,
                modifier = Modifier
                    .size(36.dp)
                    .clickable { onQueryChange("") }
                    .padding(9.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SwipeableNoteCardRow(
    item: NoteListItem,
    folderName: String?,
    isFirst: Boolean,
    isLast: Boolean,
    isSelectMode: Boolean,
    isChecked: Boolean,
    isLeftRevealed: Boolean,
    onSetLeftRevealed: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    onTogglePin: () -> Unit,
    onShare: () -> Unit,
    onMove: () -> Unit,
    onTrash: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    val reduceMotion = NotesThemeTokens.reduceMotion
    val density = LocalDensity.current
    val view = LocalView.current

    val pinThresholdPx = with(density) { SWIPE_PIN_THRESHOLD.toPx() }
    val maxPinPx = pinThresholdPx + with(density) { 28.dp.toPx() }
    val availableWidth = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp - 48.dp
    val panelWidth = availableWidth.coerceIn(1.dp, SWIPE_LEFT_OPEN_WIDTH)
    val leftOpenPx = with(density) { panelWidth.roundToPx().toFloat() }
    val restOffsetPx = if (isLeftRevealed) -leftOpenPx else 0f
    val offset = remember { Animatable(restOffsetPx) }
    var dragging by remember { mutableStateOf(false) }
    var releaseCount by remember { mutableIntStateOf(0) }
    var dragOffsetPx by remember { mutableStateOf<Float?>(null) }
    val togglePin by rememberUpdatedState(onTogglePin)
    val setRevealed by rememberUpdatedState(onSetLeftRevealed)

    // Keep the released position until the spring takes over. Read pixels in placement,
    // so only a change of direction needs to recompose the action panel.
    // A quick drag may start and finish between two frames. Always settle it.
    LaunchedEffect(dragging, releaseCount, restOffsetPx, reduceMotion, isSelectMode) {
        if (dragging && !isSelectMode) return@LaunchedEffect
        dragOffsetPx?.let { offset.snapTo(it) }
        dragOffsetPx = null
        if (isSelectMode) dragging = false
        if (reduceMotion || isSelectMode) offset.snapTo(restOffsetPx)
        else if (offset.value != restOffsetPx) {
            offset.animateTo(restOffsetPx, spring(dampingRatio = 1f, stiffness = 520f))
        }
    }
    val direction by remember {
        derivedStateOf {
            val px = dragOffsetPx ?: offset.value
            when {
                px > 2f -> 1
                px < -2f -> -1
                else -> 0
            }
        }
    }
    val outerShape = RoundedCornerShape(
        topStart = if (isFirst) 14.dp else 0.dp,
        topEnd = if (isFirst) 14.dp else 0.dp,
        bottomStart = if (isLast) 14.dp else 0.dp,
        bottomEnd = if (isLast) 14.dp else 0.dp,
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(outerShape)
            .background(
                when {
                    direction > 0 -> colors.tintButton
                    direction < 0 -> colors.secondary
                    else -> colors.card
                },
            ),
    ) {
        if (!isSelectMode && direction > 0) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .matchParentSize()
                    .padding(start = 18.dp),
            ) {
                Icon(
                    imageVector = if (item.isPinned) NotesIcons.PinOff else NotesIcons.Pin,
                    contentDescription = null,
                    tint = colors.onAccent,
                    modifier = Modifier.size(19.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (item.isPinned) "Unpin" else "Pin",
                    color = colors.onAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        if (!isSelectMode && direction < 0) {
            Row(
                modifier = Modifier
                    .matchParentSize()
                    .offset { IntOffset((leftOpenPx + (dragOffsetPx ?: offset.value)).roundToInt(), 0) },
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.width(panelWidth).fillMaxHeight()) {
                    RevealedNoteAction("Share", NotesIcons.Share, Color(0xFF2563EB), isLeftRevealed, onShare)
                    RevealedNoteAction("Move", NotesIcons.Folder, Color(0xFF4F46E5), isLeftRevealed, onMove)
                    RevealedNoteAction("Delete", NotesIcons.Trash, Color(0xFFDC2626), isLeftRevealed, onTrash)
                }
            }
        }

        val swipeModifier = if (isSelectMode) {
            Modifier
        } else {
            Modifier.pointerInput(item.id, isLeftRevealed, leftOpenPx, pinThresholdPx) {
                var thresholdCrossed = false
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragOffsetPx = dragOffsetPx ?: offset.value
                        dragging = true
                        thresholdCrossed = false
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val next = ((dragOffsetPx ?: offset.value) + dragAmount).coerceIn(-leftOpenPx, maxPinPx)
                        dragOffsetPx = next
                        val crossed = next >= pinThresholdPx
                        if (crossed && !thresholdCrossed) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                        thresholdCrossed = crossed
                    },
                    onDragEnd = {
                        val finalOffset = dragOffsetPx ?: offset.value
                        dragging = false
                        releaseCount++
                        when {
                            finalOffset >= pinThresholdPx -> togglePin()
                            finalOffset <= -leftOpenPx * 0.45f -> setRevealed(true)
                            else -> setRevealed(false)
                        }
                    },
                    onDragCancel = {
                        dragging = false
                        releaseCount++
                        setRevealed(false)
                    },
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(if (isSelectMode) 0 else (dragOffsetPx ?: offset.value).roundToInt(), 0) }
                .background(colors.card)
                .then(swipeModifier)
                .semantics { if (isSelectMode) selected = isChecked }
                .combinedClickable(
                    onClick = onOpen,
                    onLongClick = if (isSelectMode) null else onLongPress,
                ),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    if (isSelectMode) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(if (isChecked) colors.tintButton else Color.Transparent)
                                .border(
                                    width = if (isChecked) 0.dp else 1.5.dp,
                                    color = if (isChecked) Color.Transparent else colors.mutedForeground.copy(alpha = 0.6f),
                                    shape = CircleShape,
                                ),
                        ) {
                            if (isChecked) {
                                Icon(
                                    imageVector = NotesIcons.Check,
                                    contentDescription = null,
                                    tint = colors.onAccent,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (item.decryptFailed) {
                                Icon(
                                    imageVector = NotesIcons.Lock,
                                    contentDescription = "Encrypted",
                                    tint = colors.destructive,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                            Text(
                                text = when {
                                    item.decryptFailed -> "Locked note"
                                    item.title.isBlank() -> "New Note"
                                    else -> item.title
                                },
                                color = if (item.decryptFailed) colors.destructive else colors.foreground,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val dateText = remember(item.updatedAt) { formatNoteRowDate(item.updatedAt) }
                            if (dateText.isNotEmpty()) {
                                Text(
                                    text = dateText,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    color = colors.mutedForeground,
                                    fontSize = 13.sp,
                                )
                            }
                            Text(
                                text = when {
                                    item.decryptFailed -> "Enter recovery code in Settings"
                                    item.snippet.isBlank() -> "No additional text"
                                    else -> item.snippet
                                },
                                color = colors.mutedForeground,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!folderName.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = NotesIcons.Folder,
                                    contentDescription = null,
                                    tint = colors.mutedForeground.copy(alpha = 0.75f),
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = folderName,
                                    color = colors.mutedForeground.copy(alpha = 0.85f),
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                if (!isLast) {
                    HorizontalDivider(
                        color = colors.border.copy(alpha = 0.65f),
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(start = if (isSelectMode) 50.dp else 16.dp),
                    )
                }
            }
        }
    }
}


@Composable
private fun androidx.compose.foundation.layout.RowScope.RevealedNoteAction(
    label: String,
    icon: ImageVector,
    background: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .background(background)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        if (LocalDensity.current.fontScale <= 1.3f) {
            Spacer(Modifier.height(3.dp))
            Text(label, color = Color.White, fontSize = 12.sp, lineHeight = 15.sp,
                fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}
