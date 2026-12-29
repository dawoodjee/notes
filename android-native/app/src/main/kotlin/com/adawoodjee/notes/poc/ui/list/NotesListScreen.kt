package com.adawoodjee.notes.poc.ui.list

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adawoodjee.notes.data.db.NoteListItem
import com.adawoodjee.notes.data.sync.SyncStatus
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens

@Composable
fun NotesListScreen(
    notes: List<NoteListItem>,
    searchQuery: String,
    syncStatus: SyncStatus,
    issueCount: Int,
    onSearchQueryChange: (String) -> Unit,
    onOpenNote: (String) -> Unit,
    onCreateNote: () -> Unit,
    onTogglePin: (String) -> Unit,
    onTrashNote: (String) -> Unit,
    onOpenSyncSheet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NotesThemeTokens.colors
    val sections = remember(notes) { groupNoteListItems(notes) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.secondary)
            .statusBarsPadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 6.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Notes",
                        color = colors.foreground,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                    )
                    val countLabel = if (notes.size == 1) "1 note" else "${notes.size} notes"
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = countLabel,
                            color = colors.mutedForeground,
                            fontSize = 13.sp,
                        )
                        SyncStatusDot(status = syncStatus, hasIssues = issueCount > 0)
                    }
                }
                IconButton(
                    onClick = onOpenSyncSheet,
                    modifier = Modifier.semantics { contentDescription = "Sync and settings" },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = colors.foreground,
                    )
                }
            }

            // Search bar
            SearchBar(
                query = searchQuery,
                onQueryChange = onSearchQueryChange,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )

            // List body
            if (sections.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                ) {
                    Text(
                        text = if (searchQuery.isBlank()) {
                            "No notes yet.\nTap + to write your first thought."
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
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    for (section in sections) {
                        item(key = "header:${section.header}") {
                            Text(
                                text = section.header,
                                color = colors.mutedForeground,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 8.dp, top = 16.dp, bottom = 8.dp),
                            )
                        }
                        itemsIndexed(
                            items = section.items,
                            key = { _, item -> item.id },
                        ) { index, item ->
                            val isFirst = index == 0
                            val isLast = index == section.items.lastIndex
                            NoteRowCard(
                                item = item,
                                isFirst = isFirst,
                                isLast = isLast,
                                onOpen = { onOpenNote(item.id) },
                                onTogglePin = { onTogglePin(item.id) },
                                onTrash = { onTrashNote(item.id) },
                            )
                        }
                    }
                }
            }
        }

        // Solid bottom-right New Note FAB
        FloatingActionButton(
            onClick = onCreateNote,
            shape = CircleShape,
            containerColor = colors.limeTint,
            contentColor = colors.onAccent,
            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 3.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 20.dp, bottom = 20.dp)
                .semantics { contentDescription = "New note" },
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

@Composable
private fun SyncStatusDot(status: SyncStatus, hasIssues: Boolean) {
    val colors = NotesThemeTokens.colors
    val dotColor = when {
        hasIssues || status is SyncStatus.Error -> colors.destructive
        status is SyncStatus.Syncing -> colors.limeTint.copy(alpha = 0.7f)
        status is SyncStatus.Synced -> colors.limeTint
        else -> colors.mutedForeground.copy(alpha = 0.45f)
    }
    Box(
        modifier = Modifier
            .size(7.dp)
            .clip(CircleShape)
            .background(dotColor),
    )
}

@Composable
private fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NotesThemeTokens.colors
    val shape = RoundedCornerShape(14.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.border, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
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
                cursorBrush = SolidColor(colors.limeTint),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Search notes" },
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                imageVector = Icons.Rounded.Close,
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
private fun NoteRowCard(
    item: NoteListItem,
    isFirst: Boolean,
    isLast: Boolean,
    onOpen: () -> Unit,
    onTogglePin: () -> Unit,
    onTrash: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    var menuOpen by remember { mutableStateOf(false) }

    val shape = RoundedCornerShape(
        topStart = if (isFirst) 14.dp else 0.dp,
        topEnd = if (isFirst) 14.dp else 0.dp,
        bottomStart = if (isLast) 14.dp else 0.dp,
        bottomEnd = if (isLast) 14.dp else 0.dp,
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .combinedClickable(
                onClick = onOpen,
                onLongClick = { menuOpen = true },
            ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (item.decryptFailed) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Encrypted",
                                tint = colors.destructive,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        if (item.isPinned) {
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = "Pinned",
                                tint = colors.limeTint,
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
                                item.decryptFailed -> "Enter recovery code in Sync"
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
            }
            if (!isLast) {
                HorizontalDivider(
                    color = colors.border,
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
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = null,
                        tint = colors.popoverForeground,
                    )
                },
                onClick = {
                    menuOpen = false
                    onTogglePin()
                },
            )
            DropdownMenuItem(
                text = { Text("Move to Trash", color = colors.destructive) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = colors.destructive,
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
