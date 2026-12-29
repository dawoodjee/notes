package com.adawoodjee.notes.poc

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.folder.FolderSelection
import com.adawoodjee.notes.core.folder.FolderTree
import com.adawoodjee.notes.data.db.toFolderItem
import com.adawoodjee.notes.data.security.AuthSession
import com.adawoodjee.notes.data.sync.RemoteKeyState
import com.adawoodjee.notes.data.sync.SyncNoticePolicy
import com.adawoodjee.notes.poc.editor.HighlightHue
import com.adawoodjee.notes.poc.editor.HighlightPalette
import com.adawoodjee.notes.poc.ui.editor.NoteEditorScreen
import com.adawoodjee.notes.poc.ui.folders.FoldersScreen
import com.adawoodjee.notes.poc.ui.getInitials
import com.adawoodjee.notes.poc.ui.list.NotesListScreen
import com.adawoodjee.notes.poc.ui.list.RecentlyDeletedScreen
import com.adawoodjee.notes.poc.ui.sync.AboutSheet
import com.adawoodjee.notes.poc.ui.sync.SyncSheet
import com.adawoodjee.notes.poc.ui.theme.AppearanceMode
import com.adawoodjee.notes.poc.ui.theme.NotesTheme
import com.adawoodjee.notes.poc.ui.theme.ThemePreset
import com.adawoodjee.notes.poc.ui.theme.UiPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class MainActivity : ComponentActivity() {
    private val app: NotesApplication
        get() = application as NotesApplication

    private lateinit var uiPrefs: UiPreferences

    private val searchQuery = MutableStateFlow("")
    private val selectedNoteId = MutableStateFlow<String?>(null)
    private var selectedNoteUndoHistory by mutableStateOf<String?>(null)
    private var showFoldersScreen by mutableStateOf(false)
    private var folderSelection by mutableStateOf<FolderSelection>(FolderSelection.AllNotes)

    private var showSyncSheet by mutableStateOf(false)
    private var showAboutSheet by mutableStateOf(false)
    private var expandIssuesOnOpen by mutableStateOf(false)
    private var themePreset by mutableStateOf(ThemePreset.MOSS)
    private var appearanceMode by mutableStateOf(AppearanceMode.SYSTEM)
    private var showSyncNotices by mutableStateOf(false)
    private var blockSpacingEnabled by mutableStateOf(true)
    private var lastUsedListKind by mutableStateOf("checkbox")
    private var activeHue by mutableStateOf(HighlightPalette.DEFAULT_HUE)
    private var currentSession by mutableStateOf<AuthSession?>(null)
    private var keyState by mutableStateOf<RemoteKeyState?>(null)
    private var generatedRecoveryCode by mutableStateOf<String?>(null)
    private var syncMessage by mutableStateOf<String?>(null)
    private var syncBusy by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        uiPrefs = UiPreferences(this)
        themePreset = uiPrefs.themePreset
        appearanceMode = uiPrefs.appearanceMode
        showSyncNotices = uiPrefs.showSyncNotices
        blockSpacingEnabled = uiPrefs.blockSpacingEnabled
        lastUsedListKind = uiPrefs.lastUsedListKind
        activeHue = HighlightHue.entries.firstOrNull { it.key == uiPrefs.lastHighlightHueKey }
            ?: HighlightPalette.DEFAULT_HUE
        currentSession = app.vault.getSession()

        val allActiveNotesFlow = app.repository.observeActiveNotes()
            .stateIn(lifecycleScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val trashedNotesFlow = app.repository.observeTrashedNotes()
            .stateIn(lifecycleScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val searchResultsFlow = searchQuery
            .flatMapLatest { query ->
                if (query.isBlank()) flowOf(emptyList()) else app.repository.searchNotes(query)
            }
            .stateIn(lifecycleScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val foldersFlow = app.repository.observeFolders()
            .stateIn(lifecycleScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val selectedNoteFlow = selectedNoteId
            .flatMapLatest { id ->
                if (id == null) flowOf(null) else app.repository.observeNote(id)
            }
            .stateIn(lifecycleScope, SharingStarted.WhileSubscribed(5_000), null)

        val issuesFlow = app.repository.observeSyncIssues()
            .stateIn(lifecycleScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        handleAuthDeepLink(intent)
        lifecycleScope.launch(Dispatchers.IO) {
            app.repository.purgeExpiredTrash(30L)
        }

        setContent {
            val allActiveNotes by allActiveNotesFlow.collectAsState()
            val trashedNotes by trashedNotesFlow.collectAsState()
            val searchResults by searchResultsFlow.collectAsState()
            val folderEntities by foldersFlow.collectAsState()
            val query by searchQuery.collectAsState()
            val selectedId by selectedNoteId.collectAsState()
            val selectedNote by selectedNoteFlow.collectAsState()
            val syncStatus by app.repository.syncStatus.collectAsState()
            val issues by issuesFlow.collectAsState()

            val folderItems = remember(folderEntities) { folderEntities.map { it.toFolderItem() } }
            val ownNoteCounts = remember(allActiveNotes) {
                val map = HashMap<String, Int>()
                for (note in allActiveNotes) {
                    val fid = note.folderId ?: continue
                    map[fid] = (map[fid] ?: 0) + 1
                }
                map
            }
            val folderTree = remember(folderItems, ownNoteCounts) {
                FolderTree.buildTree(folderItems, ownNoteCounts)
            }
            val excludedFolderIds = remember(folderItems) {
                folderItems.filter { !it.includeInNotes }.mapTo(HashSet()) { it.id }
            }
            val allNotesVisible = remember(allActiveNotes, excludedFolderIds) {
                allActiveNotes.filter { it.folderId == null || it.folderId !in excludedFolderIds }
            }

            val currentSelection = folderSelection
            val displayedNotes = remember(query, searchResults, allActiveNotes, allNotesVisible, folderTree, currentSelection) {
                if (query.isNotBlank()) {
                    searchResults
                } else {
                    when (currentSelection) {
                        FolderSelection.AllNotes -> allNotesVisible
                        FolderSelection.RecentlyDeleted -> emptyList()
                        is FolderSelection.Folder -> {
                            val subtree = FolderTree.collectSubtreeIds(folderTree, currentSelection.id).toHashSet()
                            allActiveNotes.filter { it.folderId != null && it.folderId in subtree }
                        }
                    }
                }
            }
            val currentFolder = remember(folderItems, currentSelection) {
                if (currentSelection is FolderSelection.Folder) {
                    folderItems.firstOrNull { it.id == currentSelection.id }
                } else {
                    null
                }
            }
            val folderTitle = when (currentSelection) {
                FolderSelection.AllNotes -> "All Notes"
                FolderSelection.RecentlyDeleted -> "Recently Deleted"
                is FolderSelection.Folder -> currentFolder?.let {
                    if (it.decryptFailed) "Locked folder" else it.name
                } ?: "Notes"
            }
            val groupByDate = currentFolder?.groupByDate ?: true

            val showSyncIssueLed = issues.isNotEmpty() && SyncNoticePolicy.shouldShowListNoticePill(
                issues = issues,
                showSyncNoticesSetting = showSyncNotices,
            )
            val sessionEmail = currentSession?.email
            val initials = remember(sessionEmail) {
                if (!sessionEmail.isNullOrBlank()) getInitials(null, null, sessionEmail) else ""
            }
            val displayName = remember(sessionEmail) {
                sessionEmail?.substringBefore('@')?.takeIf { it.isNotBlank() } ?: sessionEmail.orEmpty()
            }

            NotesTheme(preset = themePreset, appearanceMode = appearanceMode) {
                val openNote = selectedNote
                when {
                    selectedId != null && openNote != null -> {
                        NoteEditorScreen(
                            note = openNote,
                            folders = folderItems,
                            initialUndoHistoryJson = selectedNoteUndoHistory,
                            lastUsedListKind = lastUsedListKind,
                            activeHue = activeHue,
                            blockSpacingEnabled = blockSpacingEnabled,
                            onRememberListKind = { kind ->
                                lastUsedListKind = kind
                                uiPrefs.lastUsedListKind = kind
                            },
                            onSelectHue = { hue ->
                                activeHue = hue
                                uiPrefs.lastHighlightHueKey = hue.key
                            },
                            onSaveBody = { id, html -> app.repository.saveNoteBody(id, html) },
                            onSaveUndoHistory = { id, json -> app.repository.saveUndoHistory(id, json) },
                            onDeleteIfBlank = { id -> app.repository.deleteIfBlank(id) },
                            onMoveNote = { id, targetFolderId ->
                                lifecycleScope.launch(Dispatchers.IO) {
                                    app.repository.moveNotesToFolder(listOf(id), targetFolderId)
                                }
                            },
                            onCreateFolder = { parentId, name ->
                                lifecycleScope.launch(Dispatchers.IO) {
                                    app.repository.createFolder(parentId, name)
                                }
                            },
                            onTogglePin = {
                                lifecycleScope.launch(Dispatchers.IO) {
                                    app.repository.togglePin(openNote.id)
                                }
                            },
                            onTrash = {
                                lifecycleScope.launch(Dispatchers.IO) {
                                    app.repository.trashNote(openNote.id)
                                }
                            },
                            onRestore = {
                                lifecycleScope.launch(Dispatchers.IO) {
                                    app.repository.restoreNote(openNote.id)
                                }
                            },
                            onDeleteForever = {
                                lifecycleScope.launch(Dispatchers.IO) {
                                    app.repository.deleteNotePermanently(openNote.id)
                                }
                            },
                            onNavigateBack = {
                                selectedNoteId.value = null
                                selectedNoteUndoHistory = null
                            },
                        )
                    }

                    showFoldersScreen -> {
                        FoldersScreen(
                            folderTree = folderTree,
                            allNotesCount = allNotesVisible.size,
                            trashCount = trashedNotes.size,
                            currentSelection = currentSelection,
                            sessionEmail = sessionEmail,
                            initials = initials,
                            displayName = displayName,
                            showSyncIssueLed = showSyncIssueLed,
                            onSelectFolder = { sel ->
                                folderSelection = sel
                                searchQuery.value = ""
                                showFoldersScreen = false
                            },
                            onCreateFolder = { parentId, name ->
                                lifecycleScope.launch(Dispatchers.IO) {
                                    app.repository.createFolder(parentId, name)
                                }
                            },
                            onRenameFolder = { folderId, name ->
                                lifecycleScope.launch(Dispatchers.IO) {
                                    app.repository.renameFolder(folderId, name)
                                }
                            },
                            onToggleIncludeInNotes = { folderId ->
                                lifecycleScope.launch(Dispatchers.IO) {
                                    app.repository.toggleFolderIncludeInNotes(folderId)
                                }
                            },
                            onToggleGroupByDate = { folderId ->
                                lifecycleScope.launch(Dispatchers.IO) {
                                    app.repository.toggleFolderGroupByDate(folderId)
                                }
                            },
                            onReorderTopLevelFolder = { folderId, direction ->
                                lifecycleScope.launch(Dispatchers.IO) {
                                    app.repository.reorderTopLevelFolder(folderId, direction)
                                }
                            },
                            onDeleteFolder = { folderId ->
                                lifecycleScope.launch(Dispatchers.IO) {
                                    app.repository.deleteFolderAndTrashNotes(folderId)
                                    if (folderSelection is FolderSelection.Folder &&
                                        (folderSelection as FolderSelection.Folder).id == folderId
                                    ) {
                                        folderSelection = FolderSelection.AllNotes
                                    }
                                }
                            },
                            onOpenSync = { expandIssues ->
                                syncMessage = null
                                expandIssuesOnOpen = expandIssues
                                showSyncSheet = true
                                refreshKeyStateIfSignedIn()
                            },
                            onOpenSettings = {
                                syncMessage = null
                                expandIssuesOnOpen = false
                                showSyncSheet = true
                                refreshKeyStateIfSignedIn()
                            },
                            onOpenAbout = { showAboutSheet = true },
                        )
                    }

                    currentSelection == FolderSelection.RecentlyDeleted -> {
                        RecentlyDeletedScreen(
                            notes = trashedNotes,
                            onBackToFolders = { showFoldersScreen = true },
                            onOpenNote = ::openNoteWithUndoHistory,
                            onRestoreNote = { id ->
                                lifecycleScope.launch(Dispatchers.IO) {
                                    app.repository.restoreNote(id)
                                }
                            },
                            onDeletePermanently = { id ->
                                lifecycleScope.launch(Dispatchers.IO) {
                                    app.repository.deleteNotePermanently(id)
                                }
                            },
                            onEmptyTrash = {
                                lifecycleScope.launch(Dispatchers.IO) {
                                    app.repository.emptyTrash()
                                }
                            },
                        )
                    }

                    else -> {
                        NotesListScreen(
                            notes = displayedNotes,
                            folderTitle = folderTitle,
                            selection = currentSelection,
                            folders = folderItems,
                            groupByDate = groupByDate,
                            searchQuery = query,
                            sessionEmail = sessionEmail,
                            showSyncIssueLed = showSyncIssueLed,
                            onOpenFolders = { showFoldersScreen = true },
                            onSearchQueryChange = { searchQuery.value = it },
                            onOpenNote = ::openNoteWithUndoHistory,
                            onCreateNote = {
                                val targetFolderId = (currentSelection as? FolderSelection.Folder)?.id
                                lifecycleScope.launch {
                                    val id = withContext(Dispatchers.IO) {
                                        val createdId = app.repository.createBlankNote()
                                        if (targetFolderId != null) {
                                            app.repository.moveNotesToFolder(listOf(createdId), targetFolderId)
                                        }
                                        createdId
                                    }
                                    selectedNoteUndoHistory = null
                                    selectedNoteId.value = id
                                }
                            },
                            onTogglePin = { id ->
                                lifecycleScope.launch(Dispatchers.IO) {
                                    app.repository.togglePin(id)
                                }
                            },
                            onShareNote = { id -> shareNoteFromList(id) },
                            onDuplicateNote = { id ->
                                lifecycleScope.launch(Dispatchers.IO) {
                                    val duplicatedId = app.repository.duplicateNote(id)
                                    if (duplicatedId != null && currentSession != null && app.vault.hasAdoptedAccountKey()) {
                                        app.syncEngine.syncNow()
                                    }
                                }
                            },
                            onMoveNotes = { ids, targetFolderId ->
                                lifecycleScope.launch(Dispatchers.IO) {
                                    app.repository.moveNotesToFolder(ids, targetFolderId)
                                }
                            },
                            onCreateFolder = { parentId, name ->
                                lifecycleScope.launch(Dispatchers.IO) {
                                    app.repository.createFolder(parentId, name)
                                }
                            },
                            onTrashNote = { id ->
                                lifecycleScope.launch(Dispatchers.IO) {
                                    app.repository.trashNote(id)
                                }
                            },
                            onTrashNotes = { ids ->
                                lifecycleScope.launch(Dispatchers.IO) {
                                    for (id in ids) {
                                        app.repository.trashNote(id)
                                    }
                                }
                            },
                            onOpenSync = { expandIssues ->
                                syncMessage = null
                                expandIssuesOnOpen = expandIssues
                                showSyncSheet = true
                                refreshKeyStateIfSignedIn()
                            },
                            onOpenSettings = {
                                syncMessage = null
                                expandIssuesOnOpen = false
                                showSyncSheet = true
                                refreshKeyStateIfSignedIn()
                            },
                            onOpenAbout = { showAboutSheet = true },
                        )
                    }
                }

                if (showSyncSheet) {
                    SyncSheet(
                        session = currentSession,
                        syncStatus = syncStatus,
                        keyState = keyState,
                        generatedRecoveryCode = generatedRecoveryCode,
                        issues = issues,
                        initialExpandIssues = expandIssuesOnOpen,
                        statusMessage = syncMessage,
                        busy = syncBusy,
                        themePreset = themePreset,
                        appearanceMode = appearanceMode,
                        showSyncNotices = showSyncNotices,
                        blockSpacingEnabled = blockSpacingEnabled,
                        onSelectThemePreset = { preset ->
                            themePreset = preset
                            uiPrefs.themePreset = preset
                        },
                        onSelectAppearanceMode = { mode ->
                            appearanceMode = mode
                            uiPrefs.appearanceMode = mode
                        },
                        onToggleShowSyncNotices = { enabled ->
                            showSyncNotices = enabled
                            uiPrefs.showSyncNotices = enabled
                        },
                        onToggleBlockSpacing = { enabled ->
                            blockSpacingEnabled = enabled
                            uiPrefs.blockSpacingEnabled = enabled
                        },
                        onSendOtp = ::sendOtp,
                        onVerifyOtp = ::verifyOtp,
                        onSignInPassword = ::signInWithPassword,
                        onSetupNewKey = ::setupNewAccountKey,
                        onUnlockWithRecoveryCode = ::unlockWithRecoveryCode,
                        onDismissGeneratedCode = { generatedRecoveryCode = null },
                        onSyncNow = ::triggerSyncNow,
                        onSignOut = ::signOut,
                        onCreateStressNote = ::createStressTestNote,
                        onDismiss = {
                            showSyncSheet = false
                            expandIssuesOnOpen = false
                        },
                    )
                }

                if (showAboutSheet) {
                    AboutSheet(onDismiss = { showAboutSheet = false })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAuthDeepLink(intent)
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch(Dispatchers.IO) {
            app.repository.purgeExpiredTrash(30L)
            if (currentSession != null && app.vault.hasAdoptedAccountKey()) {
                app.syncEngine.syncNow()
            }
        }
    }

    private fun openNoteWithUndoHistory(noteId: String) {
        lifecycleScope.launch {
            val historyJson = withContext(Dispatchers.IO) {
                app.repository.loadUndoHistory(noteId)
            }
            selectedNoteUndoHistory = historyJson
            selectedNoteId.value = noteId
        }
    }

    private fun shareNoteFromList(noteId: String) {
        lifecycleScope.launch {
            val note = withContext(Dispatchers.IO) { app.repository.getNote(noteId) } ?: return@launch
            if (note.decryptFailed) return@launch
            val plain = HtmlCodec.toPlainText(note.bodyHtml)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, plain)
            }
            runCatching { startActivity(Intent.createChooser(intent, "Share note")) }
        }
    }

    private fun handleAuthDeepLink(intent: Intent?) {
        val data = intent?.data ?: return
        val isPocCallback = data.scheme == "notes-poc" && data.host == "auth-callback"
        val isLiveNotesCallback = data.scheme == "notes"
        if (!isPocCallback && !isLiveNotesCallback) return
        val uriString = data.toString()
        lifecycleScope.launch {
            syncBusy = true
            try {
                val session = withContext(Dispatchers.IO) {
                    app.authClient.parseSessionFromDeepLink(uriString)
                }
                if (session == null) {
                    syncMessage = "Sign-in link expired or invalid. Try again."
                    showSyncSheet = true
                    return@launch
                }
                onAuthenticated(session)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                syncMessage = e.message ?: "Couldn't complete sign-in."
                showSyncSheet = true
            } finally {
                syncBusy = false
                intent.data = null
            }
        }
    }

    private fun sendOtp(email: String) {
        val redirect = if (BuildConfig.IS_DEV_STACK) "notes-poc://auth-callback" else "notes://"
        runSyncAction("Magic link sent. Check your email.") {
            app.authClient.sendEmailOtp(email = email, redirectTo = redirect)
        }
    }

    private fun verifyOtp(email: String, code: String) {
        lifecycleScope.launch {
            syncBusy = true
            syncMessage = null
            try {
                val session = withContext(Dispatchers.IO) {
                    app.authClient.verifyEmailOtp(email, code)
                }
                onAuthenticated(session)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                syncMessage = e.message ?: "Invalid code."
            } finally {
                syncBusy = false
            }
        }
    }

    private fun signInWithPassword(email: String, password: String) {
        lifecycleScope.launch {
            syncBusy = true
            syncMessage = null
            try {
                val session = withContext(Dispatchers.IO) {
                    app.authClient.signInWithPassword(email, password)
                }
                onAuthenticated(session)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                syncMessage = e.message ?: "Sign-in failed."
            } finally {
                syncBusy = false
            }
        }
    }

    private suspend fun onAuthenticated(session: AuthSession) {
        app.vault.setSession(session)
        currentSession = session
        val state = withContext(Dispatchers.IO) {
            app.syncEngine.checkRemoteKeyState()
        }
        keyState = state
        when (state) {
            RemoteKeyState.MatchesLocal -> {
                syncMessage = "Signed in. Syncing notes…"
                withContext(Dispatchers.IO) {
                    app.syncEngine.syncNow()
                }
            }
            RemoteKeyState.None -> {
                syncMessage = "Signed in. Create a recovery code to start syncing."
                showSyncSheet = true
            }
            is RemoteKeyState.NeedsRecoveryCode -> {
                syncMessage = "Enter your recovery code to unlock existing notes."
                showSyncSheet = true
            }
        }
    }

    private fun refreshKeyStateIfSignedIn() {
        if (currentSession == null) return
        lifecycleScope.launch {
            try {
                keyState = withContext(Dispatchers.IO) {
                    app.syncEngine.checkRemoteKeyState()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep existing state while offline.
            }
        }
    }

    private fun setupNewAccountKey() {
        lifecycleScope.launch {
            syncBusy = true
            syncMessage = null
            try {
                val code = withContext(Dispatchers.IO) {
                    app.syncEngine.setupNewAccountKey()
                }
                generatedRecoveryCode = code
                keyState = RemoteKeyState.MatchesLocal
                withContext(Dispatchers.IO) {
                    app.syncEngine.syncNow()
                }
                syncMessage = "Recovery code created. Save it somewhere safe."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                syncMessage = e.message ?: "Couldn't create recovery code."
            } finally {
                syncBusy = false
            }
        }
    }

    private fun unlockWithRecoveryCode(code: String) {
        lifecycleScope.launch {
            syncBusy = true
            syncMessage = null
            try {
                val result = withContext(Dispatchers.IO) {
                    app.syncEngine.unlockWithRecoveryCode(code)
                }
                result.onSuccess {
                    keyState = RemoteKeyState.MatchesLocal
                    syncMessage = "Unlocked and synced."
                }.onFailure { err ->
                    syncMessage = err.message ?: "That recovery code didn't match."
                }
            } finally {
                syncBusy = false
            }
        }
    }

    private fun triggerSyncNow() {
        runSyncAction(null) {
            app.syncEngine.syncNow()
        }
    }

    private fun signOut() {
        app.vault.clearSessionAndAccountKey()
        lifecycleScope.launch(Dispatchers.IO) {
            app.repository.clearAllUndoHistory()
        }
        currentSession = null
        keyState = null
        generatedRecoveryCode = null
        syncMessage = "Signed out. Local notes remain on this device."
    }

    private fun createStressTestNote() {
        lifecycleScope.launch {
            syncBusy = true
            try {
                val id = withContext(Dispatchers.IO) {
                    app.repository.createStressTestNote(5000)
                }
                showSyncSheet = false
                selectedNoteUndoHistory = null
                selectedNoteId.value = id
            } finally {
                syncBusy = false
            }
        }
    }

    private fun runSyncAction(successMessage: String?, block: suspend () -> Unit) {
        lifecycleScope.launch {
            syncBusy = true
            syncMessage = null
            try {
                withContext(Dispatchers.IO) { block() }
                if (successMessage != null) syncMessage = successMessage
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                syncMessage = e.message ?: "Something went wrong."
            } finally {
                syncBusy = false
            }
        }
    }
}
