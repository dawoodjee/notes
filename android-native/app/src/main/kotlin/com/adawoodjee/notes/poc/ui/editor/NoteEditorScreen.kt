package com.adawoodjee.notes.poc.ui.editor

import androidx.lifecycle.withResumed
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.adawoodjee.notes.data.db.commitVoice
import com.adawoodjee.notes.poc.NotesApplication
import com.adawoodjee.notes.poc.editor.prepareVoice
import com.adawoodjee.notes.poc.editor.voiceAnchor
import com.adawoodjee.notes.poc.ui.voice.VoiceButton
import com.adawoodjee.notes.poc.ui.voice.VoiceControls
import com.adawoodjee.notes.poc.ui.voice.ModelDialog
import com.adawoodjee.notes.poc.voice.VoiceModels
import com.adawoodjee.notes.poc.voice.VoiceSession
import com.adawoodjee.notes.poc.work.SyncRetryWorker
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import com.adawoodjee.notes.core.images.NoteImage
import com.adawoodjee.notes.data.images.ImagesWaiting
import com.adawoodjee.notes.poc.editor.NotePictures
import com.adawoodjee.notes.poc.editor.TappedPicture
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.positionChange
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.adawoodjee.notes.core.document.FindMatch
import com.adawoodjee.notes.core.document.FindReplace
import com.adawoodjee.notes.core.document.HtmlCodec
import androidx.compose.ui.res.stringResource
import com.adawoodjee.notes.poc.R
import com.adawoodjee.notes.poc.editor.layoutKey
import com.adawoodjee.notes.core.document.NoteDocument
import com.adawoodjee.notes.poc.editor.toEditorStyleColors
import com.adawoodjee.notes.core.folder.FolderItem
import com.adawoodjee.notes.core.folder.SharedFolderState
import com.adawoodjee.notes.data.db.NoteEntity
import com.adawoodjee.notes.data.db.SyncState
import com.adawoodjee.notes.poc.editor.HighlightHue
import com.adawoodjee.notes.poc.editor.SegmentEditorController
import com.adawoodjee.notes.poc.editor.SegmentEditorView
import com.adawoodjee.notes.poc.editor.openEditorLink
import com.adawoodjee.notes.poc.editor.TappedLink
import com.adawoodjee.notes.poc.ui.components.ChromeButtonVariant
import com.adawoodjee.notes.poc.ui.components.NotesTopBar
import com.adawoodjee.notes.poc.ui.components.ChromeCircleButton
import com.adawoodjee.notes.poc.ui.components.ChromeMetrics
import com.adawoodjee.notes.poc.ui.components.NotesIcons
import com.adawoodjee.notes.poc.ui.folders.FolderPickerSheet
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

private const val AUTOSAVE_IDLE_MS = 1000L

private val TappedPictureSaver = listSaver<TappedPicture?, Any?>(
    save = { it?.run { listOf(segmentId, at, image.id, image.alt, image.width, image.height) }.orEmpty() },
    restore = {
        if (it.isEmpty()) null else TappedPicture(it[0] as String?, it[1] as Int,
            NoteImage(it[2] as String, it[3] as String, it[4] as Int, it[5] as Int))
    },
)

@Composable
fun NoteEditorScreen(
    note: NoteEntity,
    folders: List<FolderItem>,
    initialUndoHistoryJson: String?,
    lastUsedListKind: String,
    activeHue: HighlightHue,
    blockSpacingEnabled: Boolean = true,
    onRememberListKind: (String) -> Unit,
    onSelectHue: (HighlightHue) -> Unit,
    onSaveBody: suspend (noteId: String, bodyHtml: String) -> Unit,
    onSaveUndoHistory: suspend (noteId: String, historyJson: String) -> Unit,
    onDeleteIfBlank: suspend (noteId: String) -> Unit,
    onMoveNote: (noteId: String, folderId: String?) -> Unit,
    onCreateFolder: (parentId: String?, name: String) -> Unit,
    onTogglePin: () -> Unit,
    onTrash: suspend () -> Unit,
    onRestore: (() -> Unit)? = null,
    onDeleteForever: (() -> Unit)? = null,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    focusNewNote: Boolean = false,
    showMidnightHeaderIcon: Boolean = false,
    isMidnightActive: Boolean = false,
    onToggleMidnight: () -> Unit = {},
) {
    val colors = NotesThemeTokens.colors
    val reduceMotion = NotesThemeTokens.reduceMotion
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val controller = remember(note.id) { SegmentEditorController() }
    var loaded by remember(note.id) {
        mutableStateOf(if (note.bodyHtml.length < 32_768) NoteDocument.fromHtml(note.bodyHtml) else null)
    }
    var historyForMount by remember(note.id) { mutableStateOf(initialUndoHistoryJson) }
    val initialDocument = loaded
    if (initialDocument == null) {
        BackHandler(onBack = onNavigateBack)
        LaunchedEffect(note.id, note.bodyHtml) {
            loaded = controller.prepareDocument(note.bodyHtml, colors.toEditorStyleColors(density.density), blockSpacingEnabled)
        }
        Box(modifier.fillMaxSize().background(colors.background).statusBarsPadding()) {
            NotesTopBar {
                ChromeCircleButton(label = "Back", icon = NotesIcons.ChevronLeft, onClick = onNavigateBack)
            }
            com.adawoodjee.notes.poc.ui.components.EmptySmileWatermark(loading = true)
        }
        return
    }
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
    var movingNote by remember(note.id) { mutableStateOf(false) }
    var activeLink by remember(note.id) { mutableStateOf<TappedLink?>(null) }
    var leaving by remember(note.id) { mutableStateOf(false) }

    val app = context.applicationContext as? NotesApplication
    val voice = remember(note.id, note.isTrashed, note.decryptFailed) {
        if (note.isTrashed || note.decryptFailed || app == null) null
        else VoiceSession(context, app.database.noteDao(), scope)
    }
    LaunchedEffect(voice) { voice?.restore(note.id) }

    val canEditPictures = !note.isTrashed && !note.decryptFailed
    val preferences = remember { com.adawoodjee.notes.poc.ui.theme.UiPreferences(context) }
    var pictureNotice by remember(note.id) { mutableStateOf(false) }
    var addedPictures by remember(note.id) { mutableStateOf(false) }
    // Kept as plain values, so turning the phone doesn't close the picture.
    var openPicture by rememberSaveable(note.id, stateSaver = TappedPictureSaver) { mutableStateOf<TappedPicture?>(null) }
    val pictures = remember(note.id) {
        app?.let {
            PictureAdder(context, it.images, scope, onAdded = {
                addedPictures = true
                if (!preferences.pictureNoticeShown) pictureNotice = true
            }, onTrouble = { message -> Toast.makeText(context, message, Toast.LENGTH_LONG).show() })
        }
    }
    val choosePictures = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        controller.voiceEditor()?.let { pictures?.add(it, uris) }
    }
    if (app != null) {
        LaunchedEffect(controller) {
            app.images.changes.collect {
                NotePictures.arrived()
                controller.redrawPictures()
            }
        }
        if (addedPictures) LaunchedEffect(Unit) {
            app.imageSync.waiting.collect { reason ->
                val message = when (reason) {
                    ImagesWaiting.FULL -> R.string.picture_full
                    ImagesWaiting.NOT_SET_UP -> R.string.picture_unavailable
                    else -> return@collect
                }
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        }
    }
    LaunchedEffect(voice?.error) {
        if (voice?.draft == null) voice?.error?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }

    // Find & Replace state (hides Format Pill / Format Panel while open)
    var findOpen by remember(note.id) { mutableStateOf(false) }
    var findQuery by remember(note.id) { mutableStateOf("") }
    var replacement by remember(note.id) { mutableStateOf("") }
    var replaceOpen by remember(note.id) { mutableStateOf(false) }
    var findMatches by remember(note.id) { mutableStateOf<List<FindMatch>>(emptyList()) }
    var currentMatchIndex by remember(note.id) { mutableIntStateOf(-1) }

    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val showDone = !findOpen && (editorFocused || formatPanelOpen || imeVisible)
    val showFormatPill = voice?.draft == null && !note.decryptFailed && !findOpen && (editorFocused || imeVisible) && !formatPanelOpen

    fun refreshFindMatches(targetQuery: String, jumpToFirst: Boolean) {
        val text = controller.getPlainText()
        val matches = FindReplace.findMatches(text, targetQuery)
        findMatches = matches
        val nextIndex = when {
            matches.isEmpty() -> -1
            jumpToFirst -> 0
            currentMatchIndex in matches.indices -> currentMatchIndex
            else -> -1
        }
        currentMatchIndex = nextIndex
        controller.setFindMatches(matches, nextIndex)
        if (jumpToFirst && nextIndex >= 0) {
            controller.scrollToFindMatch(matches[nextIndex])
        }
    }

    fun stepFindMatch(direction: Int) {
        if (findMatches.isEmpty()) return
        val next = FindReplace.stepMatch(currentMatchIndex, findMatches.size, direction)
        currentMatchIndex = next
        controller.setFindMatches(findMatches, next)
        if (next in findMatches.indices) {
            controller.scrollToFindMatch(findMatches[next])
        }
    }

    fun closeFind() {
        findOpen = false
        replaceOpen = false
        findQuery = ""
        findMatches = emptyList()
        currentMatchIndex = -1
        controller.clearFindMatches()
    }

    fun runReplace(occurrence: Int?) {
        if (findQuery.isEmpty() || note.decryptFailed) return
        val currentHtml = controller.flushHtmlNow()
        val result = FindReplace.replaceInHtml(currentHtml, findQuery, replacement, occurrence)
        if (result.count == 0) return
        controller.replaceDocumentHtml(result.html)
        hasLocalEdits = true
        dirtyToken++
        currentMatchIndex = -1
        refreshFindMatches(findQuery, jumpToFirst = false)
    }

    val saveMutex = remember(note.id) { Mutex() }

    var savedHistoryRevision by remember(note.id) { mutableStateOf<Any?>(null) }

    var failure by remember(note.id) { mutableStateOf<Int?>(null) }

    suspend fun flushAndSave(): Boolean = saveMutex.withLock {
        if (note.decryptFailed) {
            if (hasLocalEdits) failure = R.string.editor_save_failed
            return@withLock !hasLocalEdits
        }
        try {
            if (hasLocalEdits) {
                val revision = dirtyToken
                val html = controller.flushHtmlNow()
                if (html != lastSavedHtml) {
                    withContext(Dispatchers.IO + NonCancellable) { onSaveBody(note.id, html) }
                    lastSavedHtml = HtmlCodec.toEnrichedHtml(html)
                }
                if (dirtyToken == revision) hasLocalEdits = false
            }
            if (failure == R.string.editor_save_failed) failure = null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failure = R.string.editor_save_failed
            return@withLock false
        }
        // Undo persistence is independent of the durable body. Retry it on the next flush.
        try {
            val history = controller.captureUndoHistory()
            if (history != null && history.revision != savedHistoryRevision &&
                (lastSavedHtml != note.bodyHtml || canUndo || canRedo)) {
                withContext(Dispatchers.IO + NonCancellable) { onSaveUndoHistory(note.id, history.encode()) }
                savedHistoryRevision = history.revision
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            savedHistoryRevision = null
        }
        true
    }

    fun beginVoice() {
        if (voice == null || voice.busy || leaving) return
        if (voice.draft != null) {
            voice.resume()
            return
        }
        val anchor = controller.voiceAnchor(note.id, appendIfUnfocused = true)
        if (anchor == null) {
            Toast.makeText(context, R.string.voice_target, Toast.LENGTH_SHORT).show()
            return
        }
        controller.dismissKeyboard()
        scope.launch {
            if (flushAndSave() && !leaving) voice.begin(anchor)
        }
    }

    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            scope.launch {
                lifecycleOwner.lifecycle.withResumed { beginVoice() }
            }
        } else Toast.makeText(context, R.string.local_dictation_permission, Toast.LENGTH_LONG).show()
    }
    fun startListening() {
        val permission = android.Manifest.permission.RECORD_AUDIO
        if (voice?.recording == true) voice.pause()
        else if (context.checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED) beginVoice()
        else microphone.launch(permission)
    }

    var modelDialog by remember(note.id) { mutableStateOf(false) }
    fun toggleVoice() {
        if (voice?.recording == true || VoiceModels.ready(context)) startListening()
        else modelDialog = true
    }
    if (modelDialog) {
        ModelDialog(onDismiss = { modelDialog = false }, onStart = {
            modelDialog = false
            startListening()
        })
    }

    LaunchedEffect(voice?.request) {
        val row = voice?.request ?: return@LaunchedEffect
        if (app == null || leaving) return@LaunchedEffect voice.failed()
        leaving = true
        try {
            controller.dismissKeyboard()
            if (!flushAndSave() || hasLocalEdits) return@LaunchedEffect voice.failed()
            val edit = controller.prepareVoice(row, row.transcript, voice.useCursor)
            if (edit == null) {
                if (voice.useCursor) {
                    voice.failed()
                    Toast.makeText(context, R.string.voice_target, Toast.LENGTH_SHORT).show()
                } else voice.changed()
                return@LaunchedEffect
            }
            saveMutex.withLock {
                withContext(NonCancellable) {
                    voice.consume {
                        app.database.commitVoice(row, lastSavedHtml) {
                            app.repository.saveNoteBody(note.id, edit.html)
                        }
                    }
                    lastSavedHtml = HtmlCodec.toEnrichedHtml(edit.html)
                    edit.display()
                    hasLocalEdits = false
                    runCatching {
                        if (app.vault.getSession() != null && app.vault.hasAdoptedAccountKey()) {
                            SyncRetryWorker.enqueue(context)
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (voice.draft != null) voice.failed() else onNavigateBack()
        } finally {
            leaving = false
        }
    }
    if (voice?.conflict == true) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { voice.resolve(false) },
            text = { androidx.compose.material3.Text(context.getString(R.string.voice_changed)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { voice.resolve(true) }) {
                    androidx.compose.material3.Text(context.getString(R.string.voice_here))
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { voice.resolve(false) }) {
                    androidx.compose.material3.Text(context.getString(R.string.voice_keep))
                }
            },
        )
    }

    fun leaveEditor(trash: Boolean) {
        if (leaving || voice?.busy == true) return
        if (voice?.recording == true) return voice.pause()
        leaving = true
        controller.dismissKeyboard()
        if (findOpen) closeFind()
        formatPanelOpen = false
        scope.launch {
            try {
                if (voice?.saveBeforeLeaving() == false) return@launch
                pictures?.finish()
                // A keystroke can arrive while an earlier autosave is writing.
                do {
                    if (!flushAndSave()) return@launch
                } while (hasLocalEdits)
                if (trash) {
                    onTrash()
                } else if (!note.decryptFailed && HtmlCodec.isBlankNote(lastSavedHtml)) {
                    withContext(Dispatchers.IO + NonCancellable) { onDeleteIfBlank(note.id) }
                }
                onNavigateBack()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failure = if (trash) R.string.editor_trash_failed else R.string.editor_save_failed
            } finally {
                leaving = false
            }
        }
    }

    fun handleBackToList() = leaveEditor(false)

    fun openFormatPanel() {
        if (findOpen) closeFind()
        controller.setSoftKeyboardHidden(true)
        formatPanelOpen = true
    }

    fun closeFormatPanel(restoreKeyboard: Boolean) {
        formatPanelOpen = false
        if (restoreKeyboard) {
            controller.setSoftKeyboardHidden(false)
        } else {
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

    controller.onPictureTapped = {
        voice?.pause()
        if (formatPanelOpen) closeFormatPanel(restoreKeyboard = false) else controller.dismissKeyboard()
        openPicture = it
    }
    controller.onPicturesReceived = { editor, uris, permission -> pictures?.add(editor, uris, permission) }

    BackHandler {
        when {
            findOpen -> closeFind()
            formatPanelOpen -> closeFormatPanel(restoreKeyboard = false)
            else -> handleBackToList()
        }
    }

    LaunchedEffect(findOpen, findQuery) {
        if (findOpen) {
            refreshFindMatches(findQuery, jumpToFirst = findQuery.isNotEmpty())
        }
    }

    // Debounced 1000ms idle autosave.
    LaunchedEffect(dirtyToken) {
        if (dirtyToken == 0 || note.decryptFailed) return@LaunchedEffect
        delay(AUTOSAVE_IDLE_MS)
        // Dirty notifications are coalesced. The first timer may still fire
        // mid-word. Give active input up to two more seconds, then checkpoint.
        // Back and lifecycle saves always bypass this delay.
        var remaining = 2_000L
        while (remaining > 0 && !controller.typingIdleFor(400L)) {
            delay(100L)
            remaining -= 100L
        }
        flushAndSave()
    }

    // Flush unsaved edits & undo history immediately on app backgrounding — NEVER delete blank notes here!
    DisposableEffect(lifecycleOwner, note.id, voice) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) voice?.foreground()
            if (event == Lifecycle.Event.ON_PAUSE) voice?.background()
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                scope.launch { flushAndSave() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            voice?.destroy()
        }
    }

    // Apply incoming remote updates only when the editor is idle and local row is clean.
    LaunchedEffect(note.serverUpdatedAt, note.bodyHtml, note.syncState, hasLocalEdits, leaving) {
        if (note.decryptFailed) return@LaunchedEffect
        val incomingServerTime = note.serverUpdatedAt ?: return@LaunchedEffect
        if (incomingServerTime == lastSeenServerUpdatedAt) return@LaunchedEffect
        if (note.syncState != SyncState.CLEAN || hasLocalEdits || leaving) return@LaunchedEffect
        if (note.bodyHtml == lastSavedHtml) {
            lastSeenServerUpdatedAt = incomingServerTime
            return@LaunchedEffect
        }
        val incoming = withContext(Dispatchers.Default) { NoteDocument.fromHtml(note.bodyHtml) }
        while (true) {
            if (hasLocalEdits || leaving) return@LaunchedEffect
            if (controller.applyRemoteUpdate(incoming)) break
            delay(250)
        }
        if (incoming.layoutKey() != initialDocument.layoutKey()) {
            loaded = incoming
            historyForMount = null
        }
        lastSavedHtml = note.bodyHtml
        lastSeenServerUpdatedAt = incomingServerTime
        if (findOpen) refreshFindMatches(findQuery, jumpToFirst = false)
    }

    val navigateBack by rememberUpdatedState(::handleBackToList)
    val edgeZonePx = with(density) { 24.dp.toPx() }
    val swipeBackThresholdPx = with(density) { 72.dp.toPx() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .clipToBounds()
            .pointerInput(note.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.position.x >= edgeZonePx) return@awaitEachGesture
                    var dx = 0f
                    var dy = 0f
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed) break
                        val delta = change.positionChange()
                        dx += delta.x
                        dy += delta.y
                        if (abs(dy) > viewConfiguration.touchSlop && abs(dy) >= dx) break
                        if (dx > viewConfiguration.touchSlop && dx >= 2f * abs(dy)) change.consume()
                        if (!change.pressed) {
                            if (dx >= swipeBackThresholdPx && dx >= 2f * abs(dy)) navigateBack()
                            break
                        }
                    }
                }
            },
    ) {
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
            // Measure the dock first. Its tallest child wins while the IME and panel
            // trade places, so the viewport never subtracts both heights.
            Column(Modifier.fillMaxSize().padding(top = ChromeMetrics.TopBarHeight)) {
                if (focusNewNote) {
                    LaunchedEffect(controller) {
                        androidx.compose.runtime.withFrameNanos { }
                        controller.focusNewNote()
                    }
                }
                val dateEnabled = remember(note.id) { com.adawoodjee.notes.poc.ui.theme.UiPreferences(context).showEditDate }
                val editDate = if (dateEnabled && !note.decryptFailed) {
                    remember(note.updatedAt, context.resources.configuration.locales[0]) {
                        runCatching {
                            val local = java.time.OffsetDateTime.parse(note.updatedAt)
                                .atZoneSameInstant(java.time.ZoneId.systemDefault())
                            val locale = context.resources.configuration.locales[0]
                            val day = android.text.format.DateFormat.getBestDateTimePattern(locale, "dMMM")
                            val time = if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
                            local.format(java.time.format.DateTimeFormatter.ofPattern("$day · $time", locale))
                        }.getOrDefault("")
                    }
                } else ""
                androidx.compose.runtime.key(initialDocument.layoutKey()) {
                    SegmentEditorView(
                        document = initialDocument,
                        editDate = editDate,
                        controller = controller,
                        colors = colors,
                        reduceMotion = reduceMotion,
                        blockSpacingEnabled = blockSpacingEnabled,
                        initialUndoHistoryJson = historyForMount,
                        topInsetDp = 0.dp,
                        bottomInsetDp = if (showFormatPill) 76.dp else 16.dp,
                        onContentDirty = {
                            hasLocalEdits = true
                            dirtyToken++
                        },
                        onLinkTapped = { tapped ->
                            voice?.pause()
                            if (formatPanelOpen) closeFormatPanel(restoreKeyboard = false)
                            activeLink = tapped
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clipToBounds(),
                    )
                }
                Box(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.imePadding())
                    if (activeLink == null && voice != null && !findOpen && !formatPanelOpen) {
                        val draft = voice.draft
                        if (draft != null) {
                            VoiceControls(
                                draft.transcript, voice.partial, voice.recording, voice.busy,
                                draft.seconds, voice.error, ::toggleVoice, voice::discard, voice::insert,
                                modifier = Modifier.align(Alignment.BottomCenter),
                                onEdit = voice::edit,
                                preparing = voice.preparing,
                                level = voice.level,
                            )
                        }
                    }
                    // Docked Find & Replace bar (takes Format Pill slot while open)
                    if (findOpen) {
                        FindBar(
                            query = findQuery,
                            onQueryChange = { findQuery = it },
                            replacement = replacement,
                            onReplacementChange = { replacement = it },
                            replaceOpen = replaceOpen,
                            onToggleReplace = { replaceOpen = !replaceOpen },
                            matchCount = findMatches.size,
                            currentMatch = currentMatchIndex,
                            onStep = ::stepFindMatch,
                            onReplaceOne = { runReplace(if (currentMatchIndex < 0) 0 else currentMatchIndex) },
                            onReplaceAll = { runReplace(null) },
                            onClose = ::closeFind,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .imePadding(),
                        )
                    }

                    // 36dp-rounded Aa Format Panel replacing keyboard without dropping selection
                    androidx.compose.animation.AnimatedVisibility(
                        visible = formatPanelOpen,
                        enter = if (reduceMotion) fadeIn(androidx.compose.animation.core.snap()) else slideInVertically { it },
                        exit = if (reduceMotion) fadeOut(androidx.compose.animation.core.snap()) else slideOutVertically { it },
                        modifier = Modifier
                            .align(Alignment.BottomCenter),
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

        NotesTopBar(Modifier.align(Alignment.TopCenter)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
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
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (showMidnightHeaderIcon && !showDone) {
                    ChromeCircleButton(
                        label = if (isMidnightActive) "Exit Midnight mode" else "Switch to Midnight mode",
                        icon = NotesIcons.Moon,
                        variant = if (isMidnightActive) ChromeButtonVariant.ACCENT else ChromeButtonVariant.PLAIN,
                        onClick = onToggleMidnight,
                    )
                }
                if (!note.decryptFailed) {
                    ChromeCircleButton(
                        label = "Share this note",
                        icon = NotesIcons.Share,
                        onClick = { sharePlainText() },
                    )
                }
                Box {
                    ChromeCircleButton(
                        label = "Note options",
                        icon = NotesIcons.MoreHorizontal,
                        onClick = {
                            voice?.pause()
                            menuOpen = true
                        },
                    )

                    DropdownMenu(
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = colors.popover,
                    ) {
                        if (note.isTrashed) {
                            if (onRestore != null) {
                                DropdownMenuItem(
                                    text = { Text("Restore", color = colors.popoverForeground) },
                                    leadingIcon = {
                                        Icon(NotesIcons.RotateCcw, contentDescription = null, tint = colors.popoverForeground, modifier = Modifier.size(18.dp))
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onRestore()
                                        onNavigateBack()
                                    },
                                )
                            }
                            if (onDeleteForever != null) {
                                HorizontalDivider(color = colors.border.copy(alpha = 0.7f), thickness = 0.5.dp)
                                DropdownMenuItem(
                                    text = { Text("Delete Forever", color = colors.destructive) },
                                    leadingIcon = {
                                        Icon(NotesIcons.Trash, contentDescription = null, tint = colors.destructive, modifier = Modifier.size(18.dp))
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onDeleteForever()
                                        onNavigateBack()
                                    },
                                )
                            }
                        } else {
                            if (!note.decryptFailed) {
                                DropdownMenuItem(
                                    text = { Text(if (note.isPinned) "Unpin" else "Pin", color = colors.popoverForeground) },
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
                                DropdownMenuItem(
                                    text = { Text("Find", color = colors.popoverForeground) },
                                    leadingIcon = {
                                        Icon(NotesIcons.Search, contentDescription = null, tint = colors.popoverForeground, modifier = Modifier.size(18.dp))
                                    },
                                    onClick = {
                                        menuOpen = false
                                        formatPanelOpen = false
                                        controller.dismissKeyboard()
                                        findOpen = true
                                        replaceOpen = false
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Move", color = colors.popoverForeground) },
                                    leadingIcon = {
                                        Icon(NotesIcons.FolderInput, contentDescription = null, tint = colors.popoverForeground, modifier = Modifier.size(18.dp))
                                    },
                                    onClick = {
                                        menuOpen = false
                                        controller.dismissKeyboard()
                                        movingNote = true
                                    },
                                )
                                HorizontalDivider(color = colors.border.copy(alpha = 0.7f), thickness = 0.5.dp)
                            }
                            DropdownMenuItem(
                                text = { Text("Delete", color = colors.destructive) },
                                leadingIcon = {
                                    Icon(NotesIcons.Trash, contentDescription = null, tint = colors.destructive, modifier = Modifier.size(18.dp))
                                },
                                onClick = {
                                    menuOpen = false
                                    leaveEditor(true)
                                },
                            )
                        }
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

        // The popup owns this slot immediately, without a fading toolbar underneath.
        if (activeLink == null) androidx.compose.animation.AnimatedVisibility(
            visible = showFormatPill,
            enter = if (reduceMotion) fadeIn(androidx.compose.animation.core.snap()) else fadeIn() + slideInVertically { it / 2 },
            exit = if (reduceMotion) fadeOut(androidx.compose.animation.core.snap()) else fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .imePadding().padding(end = if (voice != null) 56.dp else 0.dp),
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
                onAddPicture = {
                    choosePictures.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
            )
        }

        if (activeLink == null && voice != null && voice.draft == null && !voice.busy && !findOpen && !formatPanelOpen) {
            VoiceButton(::toggleVoice, Modifier.align(Alignment.BottomEnd).imePadding()
                .padding(end = 12.dp, bottom = FormatMetrics.PillAboveKeyboard))
        }
        if (leaving) {
            Box(Modifier.fillMaxSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        .changes.forEach { it.consume() }
                }
            })
        }
        failure?.let { message ->
            androidx.compose.material3.Snackbar(
                modifier = Modifier.align(Alignment.BottomCenter).imePadding().padding(12.dp),
                action = {
                    androidx.compose.material3.TextButton(onClick = {
                        failure = null
                        if (message == R.string.editor_trash_failed) leaveEditor(true)
                        else scope.launch { flushAndSave() }
                    }) { Text(stringResource(R.string.editor_retry)) }
                },
            ) { Text(stringResource(message)) }
        }
        if (pictureNotice && failure == null) {
            androidx.compose.material3.Snackbar(
                modifier = Modifier.align(Alignment.BottomCenter).imePadding().padding(12.dp),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                containerColor = colors.foreground,
                contentColor = colors.background,
                action = {
                    androidx.compose.material3.TextButton(onClick = {
                        preferences.pictureNoticeShown = true
                        pictureNotice = false
                    }) { Text(stringResource(android.R.string.ok), color = colors.background) }
                },
            ) { Text(stringResource(R.string.picture_first)) }
        }
        if (movingNote) {
            FolderPickerSheet(
                label = note.title.ifBlank { "New Note" },
                noteCount = 1,
                folders = folders,
                currentFolderState = SharedFolderState.Uniform(note.folderId),
                onDismiss = { movingNote = false },
                onSelect = { folderId ->
                    onMoveNote(note.id, folderId)
                    movingNote = false
                },
                onCreateFolder = onCreateFolder,
            )
        }

        val tappedLink = activeLink
        if (tappedLink != null) {
            LinkOptionsSheet(
                link = tappedLink,
                canEdit = !note.isTrashed && !note.decryptFailed,
                onCycle = {
                    controller.cycleLink(tappedLink)?.let {
                        activeLink = it
                        hasLocalEdits = true
                        dirtyToken++
                    }
                },
                onRetry = { retried -> controller.retryLinkPreview(retried.url) },
                onOpen = { safeUrl ->
                    activeLink = null
                    openEditorLink(context, safeUrl)
                },
                onCopy = { urlToCopy ->
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText("Link", urlToCopy))
                    Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
                    activeLink = null
                },
                onSaveEdit = { newText, newUrl ->
                    if (controller.updateLink(tappedLink, newText, newUrl)) {
                        hasLocalEdits = true
                        dirtyToken++
                    }
                    activeLink = null
                },
                onRemove = {
                    if (controller.removeLink(tappedLink)) {
                        hasLocalEdits = true
                        dirtyToken++
                    }
                    activeLink = null
                },
                onDismiss = { activeLink = null },
            )
        }
    }
    // Over the whole screen, outside the padding above.
    openPicture?.let { picture ->
        PictureViewer(
            tapped = picture,
            editable = canEditPictures,
            load = { id -> app?.images?.read(id) },
            onClose = { description ->
                if (description != null) controller.changePicture(picture, description)
                openPicture = null
            },
            onRemove = {
                controller.changePicture(picture, null)
                openPicture = null
            },
        )
    }
}
