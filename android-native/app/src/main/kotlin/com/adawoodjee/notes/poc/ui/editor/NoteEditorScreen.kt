package com.adawoodjee.notes.poc.ui.editor

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.document.NoteDocument
import com.adawoodjee.notes.data.db.NoteEntity
import com.adawoodjee.notes.data.db.SyncState
import com.adawoodjee.notes.poc.editor.HighlightHue
import com.adawoodjee.notes.poc.editor.SegmentEditorController
import com.adawoodjee.notes.poc.editor.SegmentEditorView
import com.adawoodjee.notes.poc.ui.components.ChromeButtonVariant
import com.adawoodjee.notes.poc.ui.components.ChromeCapsule
import com.adawoodjee.notes.poc.ui.components.ChromeCircleButton
import com.adawoodjee.notes.poc.ui.components.ChromeMetrics
import com.adawoodjee.notes.poc.ui.components.ChromeTopScrim
import com.adawoodjee.notes.poc.ui.components.NotesIcons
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
    lastUsedListKind: String,
    activeHue: HighlightHue,
    blockSpacingEnabled: Boolean = true,
    onRememberListKind: (String) -> Unit,
    onSelectHue: (HighlightHue) -> Unit,
    onSaveBody: suspend (noteId: String, bodyHtml: String) -> Unit,
    onDeleteIfBlank: suspend (noteId: String) -> Unit,
    onTogglePin: () -> Unit,
    onTrash: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NotesThemeTokens.colors
    val reduceMotion = NotesThemeTokens.reduceMotion
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val controller = remember(note.id) { SegmentEditorController() }
    val initialDocument = remember(note.id) { NoteDocument.fromHtml(note.bodyHtml) }
    val styleState by controller.styleState.collectAsState()
    val canUndo by controller.canUndo.collectAsState()
    val canRedo by controller.canRedo.collectAsState()
    val editorFocused by controller.isFocused.collectAsState()

    var dirtyToken by remember(note.id) { mutableIntStateOf(0) }
    var hasLocalEdits by remember(note.id) { mutableStateOf(false) }
    var lastSavedHtml by remember(note.id) { mutableStateOf(note.bodyHtml) }
    var lastSeenServerUpdatedAt by remember(note.id) { mutableStateOf(note.serverUpdatedAt) }
    var menuOpen by remember(note.id) { mutableStateOf(false) }
    var formatPanelOpen by remember(note.id) { mutableStateOf(false) }
    var leaving by remember(note.id) { mutableStateOf(false) }

    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val showDone = editorFocused || formatPanelOpen || imeVisible
    val showFormatPill = !note.decryptFailed && (editorFocused || imeVisible) && !formatPanelOpen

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
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Leave hasLocalEdits = true so next idle/pause/back retries automatically.
        }
    }

    fun handleBackToList() {
        if (leaving) return
        leaving = true
        if (formatPanelOpen) {
            controller.setSoftKeyboardHidden(false)
            formatPanelOpen = false
        }
        val shouldCheckBlank = hasLocalEdits || HtmlCodec.isBlankNote(note.bodyHtml)
        scope.launch {
            flushAndSave()
            // Clean up blank notes ONLY on explicit navigation back to the list,
            // never on app backgrounding and never touching untouched live notes.
            if (shouldCheckBlank && !note.decryptFailed) {
                withContext(Dispatchers.IO + NonCancellable) {
                    onDeleteIfBlank(note.id)
                }
            }
            onNavigateBack()
        }
    }

    fun openFormatPanel() {
        controller.setSoftKeyboardHidden(true)
        formatPanelOpen = true
    }

    fun closeFormatPanel(restoreKeyboard: Boolean) {
        formatPanelOpen = false
        controller.setSoftKeyboardHidden(false)
        if (!restoreKeyboard) {
            controller.dismissKeyboard()
        }
    }

    fun sharePlainText() {
        val plain = HtmlCodec.toPlainText(controller.flushHtmlNow())
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, plain)
        }
        runCatching {
            context.startActivity(Intent.createChooser(shareIntent, "Share note"))
        }
    }

    BackHandler(enabled = !leaving) {
        if (formatPanelOpen) {
            closeFormatPanel(restoreKeyboard = false)
        } else {
            handleBackToList()
        }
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
                scope.launch { flushAndSave() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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

    // Clear canvas: NO in-note sync/offline notices (list-only 4B micro-pill handles escalation).
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        // Full-bleed editor canvas scrolling behind floating top bar and floating format pill
        if (note.decryptFailed) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = NotesIcons.Lock,
                        contentDescription = null,
                        tint = colors.destructive,
                        modifier = Modifier.size(30.dp),
                    )
                    Text(
                        text = "This note is encrypted with a different key.\nOpen Settings from the notes list to enter your recovery code.",
                        color = colors.mutedForeground,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            val bottomInset = when {
                formatPanelOpen -> 268.dp
                showFormatPill -> 86.dp
                else -> 56.dp
            }
            SegmentEditorView(
                document = initialDocument,
                controller = controller,
                colors = colors,
                reduceMotion = reduceMotion,
                blockSpacingEnabled = blockSpacingEnabled,
                topInsetDp = 76.dp,
                bottomInsetDp = bottomInset,
                onContentDirty = {
                    hasLocalEdits = true
                    dirtyToken++
                },
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .imePadding(),
            )
        }

        // Soft fade scrim behind floating top controls
        ChromeTopScrim(
            height = 96.dp,
            backgroundColor = colors.background,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding(),
        )

        // Floating Editor Top Bar: [ < ] [ ↶ ] [ ↷? ]  ...  [ Share | ••• ] [ ✓? ]
        // Pin / Unpin lives inside ••• per Adam's final call.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ChromeMetrics.GroupGap - 4.dp),
            ) {
                ChromeCircleButton(
                    label = "Back to notes",
                    icon = NotesIcons.ChevronLeft,
                    onClick = { handleBackToList() },
                )
                if (!note.decryptFailed) {
                    ChromeCircleButton(
                        label = "Undo",
                        icon = NotesIcons.Undo,
                        enabled = canUndo,
                        onClick = { controller.undo() },
                    )
                    if (canRedo) {
                        ChromeCircleButton(
                            label = "Redo",
                            icon = NotesIcons.Redo,
                            onClick = { controller.redo() },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ChromeMetrics.GroupGap - 4.dp),
            ) {
                Box {
                    ChromeCapsule {
                        if (!note.decryptFailed) {
                            ChromeCircleButton(
                                label = "Share this note",
                                icon = NotesIcons.Share,
                                inCapsule = true,
                                onClick = { sharePlainText() },
                            )
                        }
                        ChromeCircleButton(
                            label = "Note options",
                            icon = NotesIcons.MoreHorizontal,
                            inCapsule = true,
                            onClick = { menuOpen = true },
                        )
                    }

                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = colors.popover,
                    ) {
                        if (!note.decryptFailed) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (note.isPinned) "Unpin" else "Pin",
                                        color = colors.popoverForeground,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (note.isPinned) NotesIcons.PinOff else NotesIcons.Pin,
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
                            HorizontalDivider(
                                color = colors.border.copy(alpha = 0.7f),
                                thickness = 0.5.dp,
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Delete", color = colors.destructive) },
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
                                onNavigateBack()
                            },
                        )
                    }
                }

                if (!note.decryptFailed && showDone) {
                    ChromeCircleButton(
                        label = "Done editing",
                        icon = NotesIcons.Check,
                        variant = ChromeButtonVariant.ACCENT,
                        onClick = {
                            if (formatPanelOpen) {
                                closeFormatPanel(restoreKeyboard = false)
                            } else {
                                controller.dismissKeyboard()
                            }
                        },
                    )
                }
            }
        }

        // Floating 48dp Format Pill above keyboard
        if (!note.decryptFailed) {
            AnimatedVisibility(
                visible = showFormatPill,
                enter = if (reduceMotion) fadeIn(androidx.compose.animation.core.snap()) else fadeIn() + slideInVertically { it / 2 },
                exit = if (reduceMotion) fadeOut(androidx.compose.animation.core.snap()) else fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .imePadding()
                    .navigationBarsPadding(),
            ) {
                FloatingFormatPill(
                    styleState = styleState,
                    lastUsedListKind = lastUsedListKind,
                    activeHue = styleState.activeHighlightHue ?: activeHue,
                    onOpenPanel = { openFormatPanel() },
                    onToggleBold = { controller.toggleBold() },
                    onToggleItalic = { controller.toggleItalic() },
                    onToggleUnderline = { controller.toggleUnderline() },
                    onToggleStrike = { controller.toggleStrike() },
                    onToggleHighlight = { controller.toggleHighlight(activeHue) },
                    onPickHue = { hue ->
                        onSelectHue(hue)
                        controller.applyHighlight(hue)
                    },
                    onToggleList = { kind ->
                        onRememberListKind(kind)
                        controller.toggleList(kind)
                    },
                    onIndent = { controller.indentList() },
                    onOutdent = { controller.outdentList() },
                    onToggleQuote = { controller.setBlockStyle(if (styleState.quote) "p" else "blockquote") },
                    onToggleInlineCode = { controller.toggleInlineCode() },
                )
            }

            // 36dp-rounded Aa Format Panel replacing keyboard without dropping selection
            AnimatedVisibility(
                visible = formatPanelOpen,
                enter = if (reduceMotion) fadeIn(androidx.compose.animation.core.snap()) else slideInVertically { it },
                exit = if (reduceMotion) fadeOut(androidx.compose.animation.core.snap()) else slideOutVertically { it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding(),
            ) {
                FormatPanel(
                    styleState = styleState,
                    activeHue = styleState.activeHighlightHue ?: activeHue,
                    onBlockStyle = { controller.setBlockStyle(it) },
                    onToggleBold = { controller.toggleBold() },
                    onToggleItalic = { controller.toggleItalic() },
                    onToggleUnderline = { controller.toggleUnderline() },
                    onToggleStrike = { controller.toggleStrike() },
                    onToggleHighlight = { controller.toggleHighlight(activeHue) },
                    onPickHue = { hue ->
                        onSelectHue(hue)
                        controller.applyHighlight(hue)
                    },
                    onToggleList = { kind ->
                        onRememberListKind(kind)
                        controller.toggleList(kind)
                    },
                    onOutdent = { controller.outdentList() },
                    onIndent = { controller.indentList() },
                    onToggleQuote = { controller.setBlockStyle(if (styleState.quote) "p" else "blockquote") },
                    onClose = { closeFormatPanel(restoreKeyboard = true) },
                )
            }
        }
    }
}
