package com.adawoodjee.notes.poc.ui.list

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adawoodjee.notes.data.db.NoteListItem
import com.adawoodjee.notes.poc.ui.components.ChromeCircleButton
import com.adawoodjee.notes.poc.ui.components.NotesIcons
import com.adawoodjee.notes.poc.ui.components.thinVerticalScrollbar
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens
import kotlin.math.roundToInt

/**
 * Recently Deleted screen mirroring OG `components/RecentlyDeletedPane.tsx`.
 * Notes stay for 30 days; supports Restore and permanent Delete / Empty (with confirm).
 */
@Composable
fun RecentlyDeletedScreen(
    notes: List<NoteListItem>,
    onBackToFolders: () -> Unit,
    onOpenNote: (String) -> Unit,
    onRestoreNote: (String) -> Unit,
    onDeletePermanently: (String) -> Unit,
    onEmptyTrash: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NotesThemeTokens.colors
    val reduceMotion = NotesThemeTokens.reduceMotion
    val listState = rememberLazyListState()
    var openSwipeId by remember { mutableStateOf<String?>(null) }
    var contextTarget by remember { mutableStateOf<NoteListItem?>(null) }
    var confirmingEmpty by remember { mutableStateOf(false) }

    BackHandler {
        when {
            contextTarget != null -> contextTarget = null
            confirmingEmpty -> confirmingEmpty = false
            else -> onBackToFolders()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.secondary)
            .statusBarsPadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar: Back to Folders
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                ChromeCircleButton(
                    label = "Back to folders",
                    icon = NotesIcons.ChevronLeft,
                    onClick = onBackToFolders,
                )
            }

            // Large title + count + Empty action
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = "Recently Deleted",
                        color = colors.foreground,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.alignByBaseline(),
                    )
                    Text(
                        text = "${notes.size}",
                        color = colors.mutedForeground,
                        fontSize = 19.sp,
                        modifier = Modifier.alignByBaseline(),
                    )
                }
                if (notes.isNotEmpty()) {
                    Text(
                        text = "Empty",
                        color = colors.destructive,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { confirmingEmpty = true }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            Text(
                text = "Notes are permanently deleted after 30 days.",
                color = colors.mutedForeground,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )

            if (notes.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                ) {
                    Text(
                        text = "No recently deleted notes",
                        color = colors.mutedForeground,
                        fontSize = 15.sp,
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 36.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .thinVerticalScrollbar(
                            state = listState,
                            color = colors.foreground.copy(alpha = 0.35f),
                            topPadding = 8.dp,
                            bottomPadding = 24.dp,
                            reduceMotion = reduceMotion,
                        ),
                ) {
                    itemsIndexed(
                        items = notes,
                        key = { _, item -> item.id },
                        contentType = { _, _ -> "trashed" },
                    ) { index, item ->
                        TrashedNoteRow(
                            item = item,
                            isFirst = index == 0,
                            isLast = index == notes.lastIndex,
                            isRevealed = openSwipeId == item.id,
                            onSetRevealed = { reveal ->
                                openSwipeId = if (reveal) item.id else if (openSwipeId == item.id) null else openSwipeId
                            },
                            onOpen = {
                                if (openSwipeId != null) {
                                    openSwipeId = null
                                } else {
                                    onOpenNote(item.id)
                                }
                            },
                            onLongPress = {
                                openSwipeId = null
                                contextTarget = item
                            },
                            onRestore = {
                                openSwipeId = null
                                onRestoreNote(item.id)
                            },
                            onDelete = {
                                openSwipeId = null
                                onDeletePermanently(item.id)
                            },
                        )
                    }
                }
            }
        }

        contextTarget?.let { target ->
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.40f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { contextTarget = null },
                    )
                    .padding(horizontal = 36.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 260.dp)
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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                contextTarget = null
                                onRestoreNote(target.id)
                            }
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                    ) {
                        Icon(NotesIcons.RotateCcw, contentDescription = null, tint = colors.popoverForeground, modifier = Modifier.size(18.dp))
                        Text("Restore", color = colors.popoverForeground, fontSize = 15.sp)
                    }
                    HorizontalDivider(color = colors.border.copy(alpha = 0.7f), thickness = 0.5.dp)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                contextTarget = null
                                onDeletePermanently(target.id)
                            }
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                    ) {
                        Icon(NotesIcons.Trash, contentDescription = null, tint = colors.destructive, modifier = Modifier.size(18.dp))
                        Text("Delete Forever", color = colors.destructive, fontSize = 15.sp)
                    }
                }
            }
        }

        if (confirmingEmpty) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { confirmingEmpty = false },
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
                        text = "Empty Recently Deleted?",
                        color = colors.popoverForeground,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "All ${notes.size} ${if (notes.size == 1) "note" else "notes"} will be permanently deleted. This can’t be undone.",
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
                                .clickable { confirmingEmpty = false }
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
                                .clickable {
                                    confirmingEmpty = false
                                    onEmptyTrash()
                                }
                                .padding(vertical = 10.dp),
                        ) {
                            Text("Empty", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrashedNoteRow(
    item: NoteListItem,
    isFirst: Boolean,
    isLast: Boolean,
    isRevealed: Boolean,
    onSetRevealed: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    onRestore: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    val reduceMotion = NotesThemeTokens.reduceMotion
    val density = LocalDensity.current
    val view = LocalView.current
    val leftOpenPx = with(density) { 128.dp.toPx() }

    var dragging by remember { mutableStateOf(false) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }

    val animatedOffset by animateFloatAsState(
        targetValue = if (dragging) dragOffsetPx else if (isRevealed) -leftOpenPx else 0f,
        animationSpec = if (reduceMotion || dragging) {
            spring(dampingRatio = 1f, stiffness = 4000f)
        } else {
            spring(dampingRatio = 0.85f, stiffness = 520f)
        },
        label = "trashSwipeOffset",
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
            .background(if (animatedOffset < -2f) colors.muted else colors.card),
    ) {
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
                        .background(colors.tintButton)
                        .clickable(enabled = isRevealed, onClick = onRestore)
                        .semantics { contentDescription = "Restore" },
                ) {
                    Icon(NotesIcons.RotateCcw, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(19.dp))
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(64.dp)
                        .fillMaxHeight()
                        .background(colors.destructive)
                        .clickable(enabled = isRevealed, onClick = onDelete)
                        .semantics { contentDescription = "Delete Forever" },
                ) {
                    Icon(NotesIcons.Trash, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(animatedOffset.roundToInt(), 0) }
                .background(colors.card)
                .pointerInput(item.id, isRevealed) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            dragging = true
                            dragOffsetPx = if (isRevealed) -leftOpenPx else 0f
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            dragOffsetPx = (dragOffsetPx + dragAmount).coerceIn(-leftOpenPx - 20f, 0f)
                        },
                        onDragEnd = {
                            val final = dragOffsetPx
                            dragging = false
                            if (final <= -leftOpenPx * 0.45f) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                onSetRevealed(true)
                            } else {
                                onSetRevealed(false)
                            }
                        },
                        onDragCancel = {
                            dragging = false
                            onSetRevealed(false)
                        },
                    )
                }
                .combinedClickable(onClick = onOpen, onLongClick = onLongPress),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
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
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val dateText = remember(item.updatedAt) { formatNoteRowDate(item.updatedAt) }
                        if (dateText.isNotEmpty()) {
                            Text(dateText, color = colors.mutedForeground, fontSize = 13.sp)
                        }
                        Text(
                            text = if (item.snippet.isBlank()) "No additional text" else item.snippet,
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
        }
    }
}
