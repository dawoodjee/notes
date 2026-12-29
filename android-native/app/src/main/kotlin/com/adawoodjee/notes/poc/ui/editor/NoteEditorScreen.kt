package com.adawoodjee.notes.poc.ui.editor

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.rounded.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.FormatStrikethrough
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material.icons.rounded.HorizontalRule
import androidx.compose.material.icons.rounded.KeyboardHide
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.document.NoteDocument
import com.adawoodjee.notes.data.db.NoteEntity
import com.adawoodjee.notes.data.db.SyncIssueEntity
import com.adawoodjee.notes.data.db.SyncState
import com.adawoodjee.notes.data.sync.SyncStatus
import com.adawoodjee.notes.poc.editor.SegmentEditorController
import com.adawoodjee.notes.poc.editor.SegmentEditorView
import com.adawoodjee.notes.poc.editor.SelectionStyleState
import com.adawoodjee.notes.poc.ui.components.NoteNotice
import com.adawoodjee.notes.poc.ui.components.TopNoteNoticeSlot
import com.adawoodjee.notes.poc.ui.components.highestPriorityNotice
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val AUTOSAVE_IDLE_MS = 1000L

@Composable
fun NoteEditorScreen(
    note: NoteEntity,
    syncStatus: SyncStatus,
    isSignedIn: Boolean,
    syncIssue: SyncIssueEntity?,
    onSaveBody: suspend (noteId: String, bodyHtml: String) -> Unit,
    onDeleteIfBlank: suspend (noteId: String) -> Unit,
    onTogglePin: () -> Unit,
    onTrash: () -> Unit,
    onNavigateBack: () -> Unit,
    onOpenSyncSheet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NotesThemeTokens.colors
    val reduceMotion = NotesThemeTokens.reduceMotion
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val controller = remember(note.id) { SegmentEditorController() }
    val initialDocument = remember(note.id) { NoteDocument.fromHtml(note.bodyHtml) }
    val styleState by controller.styleState.collectAsState()
    val canUndo by controller.canUndo.collectAsState()
    val canRedo by controller.canRedo.collectAsState()

    var dirtyToken by remember(note.id) { mutableIntStateOf(0) }
    var hasLocalEdits by remember(note.id) { mutableStateOf(false) }
    var lastSavedHtml by remember(note.id) { mutableStateOf(note.bodyHtml) }
    var lastSeenServerUpdatedAt by remember(note.id) { mutableStateOf(note.serverUpdatedAt) }
    var saveFailed by remember(note.id) { mutableStateOf(false) }
    var menuOpen by remember(note.id) { mutableStateOf(false) }
    var leaving by remember(note.id) { mutableStateOf(false) }
    var dismissedNoticeKey by remember(note.id) { mutableStateOf<String?>(null) }

    suspend fun flushAndSave() {
        if (note.decryptFailed || !hasLocalEdits) return
        val html = withContext(Dispatchers.Main.immediate) {
            controller.flushHtmlNow()
        }
        if (html == lastSavedHtml) {
            hasLocalEdits = false
            return
        }
        try {
            withContext(Dispatchers.IO + NonCancellable) {
                onSaveBody(note.id, html)
            }
            lastSavedHtml = html
            hasLocalEdits = false
            saveFailed = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            saveFailed = true
        }
    }

    fun handleBackToList() {
        if (leaving) return
        leaving = true
        val shouldCheckBlank = hasLocalEdits || HtmlCodec.isBlankNote(note.bodyHtml)
        scope.launch {
            flushAndSave()
            // Clean up blank notes ONLY on explicit navigation back to the list,
            // and never touch an unreadable or untouched non-blank live note.
            if (shouldCheckBlank && !note.decryptFailed) {
                withContext(Dispatchers.IO + NonCancellable) {
                    onDeleteIfBlank(note.id)
                }
            }
            onNavigateBack()
        }
    }

    BackHandler(enabled = !leaving) {
        handleBackToList()
    }

    // Debounced 1000ms idle autosave.
    LaunchedEffect(dirtyToken) {
        if (dirtyToken == 0 || note.decryptFailed) return@LaunchedEffect
        delay(AUTOSAVE_IDLE_MS)
        flushAndSave()
    }

    // Flush unsaved edits immediately on app backgrounding — NEVER delete blank notes here!
    DisposableEffect(lifecycleOwner, note.id) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                scope.launch {
                    flushAndSave()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Apply incoming remote updates only when the editor is idle and local row is clean.
    LaunchedEffect(note.serverUpdatedAt, note.bodyHtml, note.syncState) {
        if (note.decryptFailed) return@LaunchedEffect
        val incomingServerTime = note.serverUpdatedAt ?: return@LaunchedEffect
        if (incomingServerTime == lastSeenServerUpdatedAt) return@LaunchedEffect
        if (note.syncState != SyncState.CLEAN) return@LaunchedEffect
        if (note.bodyHtml == lastSavedHtml) {
            lastSeenServerUpdatedAt = incomingServerTime
            return@LaunchedEffect
        }
        val applied = controller.applyRemoteUpdate(NoteDocument.fromHtml(note.bodyHtml))
        if (applied) {
            lastSavedHtml = note.bodyHtml
            lastSeenServerUpdatedAt = incomingServerTime
        }
    }

    // Priority-ordered top inline notice slot.
    val activeNotice = remember(
        note.decryptFailed,
        saveFailed,
        syncIssue?.key,
        syncIssue?.message,
        syncStatus,
        isSignedIn,
        dismissedNoticeKey,
    ) {
        val candidates = mutableListOf<NoteNotice>()
        if (note.decryptFailed) {
            candidates.add(NoteNotice.DecryptFailed())
        }
        if (saveFailed) {
            candidates.add(NoteNotice.NotSavedYet())
        }
        if (syncIssue != null && dismissedNoticeKey != "issue:${syncIssue.key}") {
            candidates.add(NoteNotice.SyncIssue(syncIssue.message))
        }
        if (syncStatus is SyncStatus.Offline && dismissedNoticeKey != "offline") {
            candidates.add(NoteNotice.Offline)
        }
        if (!isSignedIn && dismissedNoticeKey != "signed-out") {
            candidates.add(NoteNotice.SignedOutLocalOnly)
        }
        highestPriorityNotice(candidates)
    }

    val noticeKey = when (activeNotice) {
        is NoteNotice.SyncIssue -> "issue:${syncIssue?.key.orEmpty()}"
        NoteNotice.Offline -> "offline"
        NoteNotice.SignedOutLocalOnly -> "signed-out"
        else -> null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .imePadding(),
    ) {
        // Edge-to-edge top bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
        ) {
            IconButton(
                onClick = { handleBackToList() },
                modifier = Modifier.semantics { contentDescription = "Back to notes" },
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = null,
                    tint = colors.foreground,
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            if (!note.decryptFailed) {
                IconButton(
                    onClick = { controller.undo() },
                    enabled = canUndo,
                    modifier = Modifier.semantics { contentDescription = "Undo" },
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = null,
                        tint = if (canUndo) colors.foreground else colors.mutedForeground.copy(alpha = 0.35f),
                    )
                }
                IconButton(
                    onClick = { controller.redo() },
                    enabled = canRedo,
                    modifier = Modifier.semantics { contentDescription = "Redo" },
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Redo,
                        contentDescription = null,
                        tint = if (canRedo) colors.foreground else colors.mutedForeground.copy(alpha = 0.35f),
                    )
                }
                IconButton(
                    onClick = onTogglePin,
                    modifier = Modifier.semantics {
                        contentDescription = if (note.isPinned) "Unpin note" else "Pin note"
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = null,
                        tint = if (note.isPinned) colors.limeTint else colors.mutedForeground,
                    )
                }
            }
            Box {
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier.semantics { contentDescription = "Note options" },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = null,
                        tint = colors.foreground,
                    )
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    containerColor = colors.popover,
                ) {
                    if (!note.decryptFailed) {
                        DropdownMenuItem(
                            text = { Text("Share plain text", color = colors.popoverForeground) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Share, contentDescription = null, tint = colors.popoverForeground)
                            },
                            onClick = {
                                menuOpen = false
                                val plain = HtmlCodec.toPlainText(controller.flushHtmlNow())
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, plain)
                                }
                                runCatching {
                                    context.startActivity(Intent.createChooser(shareIntent, "Share note"))
                                }
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Move to Trash", color = colors.destructive) },
                        leadingIcon = {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = colors.destructive)
                        },
                        onClick = {
                            menuOpen = false
                            onTrash()
                            onNavigateBack()
                        },
                    )
                }
            }
        }

        // Single calm top inline notice area
        TopNoteNoticeSlot(
            notice = activeNotice,
            onAction = if (activeNotice is NoteNotice.DecryptFailed || activeNotice is NoteNotice.SignedOutLocalOnly) {
                onOpenSyncSheet
            } else {
                null
            },
            onDismiss = if (activeNotice?.dismissible == true && noticeKey != null) {
                { dismissedNoticeKey = noticeKey }
            } else {
                null
            },
        )

        // Editor body (or read-only guard when decryption failed)
        if (note.decryptFailed) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(32.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = colors.destructive,
                        modifier = Modifier.size(32.dp),
                    )
                    Text(
                        text = "This note is encrypted with a different key.\nOpen Sync & Settings to enter your recovery code.",
                        color = colors.mutedForeground,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            SegmentEditorView(
                document = initialDocument,
                controller = controller,
                colors = colors,
                reduceMotion = reduceMotion,
                onContentDirty = {
                    hasLocalEdits = true
                    dirtyToken++
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )

            // Keyboard-docked horizontal formatting toolbar
            FormatBar(
                styleState = styleState,
                onBlockStyle = { controller.setBlockStyle(it) },
                onBold = { controller.toggleBold() },
                onItalic = { controller.toggleItalic() },
                onUnderline = { controller.toggleUnderline() },
                onStrike = { controller.toggleStrike() },
                onList = { controller.toggleList(it) },
                onIndent = { controller.indentList() },
                onOutdent = { controller.outdentList() },
                onDismissKeyboard = { controller.dismissKeyboard() },
            )
        }
    }
}

@Composable
private fun FormatBar(
    styleState: SelectionStyleState,
    onBlockStyle: (String) -> Unit,
    onBold: () -> Unit,
    onItalic: () -> Unit,
    onUnderline: () -> Unit,
    onStrike: () -> Unit,
    onList: (String) -> Unit,
    onIndent: () -> Unit,
    onOutdent: () -> Unit,
    onDismissKeyboard: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.secondary)
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(color = colors.border, thickness = 0.5.dp)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            FormatTextChip("H1", selected = styleState.headingLevel == 1) { onBlockStyle("h1") }
            FormatTextChip("H2", selected = styleState.headingLevel == 2) { onBlockStyle("h2") }
            FormatTextChip(
                "Body",
                selected = styleState.headingLevel == 0 && styleState.listKind == null && !styleState.quote && !styleState.codeBlock,
            ) { onBlockStyle("p") }

            FormatDivider()

            FormatIconChip(Icons.Rounded.FormatBold, "Bold", selected = styleState.bold, onClick = onBold)
            FormatIconChip(Icons.Rounded.FormatItalic, "Italic", selected = styleState.italic, onClick = onItalic)
            FormatIconChip(Icons.Rounded.FormatUnderlined, "Underline", selected = styleState.underline, onClick = onUnderline)
            FormatIconChip(Icons.Rounded.FormatStrikethrough, "Strikethrough", selected = styleState.strike, onClick = onStrike)

            FormatDivider()

            FormatIconChip(Icons.Rounded.CheckBox, "Checklist", selected = styleState.listKind == "checkbox") { onList("checkbox") }
            FormatIconChip(Icons.AutoMirrored.Rounded.FormatListBulleted, "Bullet list", selected = styleState.listKind == "ul") { onList("ul") }
            FormatIconChip(Icons.Rounded.HorizontalRule, "Dashed list", selected = styleState.listKind == "dash") { onList("dash") }
            FormatIconChip(Icons.Rounded.FormatListNumbered, "Numbered list", selected = styleState.listKind == "ol") { onList("ol") }

            FormatDivider()

            FormatIconChip(Icons.AutoMirrored.Rounded.FormatIndentIncrease, "Indent", selected = false, onClick = onIndent)
            FormatIconChip(Icons.AutoMirrored.Rounded.FormatIndentDecrease, "Outdent", selected = false, onClick = onOutdent)

            FormatDivider()

            FormatIconChip(Icons.Rounded.KeyboardHide, "Done", selected = false, onClick = onDismissKeyboard)
        }
    }
}

@Composable
private fun FormatTextChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = NotesThemeTokens.colors
    val shape = RoundedCornerShape(9.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clip(shape)
            .background(if (selected) colors.limeTint.copy(alpha = 0.18f) else colors.card)
            .border(
                width = 0.5.dp,
                color = if (selected) colors.limeTint else colors.border,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) colors.limeTint else colors.foreground,
        )
    }
}

@Composable
private fun FormatIconChip(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    val shape = RoundedCornerShape(9.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(34.dp)
            .clip(shape)
            .background(if (selected) colors.limeTint.copy(alpha = 0.18f) else colors.card)
            .border(
                width = 0.5.dp,
                color = if (selected) colors.limeTint else colors.border,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .semantics { contentDescription = label },
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) colors.limeTint else colors.foreground,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun FormatDivider() {
    val colors = NotesThemeTokens.colors
    Box(
        modifier = Modifier
            .padding(horizontal = 2.dp)
            .width(1.dp)
            .height(20.dp)
            .background(colors.border),
    )
}
