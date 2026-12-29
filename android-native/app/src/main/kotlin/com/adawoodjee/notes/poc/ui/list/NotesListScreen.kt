package com.adawoodjee.notes.poc.ui.list

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adawoodjee.notes.data.db.NoteListItem
import com.adawoodjee.notes.data.sync.SyncStatus
import com.adawoodjee.notes.poc.ui.components.ChromeBottomScrim
import com.adawoodjee.notes.poc.ui.components.ChromeCircleButton
import com.adawoodjee.notes.poc.ui.components.NotesIcons
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens
import kotlin.math.roundToInt

private val BOTTOM_CONTROL_HEIGHT = 40.dp
private val SWIPE_PIN_THRESHOLD = 72.dp
private val SWIPE_LEFT_OPEN_WIDTH = 128.dp

@Composable
fun NotesListScreen(
    notes: List<NoteListItem>,
    searchQuery: String,
    syncStatus: SyncStatus,
    issueCount: Int,
    showListNoticePill: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onOpenNote: (String) -> Unit,
    onCreateNote: () -> Unit,
    onTogglePin: (String) -> Unit,
    onShareNote: (String) -> Unit,
    onTrashNote: (String) -> Unit,
    onOpenSyncSheet: () -> Unit,
    onOpenSyncIssues: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NotesThemeTokens.colors
    val reduceMotion = NotesThemeTokens.reduceMotion
    val sections = remember(notes) { groupNoteListItems(notes) }
    var openSwipeNoteId by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.secondary)
            .statusBarsPadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header: "Notes  14" on one baseline + 36dp ••• circle
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = "Notes",
                        color = colors.foreground,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                        modifier = Modifier.alignByBaseline(),
                    )
                    Text(
                        text = "${notes.size}",
                        color = colors.mutedForeground,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Normal,
                        modifier = Modifier.alignByBaseline(),
                    )
                    SyncStatusDot(
                        status = syncStatus,
                        hasIssues = issueCount > 0 && showListNoticePill,
                        modifier = Modifier
                            .padding(bottom = 6.dp),
                    )
                }
                ChromeCircleButton(
                    label = "Sync and settings",
                    icon = NotesIcons.MoreHorizontal,
                    onClick = onOpenSyncSheet,
                )
            }

            // List-only 4B Micro-pill (hidden unless setting ON, occurrences > 3, or age >= 24h)
            if (reduceMotion) {
                if (showListNoticePill && issueCount > 0) {
                    ListNoticeMicroPill(
                        issueCount = issueCount,
                        onClick = onOpenSyncIssues,
                    )
                }
            } else {
                AnimatedVisibility(
                    visible = showListNoticePill && issueCount > 0,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    ListNoticeMicroPill(
                        issueCount = issueCount,
                        onClick = onOpenSyncIssues,
                    )
                }
            }

            // List content
            if (sections.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 32.dp, end = 32.dp, bottom = 96.dp),
                ) {
                    Text(
                        text = if (searchQuery.isBlank()) {
                            "No notes yet.\nTap the compose button below to start."
                        } else {
                            "No notes match \"$searchQuery\""
                        },
                        color = colors.mutedForeground,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    for (section in sections) {
                        item(key = "header:${section.header}") {
                            Text(
                                text = section.header,
                                color = colors.foreground,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.2).sp,
                                modifier = Modifier.padding(start = 6.dp, top = 16.dp, bottom = 8.dp),
                            )
                        }
                        itemsIndexed(
                            items = section.items,
                            key = { _, item -> item.id },
                        ) { index, item ->
                            val isFirst = index == 0
                            val isLast = index == section.items.lastIndex
                            SwipeableNoteCardRow(
                                item = item,
                                isFirst = isFirst,
                                isLast = isLast,
                                isLeftRevealed = openSwipeNoteId == item.id,
                                onSetLeftRevealed = { reveal ->
                                    openSwipeNoteId = if (reveal) item.id else if (openSwipeNoteId == item.id) null else openSwipeNoteId
                                },
                                onOpen = {
                                    if (openSwipeNoteId != null) {
                                        openSwipeNoteId = null
                                    } else {
                                        onOpenNote(item.id)
                                    }
                                },
                                onTogglePin = {
                                    openSwipeNoteId = null
                                    onTogglePin(item.id)
                                },
                                onShare = {
                                    openSwipeNoteId = null
                                    onShareNote(item.id)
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

        // Soft bottom fade scrim under floating 3A search + compose controls
        ChromeBottomScrim(
            height = 104.dp,
            backgroundColor = colors.secondary,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .imePadding(),
        )

        // 3A Floating bottom search pill + matching 40dp SquarePen circle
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
}

@Composable
private fun ListNoticeMicroPill(
    issueCount: Int,
    onClick: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    val label = if (issueCount == 1) "1 sync issue" else "$issueCount sync issues"
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(colors.foreground.copy(alpha = 0.08f))
                .border(0.5.dp, colors.border, RoundedCornerShape(999.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .semantics { contentDescription = "$label. Tap to view." },
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFD9A036)),
            )
            Text(
                text = label,
                color = colors.mutedForeground,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
            Icon(
                imageVector = NotesIcons.ChevronRight,
                contentDescription = null,
                tint = colors.mutedForeground,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

@Composable
private fun SyncStatusDot(
    status: SyncStatus,
    hasIssues: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = NotesThemeTokens.colors
    val dotColor = when {
        hasIssues -> Color(0xFFD9A036)
        status is SyncStatus.Syncing -> colors.tint.copy(alpha = 0.7f)
        status is SyncStatus.Synced -> colors.tint
        else -> Color.Transparent
    }
    if (dotColor != Color.Transparent) {
        Box(
            modifier = modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
    }
}

@Composable
private fun FloatingSearchPill(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NotesThemeTokens.colors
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
                    .size(18.dp)
                    .clickable { onQueryChange("") },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SwipeableNoteCardRow(
    item: NoteListItem,
    isFirst: Boolean,
    isLast: Boolean,
    isLeftRevealed: Boolean,
    onSetLeftRevealed: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onTogglePin: () -> Unit,
    onShare: () -> Unit,
    onTrash: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    val reduceMotion = NotesThemeTokens.reduceMotion
    val density = LocalDensity.current
    val view = LocalView.current

    val pinThresholdPx = with(density) { SWIPE_PIN_THRESHOLD.toPx() }
    val leftOpenPx = with(density) { SWIPE_LEFT_OPEN_WIDTH.toPx() }

    var dragging by remember { mutableStateOf(false) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var thresholdCrossed by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    val restOffsetPx = if (isLeftRevealed) -leftOpenPx else 0f
    val animatedOffset by animateFloatAsState(
        targetValue = if (dragging) dragOffsetPx else restOffsetPx,
        animationSpec = if (reduceMotion || dragging) {
            spring(dampingRatio = 1f, stiffness = 4000f)
        } else {
            spring(dampingRatio = 0.85f, stiffness = 520f)
        },
        label = "swipeRowOffset",
    )

    val outerShape = RoundedCornerShape(
        topStart = if (isFirst) 12.dp else 0.dp,
        topEnd = if (isFirst) 12.dp else 0.dp,
        bottomStart = if (isLast) 12.dp else 0.dp,
        bottomEnd = if (isLast) 12.dp else 0.dp,
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(outerShape)
            .background(
                when {
                    animatedOffset > 2f -> colors.tintButton
                    animatedOffset < -2f -> colors.muted
                    else -> colors.card
                },
            ),
    ) {
        // Right-swipe background: Pin / Unpin
        if (animatedOffset > 2f) {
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

        // Left-swipe background: Share + Trash
        if (animatedOffset < -2f) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .matchParentSize(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(64.dp)
                        .fillMaxHeight()
                        .background(colors.muted)
                        .clickable(enabled = isLeftRevealed, onClick = onShare)
                        .semantics { contentDescription = "Share note" },
                ) {
                    Icon(
                        imageVector = NotesIcons.Share,
                        contentDescription = null,
                        tint = colors.foreground,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(64.dp)
                        .fillMaxHeight()
                        .background(colors.destructive.copy(alpha = 0.88f))
                        .clickable(enabled = isLeftRevealed, onClick = onTrash)
                        .semantics { contentDescription = "Move to Trash" },
                ) {
                    Icon(
                        imageVector = NotesIcons.Trash,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }

        // Foreground row content
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(animatedOffset.roundToInt(), 0) }
                .background(colors.card)
                .pointerInput(item.id, isLeftRevealed) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            dragging = true
                            dragOffsetPx = if (isLeftRevealed) -leftOpenPx else 0f
                            thresholdCrossed = false
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val next = (dragOffsetPx + dragAmount).coerceIn(-leftOpenPx - 24f, pinThresholdPx + 28f)
                            dragOffsetPx = next
                            val crossed = next >= pinThresholdPx
                            if (crossed && !thresholdCrossed) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                            thresholdCrossed = crossed
                        },
                        onDragEnd = {
                            val finalOffset = dragOffsetPx
                            dragging = false
                            when {
                                finalOffset >= pinThresholdPx -> onTogglePin()
                                finalOffset <= -leftOpenPx * 0.45f -> onSetLeftRevealed(true)
                                else -> onSetLeftRevealed(false)
                            }
                        },
                        onDragCancel = {
                            dragging = false
                            onSetLeftRevealed(false)
                        },
                    )
                }
                .combinedClickable(
                    onClick = onOpen,
                    onLongClick = { menuOpen = true },
                ),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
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
                        if (item.isPinned) {
                            Icon(
                                imageVector = NotesIcons.Pin,
                                contentDescription = "Pinned",
                                tint = colors.tint,
                                modifier = Modifier.size(13.dp),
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
                }
                if (!isLast) {
                    HorizontalDivider(
                        color = colors.border.copy(alpha = 0.65f),
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(start = 16.dp),
                    )
                }
            }

            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = colors.popover,
            ) {
                DropdownMenuItem(
                    text = { Text(if (item.isPinned) "Unpin" else "Pin", color = colors.popoverForeground) },
                    leadingIcon = {
                        Icon(
                            imageVector = if (item.isPinned) NotesIcons.PinOff else NotesIcons.Pin,
                            contentDescription = null,
                            tint = colors.popoverForeground,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = {
                        menuOpen = false
                        onTogglePin()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Share plain text", color = colors.popoverForeground) },
                    leadingIcon = {
                        Icon(
                            imageVector = NotesIcons.Share,
                            contentDescription = null,
                            tint = colors.popoverForeground,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = {
                        menuOpen = false
                        onShare()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Move to Trash", color = colors.destructive) },
                    leadingIcon = {
                        Icon(
                            imageVector = NotesIcons.Trash,
                            contentDescription = null,
                            tint = colors.destructive,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = {
                        menuOpen = false
                        onTrash()
                    },
                )
            }
        }
    }
}
