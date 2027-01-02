package com.adawoodjee.notes.poc

import com.adawoodjee.notes.data.db.ExpoUpgrade
import com.adawoodjee.notes.poc.ui.list.FolderIndex
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.adawoodjee.notes.core.counts.WeeklyCountsDiary
import com.adawoodjee.notes.core.counts.WeeklyDiary
import com.adawoodjee.notes.core.dataio.ExportScope
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.folder.FolderSelection
import com.adawoodjee.notes.core.folder.FolderTree
import com.adawoodjee.notes.core.settings.APPEARANCE_KEY
import com.adawoodjee.notes.core.settings.APP_THEME_KEY
import com.adawoodjee.notes.core.settings.LOCK_SETTINGS_KEY
import com.adawoodjee.notes.core.settings.LockSettings
import com.adawoodjee.notes.core.settings.OLD_APP_THEME_KEY
import com.adawoodjee.notes.core.settings.ThemeChoice
import com.adawoodjee.notes.core.settings.ThemeChoiceName
import com.adawoodjee.notes.core.settings.ThemeScope
import com.adawoodjee.notes.core.settings.WRITING_KEY
import com.adawoodjee.notes.core.settings.WritingSettings
import com.adawoodjee.notes.core.settings.decodeAppearance
import com.adawoodjee.notes.core.settings.decodeLockSettings
import com.adawoodjee.notes.core.settings.decodeThemeChoice
import com.adawoodjee.notes.core.settings.decodeWritingSettings
import com.adawoodjee.notes.core.settings.encodeAppearance
import com.adawoodjee.notes.core.settings.encodeLockSettings
import com.adawoodjee.notes.core.settings.encodeThemeChoice
import com.adawoodjee.notes.core.settings.encodeWritingSettings
import com.adawoodjee.notes.core.settings.resolveEffectiveThemeName
import com.adawoodjee.notes.data.db.UserSettingEntity
import com.adawoodjee.notes.data.db.toFolderItem
import com.adawoodjee.notes.data.security.AuthSession
import com.adawoodjee.notes.data.sync.AccountDeletionStatus
import com.adawoodjee.notes.data.sync.ImportPlacement
import com.adawoodjee.notes.data.sync.RemoteKeyState
import com.adawoodjee.notes.data.sync.SyncNoticePolicy
import com.adawoodjee.notes.data.sync.SyncStatus
import com.adawoodjee.notes.poc.editor.HighlightHue
import com.adawoodjee.notes.poc.editor.HighlightPalette
import com.adawoodjee.notes.poc.ui.editor.NoteEditorScreen
import com.adawoodjee.notes.poc.ui.folders.FoldersScreen
import com.adawoodjee.notes.poc.ui.getInitials
import com.adawoodjee.notes.poc.ui.list.NotesListScreen
import com.adawoodjee.notes.poc.ui.list.RecentlyDeletedScreen
import com.adawoodjee.notes.poc.ui.security.LockScreen
import com.adawoodjee.notes.poc.ui.sync.AboutSheet
import com.adawoodjee.notes.poc.ui.sync.AccountPurgedNoticeDialog
import com.adawoodjee.notes.poc.ui.sync.AccountSheet
import com.adawoodjee.notes.poc.ui.sync.AccountSuspendedOverlay
import com.adawoodjee.notes.poc.ui.sync.SettingsPage
import com.adawoodjee.notes.poc.ui.sync.SettingsSheet
import com.adawoodjee.notes.poc.ui.sync.WeeklyCountsUiState
import com.adawoodjee.notes.poc.ui.theme.AppearanceMode
import com.adawoodjee.notes.poc.ui.theme.MidnightSchedule
import com.adawoodjee.notes.poc.ui.theme.NotesTheme
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens
import com.adawoodjee.notes.poc.ui.theme.ThemePreset
import com.adawoodjee.notes.poc.ui.theme.UiPreferences
import com.adawoodjee.notes.poc.work.SyncRetryWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class MainActivity : AppCompatActivity() {
    private val app: NotesApplication
        get() = application as NotesApplication

    private lateinit var uiPrefs: UiPreferences

    private val searchQuery = MutableStateFlow("")
    private val selectedNoteId = MutableStateFlow<String?>(null)
    private val sessionFlow = MutableStateFlow<AuthSession?>(null)
    private var selectedNoteUndoHistory by mutableStateOf<String?>(null)
    private var expandedFolderIds by mutableStateOf<Set<String>>(emptySet())
    private var newNoteId by mutableStateOf<String?>(null)
    private var pendingNoteOpen: kotlinx.coroutines.Job? = null
    private var showFoldersScreen by mutableStateOf(false)
    private var folderSelection by mutableStateOf<FolderSelection>(FolderSelection.AllNotes)

    private var showSettingsSheet by mutableStateOf(false)
    private var settingsInitialPage by mutableStateOf(SettingsPage.ROOT)
    private var showAccountSheet by mutableStateOf(false)
    private var showAboutSheet by mutableStateOf(false)

    private var themePreset by mutableStateOf(ThemePreset.MOSS)
    private var appearanceMode by mutableStateOf(AppearanceMode.SYSTEM)
    private var themeScopeAllDevices by mutableStateOf(false)
    private var midnightAutoEnabled by mutableStateOf(false)
    private var midnightHeaderIconEnabled by mutableStateOf(true)
    private var isNightWindow by mutableStateOf(false)
    private var showSyncNotices by mutableStateOf(false)
    private var blockSpacingEnabled by mutableStateOf(true)
    private var lastUsedListKind by mutableStateOf("checkbox")
    private var activeHue by mutableStateOf(HighlightPalette.DEFAULT_HUE)

    private var lockEnabled by mutableStateOf(false)
    private var lockAfterMs by mutableLongStateOf(DEFAULT_LOCK_AFTER_MS)
    private var hasPin by mutableStateOf(false)
    private var biometricAvailable by mutableStateOf(false)
    private var isLocked by mutableStateOf(false)
    private var biometricPromptInFlight = false

    private var weeklyDiary by mutableStateOf(WeeklyDiary())
    private var foregroundStartMs: Long = 0L

    private var currentSession by mutableStateOf<AuthSession?>(null)
    private var profileFullName by mutableStateOf<String?>(null)
    private var profileUsername by mutableStateOf<String?>(null)
    private var keyState by mutableStateOf<RemoteKeyState?>(null)
    private var generatedRecoveryCode by mutableStateOf<String?>(null)
    private var syncMessage by mutableStateOf<String?>(null)
    private var dataMessage by mutableStateOf<String?>(null)
    private var deleteError by mutableStateOf<String?>(null)
    private var suspensionError by mutableStateOf<String?>(null)
    private var accountErasedNotice by mutableStateOf(false)
    private var syncBusy by mutableStateOf(false)

    private val lastAppliedSettingTimes = HashMap<String, String>()
    private var pendingExportScope: ExportScope = ExportScope.Everything
    private var pendingImportIntoNewFolder: Boolean = false

    private val exportZipLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            syncBusy = true
            dataMessage = null
            try {
                val summary = withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        app.repository.exportNotesZip(out, pendingExportScope)
                    } ?: error("Could not open the selected file for writing.")
                }
                val skippedPart = if (summary.skippedCount > 0) " (${summary.skippedCount} skipped)" else ""
                dataMessage = "Exported ${summary.noteCount} note${if (summary.noteCount == 1) "" else "s"}" +
                    if (summary.trashedCount > 0) " and ${summary.trashedCount} in Recently Deleted$skippedPart." else "$skippedPart."
                if (summary.missingImages > 0) dataMessage += " " + getString(R.string.picture_missing)
                recordDiaryFeature("files")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                dataMessage = e.message ?: "Export failed."
            } finally {
                syncBusy = false
            }
        }
    }

    private val importZipLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            syncBusy = true
            dataMessage = null
            try {
                val placement = if (pendingImportIntoNewFolder) {
                    ImportPlacement.NEW_FOLDER
                } else {
                    ImportPlacement.ROOT
                }
                val summary = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { input ->
                        app.repository.importNotesZip(input, placement = placement)
                    } ?: error("Could not open the selected archive.")
                }
                val trashPart = if (summary.importedTrashed > 0) ", ${summary.importedTrashed} in Recently Deleted" else ""
                val folderPart = if (summary.createdFolders > 0) ", ${summary.createdFolders} folder${if (summary.createdFolders == 1) "" else "s"}" else ""
                dataMessage = "Imported ${summary.importedNotes} note${if (summary.importedNotes == 1) "" else "s"}$folderPart$trashPart."
                recordDiaryFeature("files")
                if (currentSession != null && app.vault.hasAdoptedAccountKey()) {
                    withContext(Dispatchers.IO) { app.syncEngine.syncNow() }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                dataMessage = e.message ?: "Import failed."
            } finally {
                syncBusy = false
            }
        }
    }

    private var upgrading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_NotesPoc)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (ExpoUpgrade.pending(this)) {
            upgrading = true
            setContent {
                LaunchScreen()
            }
            lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        ExpoUpgrade.run(applicationContext, app.database, app.appLockStorage)
                    }
                    recreate()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    androidx.appcompat.app.AlertDialog.Builder(this@MainActivity)
                        .setTitle("Notes upgrade paused")
                        .setMessage("Your earlier database is intact. Notes couldn’t safely transfer all local changes. Retry or close Notes and contact support before clearing any app data.")
                        .setPositiveButton("Retry") { _, _ -> recreate() }
                        .setNegativeButton("Close") { _, _ -> finish() }
                        .setCancelable(false).show()
                }
            }
            return
        }

        uiPrefs = UiPreferences(this)
        themePreset = uiPrefs.themePreset
        appearanceMode = uiPrefs.appearanceMode
        midnightAutoEnabled = uiPrefs.midnightAutoEnabled
        midnightHeaderIconEnabled = uiPrefs.midnightHeaderIconEnabled
        if (themePreset != ThemePreset.MIDNIGHT) {
            uiPrefs.previousThemePreset = themePreset
        }
        evaluateMidnightSchedule()
        showSyncNotices = uiPrefs.showSyncNotices
        blockSpacingEnabled = uiPrefs.blockSpacingEnabled
        lastUsedListKind = uiPrefs.lastUsedListKind
        activeHue = HighlightHue.entries.firstOrNull { it.key == uiPrefs.lastHighlightHueKey }
            ?: HighlightPalette.DEFAULT_HUE

        val lockStorage = app.appLockStorage
        lockEnabled = lockStorage.lockEnabled
        lockAfterMs = lockStorage.lockAfterMs
        hasPin = lockStorage.hasPin()
        biometricAvailable = isBiometricOrDeviceCredentialAvailable()
        isLocked = lockStorage.shouldLockNow(System.currentTimeMillis(), isColdStart = true)
        accountErasedNotice = lockStorage.erasedNoticePending
        weeklyDiary = WeeklyCountsDiary.decode(lockStorage.weeklyDiaryJson) ?: WeeklyDiary()
        profileFullName = lockStorage.cachedProfileFullName
        profileUsername = lockStorage.cachedProfileUsername

        val initialSession = app.vault.getSession()
        updateSession(initialSession)
        if (initialSession != null) {
            lockStorage.lastSignedInUserId = initialSession.userId
        }

        val folderIndexFlow = combine(app.repository.observeActiveNotes(), app.repository.observeFolders()) { notes, folders ->
            FolderIndex(notes, folders.map { it.toFolderItem() })
        }.flowOn(Dispatchers.Default)
            .stateIn(lifecycleScope, SharingStarted.Eagerly, null)

        val trashedNotesFlow = app.repository.observeTrashedNotes()
            .stateIn(lifecycleScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val searchResultsFlow = searchQuery
            .flatMapLatest { query ->
                if (query.isBlank()) flowOf(query to emptyList())
                else app.repository.searchNotes(query).map { query to it }
            }
            .stateIn(lifecycleScope, SharingStarted.WhileSubscribed(5_000), "" to emptyList())

        val selectedNoteFlow = selectedNoteId
            .flatMapLatest { id ->
                if (id == null) flowOf(null) else app.repository.observeNote(id).map { id to it }
            }
            .stateIn(lifecycleScope, SharingStarted.WhileSubscribed(5_000), null)

        val issuesFlow = app.repository.observeSyncIssues()
            .stateIn(lifecycleScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val userSettingsFlow = sessionFlow
            .flatMapLatest { session ->
                if (session == null) flowOf(emptyList()) else app.repository.observeUserSettings(session.userId)
            }
            .stateIn(lifecycleScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val pendingDeletionFlow = sessionFlow
            .flatMapLatest { session ->
                if (session == null) flowOf(null) else app.repository.observePendingDeletion(session.userId)
            }
            .stateIn(lifecycleScope, SharingStarted.WhileSubscribed(5_000), null)

        val resumeId = if (intent.data == null) uiPrefs.openNoteId(initialSession?.userId) else null
        handleAuthDeepLink(intent)
        lifecycleScope.launch(Dispatchers.IO) {
            app.repository.purgeExpiredTrash(30L)
        }
        if (initialSession != null) {
            refreshProfileIfSignedIn()
        }

        if (isLocked && biometricAvailable) {
            window.decorView.post { launchBiometricPrompt() }
        }

        setContent {
            val index by folderIndexFlow.collectAsState()
            val trashedNotes by trashedNotesFlow.collectAsState()
            val searchResults by searchResultsFlow.collectAsState()
            val query by searchQuery.collectAsState()
            val selectedId by selectedNoteId.collectAsState()
            val result by selectedNoteFlow.collectAsState()
            val selectedNote = result?.takeIf { it.first == selectedId }?.second
            var restoring by remember { mutableStateOf(resumeId != null) }
            // Use the same Room subscription for restoration and editing. A missing
            // emission and a confirmed deletion have different navigation outcomes.
            LaunchedEffect(
                isLocked, currentSession?.userId, selectedId, result?.first,
                selectedNote?.id, selectedNote?.userId, selectedNote?.isTrashed, selectedNote?.decryptFailed,
            ) {
                if (!restoring || isLocked || resumeId == null) return@LaunchedEffect
                val owner = currentSession?.userId
                if (owner != initialSession?.userId) {
                    closeEditor()
                } else if (selectedId != resumeId || result?.first != resumeId) {
                    selectedNoteId.value = resumeId
                    return@LaunchedEffect
                } else if (selectedNote == null || selectedNote.userId != owner ||
                    selectedNote.isTrashed || selectedNote.decryptFailed
                ) {
                    closeEditor()
                } else {
                    selectedNoteUndoHistory = app.repository.loadUndoHistory(resumeId)
                }
                restoring = false
            }
            LaunchedEffect(
                restoring, selectedId, result?.first, selectedNote?.id,
                selectedNote?.isTrashed, selectedNote?.decryptFailed,
            ) {
                if (!restoring && selectedId != null && result?.first == selectedId) {
                    if (selectedNote == null) {
                        closeEditor()
                    } else if (selectedNote.isTrashed || selectedNote.decryptFailed) {
                        uiPrefs.rememberOpenNote(null)
                    } else {
                        uiPrefs.rememberOpenNote(selectedNote.id, currentSession?.userId)
                    }
                }
            }
            val syncStatus by app.repository.syncStatus.collectAsState()
            val issues by issuesFlow.collectAsState()
            val syncedSettings by userSettingsFlow.collectAsState()
            val pendingDeletion by pendingDeletionFlow.collectAsState()

            LaunchedEffect(syncedSettings) {
                applyIncomingSyncedSettings(syncedSettings)
            }

            LaunchedEffect(midnightAutoEnabled, midnightHeaderIconEnabled) {
                while (true) {
                    evaluateMidnightSchedule()
                    kotlinx.coroutines.delay(60_000L)
                }
            }

            LaunchedEffect(syncStatus, currentSession) {
                if ((syncStatus == SyncStatus.Offline || syncStatus is SyncStatus.Error) &&
                    currentSession != null &&
                    app.vault.hasAdoptedAccountKey()
                ) {
                    SyncRetryWorker.enqueue(this@MainActivity)
                }
            }

            val folderItems = index?.folders.orEmpty()
            val folderTree = index?.tree.orEmpty()
            val allNotesVisible = index?.all.orEmpty()
            val folderScrollState = androidx.compose.foundation.lazy.rememberLazyListState()
            val currentSelection = folderSelection
            val selectedFolderId = (currentSelection as? FolderSelection.Folder)?.id
            val currentFolder = index?.byId?.get(selectedFolderId)
            LaunchedEffect(index != null, selectedFolderId, currentFolder) {
                if (index != null && selectedFolderId != null && currentFolder == null) {
                    folderSelection = FolderSelection.AllNotes
                    searchQuery.value = ""
                }
            }
            val browseStates = remember { mutableMapOf<FolderSelection, androidx.compose.foundation.lazy.LazyListState>() }
            val browseState = browseStates.getOrPut(currentSelection) { androidx.compose.foundation.lazy.LazyListState() }
            val resultsState = androidx.compose.runtime.key(query) {
                androidx.compose.foundation.lazy.rememberLazyListState()
            }
            val displayedNotes = when {
                query.isNotBlank() -> searchResults.second.takeIf { searchResults.first == query }.orEmpty()
                selectedFolderId != null -> index?.notesFor(selectedFolderId).orEmpty()
                else -> allNotesVisible
            }
            val preparedSections = when {
                query.isNotBlank() -> null
                selectedFolderId != null -> index?.sections?.get(selectedFolderId).orEmpty()
                else -> index?.allSections.orEmpty()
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
            val initials = remember(profileFullName, profileUsername, sessionEmail) {
                if (!sessionEmail.isNullOrBlank()) getInitials(profileFullName, profileUsername, sessionEmail) else ""
            }
            val displayName = remember(profileFullName, sessionEmail) {
                profileFullName?.takeIf { it.isNotBlank() }
                    ?: sessionEmail?.substringBefore('@')?.takeIf { it.isNotBlank() }
                    ?: sessionEmail.orEmpty()
            }
            val weeklyCountsState = remember(weeklyDiary) {
                val summary = WeeklyCountsDiary.thisWeekHere(weeklyDiary, System.currentTimeMillis())
                WeeklyCountsUiState(
                    enabled = weeklyDiary.choice == "yes",
                    days = summary?.days,
                    time = summary?.time,
                    used = summary?.used,
                )
            }

            val showMidnightHeaderIcon = MidnightSchedule.shouldShowHeaderIcon(
                iconEnabled = midnightHeaderIconEnabled,
                inNightWindow = isNightWindow,
                currentPreset = themePreset,
            )

            NotesTheme(preset = themePreset, appearanceMode = appearanceMode) {
                BackHandler(enabled = selectedId == null && showFoldersScreen) { showFoldersScreen = false }
                BackHandler(enabled = selectedId == null && !showFoldersScreen &&
                    currentSelection != FolderSelection.AllNotes
                ) { openFolders() }
                val openNote = selectedNote
                when {
                    restoring || (index == null && selectedId == null) -> LaunchScreen()
                    selectedId != null && openNote == null -> {
                        BackHandler { closeEditor() }
                        com.adawoodjee.notes.poc.ui.components.EmptySmileWatermark(
                            modifier = Modifier.background(NotesThemeTokens.colors.background),
                            loading = true,
                        )
                    }
                    selectedId != null && openNote != null -> {
                        NoteEditorScreen(
                            note = openNote,
                            focusNewNote = newNoteId == openNote.id,
                            showMidnightHeaderIcon = showMidnightHeaderIcon,
                            isMidnightActive = themePreset == ThemePreset.MIDNIGHT,
                            onToggleMidnight = ::toggleMidnightFromHeader,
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
                            onSaveBody = { id, html ->
                                app.repository.saveNoteBody(id, html)
                                if (app.vault.getSession() != null && app.vault.hasAdoptedAccountKey()) {
                                    SyncRetryWorker.enqueue(this@MainActivity)
                                }
                            },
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
                            onTrash = { check(app.repository.trashNote(openNote.id)) },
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
                            onNavigateBack = ::closeEditor,
                        )
                    }

                    showFoldersScreen -> {
                        FoldersScreen(
                            folderTree = folderTree,
                            scrollState = folderScrollState,
                            expandedIds = expandedFolderIds,
                            onExpandedIdsChange = { expandedFolderIds = it },
                            allNotesCount = allNotesVisible.size,
                            trashCount = trashedNotes.size,
                            currentSelection = currentSelection,
                            sessionEmail = sessionEmail,
                            initials = initials,
                            displayName = displayName,
                            showSyncIssueLed = showSyncIssueLed,
                            onSelectFolder = { sel ->
                                searchQuery.value = ""
                                folderSelection = sel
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
                                val deletedIds = FolderTree.collectSubtreeIds(folderTree, folderId).toSet()
                                lifecycleScope.launch {
                                    withContext(Dispatchers.IO) { app.repository.deleteFolderAndTrashNotes(folderId) }
                                    if ((folderSelection as? FolderSelection.Folder)?.id in deletedIds) {
                                        folderSelection = FolderSelection.AllNotes
                                    }
                                    expandedFolderIds = expandedFolderIds - deletedIds
                                }
                            },
                            onOpenSync = ::handleOpenSync,
                            onOpenSettings = ::handleOpenSettings,
                            onOpenAbout = { showAboutSheet = true },
                        )
                    }

                    currentSelection == FolderSelection.RecentlyDeleted -> {
                        RecentlyDeletedScreen(
                            notes = trashedNotes,
                            onBackToFolders = ::openFolders,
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
                            preparedSections = preparedSections,
                            loading = query.isNotBlank() && query != searchResults.first,
                            listState = if (query.isBlank()) browseState else resultsState,
                            folderTitle = folderTitle,
                            selection = currentSelection,
                            folders = folderItems,
                            groupByDate = groupByDate,
                            searchQuery = query,
                            sessionEmail = sessionEmail,
                            profileFullName = profileFullName,
                            profileUsername = profileUsername,
                            showSyncIssueLed = showSyncIssueLed,
                            onOpenFolders = ::openFolders,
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
                                    newNoteId = id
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
                            onOpenSync = ::handleOpenSync,
                            onOpenSettings = ::handleOpenSettings,
                            onOpenAbout = { showAboutSheet = true },
                            showMidnightHeaderIcon = showMidnightHeaderIcon,
                            isMidnightActive = themePreset == ThemePreset.MIDNIGHT,
                            onToggleMidnight = ::toggleMidnightFromHeader,
                        )
                    }
                }

                if (showAccountSheet) {
                    AccountSheet(
                        session = currentSession,
                        profileFullName = profileFullName,
                        profileUsername = profileUsername,
                        syncStatus = syncStatus,
                        keyState = keyState,
                        generatedRecoveryCode = generatedRecoveryCode,
                        statusMessage = syncMessage,
                        issueCount = issues.size,
                        busy = syncBusy,
                        onSendOtp = ::sendOtp,
                        onVerifyOtp = ::verifyOtp,
                        onSignInPassword = ::signInWithPassword,
                        onSaveProfile = ::saveProfile,
                        onSetupNewKey = ::setupNewAccountKey,
                        onUnlockWithRecoveryCode = ::unlockWithRecoveryCode,
                        onRotateRecoveryCode = ::rotateRecoveryCode,
                        onDismissGeneratedCode = { generatedRecoveryCode = null },
                        onSyncNow = ::triggerSyncNow,
                        onOpenIssues = {
                            showAccountSheet = false
                            dataMessage = null
                            deleteError = null
                            settingsInitialPage = SettingsPage.ADVANCED
                            showSettingsSheet = true
                        },
                        onExportNotes = {
                            showAccountSheet = false
                            launchExportZip(ExportScope.Everything)
                        },
                        onLogOutAndWipe = ::logOutAndWipe,
                        imagesAtStake = { withContext(Dispatchers.IO) { app.images.lostBySigningOut() } },
                        onDismiss = { showAccountSheet = false },
                    )
                }

                if (showSettingsSheet) {
                    SettingsSheet(
                        isSignedIn = currentSession != null,
                        initialPage = settingsInitialPage,
                        themePreset = themePreset,
                        appearanceMode = appearanceMode,
                        themeScopeAllDevices = themeScopeAllDevices,
                        midnightAutoEnabled = midnightAutoEnabled,
                        midnightHeaderIconEnabled = midnightHeaderIconEnabled,
                        blockSpacingEnabled = blockSpacingEnabled,
                        showSyncNotices = showSyncNotices,
                        lockEnabled = lockEnabled,
                        lockAfterMs = lockAfterMs,
                        biometricAvailable = biometricAvailable,
                        hasPin = hasPin,
                        weeklyCounts = weeklyCountsState,
                        folders = folderItems,
                        issues = issues,
                        dataMessage = dataMessage,
                        deleteError = deleteError,
                        busy = syncBusy,
                        onSelectThemePreset = ::selectThemePreset,
                        onSelectAppearanceMode = ::selectAppearanceMode,
                        onSelectThemeScopeAllDevices = ::selectThemeScopeAllDevices,
                        onToggleMidnightAuto = ::toggleMidnightAuto,
                        onToggleMidnightHeaderIcon = ::toggleMidnightHeaderIcon,
                        onToggleBlockSpacing = ::toggleBlockSpacing,
                        onToggleShowSyncNotices = { enabled ->
                            showSyncNotices = enabled
                            uiPrefs.showSyncNotices = enabled
                        },
                        onToggleLockEnabled = ::toggleLockEnabled,
                        onSelectLockAfterMs = ::selectLockAfterMs,
                        onSavePin = ::savePin,
                        onRemovePin = ::removePin,
                        onToggleWeeklyCounts = ::toggleWeeklyCounts,
                        onExportZip = { scopeKind, folderId ->
                            val scope = when {
                                scopeKind == "allNotes" -> ExportScope.AllNotes
                                scopeKind == "folder" && folderId != null -> ExportScope.Folder(folderId)
                                else -> ExportScope.Everything
                            }
                            launchExportZip(scope)
                        },
                        onImportZip = { intoNewFolder ->
                            pendingImportIntoNewFolder = intoNewFolder
                            importZipLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*"))
                        },
                        onRequestAccountDeletion = ::requestAccountDeletion,
                        onClearIssues = {
                            lifecycleScope.launch(Dispatchers.IO) {
                                app.repository.clearAllSyncIssues()
                            }
                        },
                        onCreateStressNote = ::createStressTestNote,
                        onDismiss = {
                            showSettingsSheet = false
                            settingsInitialPage = SettingsPage.ROOT
                        },
                    )
                }

                if (showAboutSheet) {
                    AboutSheet(onDismiss = { showAboutSheet = false })
                }

                val pending = pendingDeletion
                if (pending != null) {
                    AccountSuspendedOverlay(
                        pending = pending,
                        busy = syncBusy,
                        errorMessage = suspensionError,
                        onCancelDeletion = ::cancelAccountDeletion,
                        onExportNotes = { launchExportZip(ExportScope.Everything) },
                    )
                }

                if (isLocked) {
                    LockScreen(
                        biometricAvailable = biometricAvailable,
                        hasPin = hasPin,
                        onRequestBiometric = ::launchBiometricPrompt,
                        onVerifyPin = { pin -> app.appLockStorage.verifyPin(pin) },
                        onUnlocked = { isLocked = false },
                    )
                }

                if (accountErasedNotice) {
                    AccountPurgedNoticeDialog(
                        onDismiss = {
                            app.appLockStorage.erasedNoticePending = false
                            accountErasedNotice = false
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!upgrading) handleAuthDeepLink(intent)
    }

    override fun onResume() {
        super.onResume()
        if (upgrading) return
        evaluateMidnightSchedule()
        biometricAvailable = isBiometricOrDeviceCredentialAvailable()
        hasPin = app.appLockStorage.hasPin()

        val nowMs = System.currentTimeMillis()
        foregroundStartMs = nowMs
        if (weeklyDiary.choice == "yes") {
            updateDiary(WeeklyCountsDiary.recordOpen(weeklyDiary, nowMs))
        }

        if (app.appLockStorage.shouldLockNow(nowMs, isColdStart = false)) {
            isLocked = true
            if (biometricAvailable) {
                window.decorView.post { launchBiometricPrompt() }
            }
        }

        lifecycleScope.launch(Dispatchers.IO) {
            app.repository.purgeExpiredTrash(30L)
            val rememberedId = currentSession?.userId ?: app.appLockStorage.lastSignedInUserId
            if (rememberedId != null) {
                val status = app.syncEngine.checkAccountDeletionState(rememberedId)
                if (status == AccountDeletionStatus.PURGED) {
                    handlePurgedAccountWipe()
                    return@launch
                }
            }
            if (currentSession != null && app.vault.hasAdoptedAccountKey()) {
                app.syncEngine.syncNow()
            }
        }
        if (currentSession != null) {
            refreshProfileIfSignedIn()
        }
    }

    override fun onStop() {
        val nowMs = System.currentTimeMillis()
        if (!isChangingConfigurations) {
            app.appLockStorage.lastBackgroundedAtMs = nowMs
        }
        if (foregroundStartMs > 0L && weeklyDiary.choice == "yes") {
            val elapsedSec = ((nowMs - foregroundStartMs) / 1000L).coerceIn(0L, 90L)
            if (elapsedSec > 0L) {
                updateDiary(WeeklyCountsDiary.recordTime(weeklyDiary, elapsedSec, nowMs))
            }
        }
        foregroundStartMs = 0L
        super.onStop()
    }

    private fun updateSession(session: AuthSession?) {
        currentSession = session
        sessionFlow.value = session
    }

    private fun handleOpenSync(expandIssues: Boolean) {
        if (expandIssues) {
            dataMessage = null
            deleteError = null
            settingsInitialPage = SettingsPage.ADVANCED
            showSettingsSheet = true
        } else {
            syncMessage = null
            showAccountSheet = true
            refreshKeyStateIfSignedIn()
            refreshProfileIfSignedIn()
        }
    }

    private fun handleOpenSettings() {
        dataMessage = null
        deleteError = null
        settingsInitialPage = SettingsPage.ROOT
        showSettingsSheet = true
    }

    private fun launchExportZip(scope: ExportScope) {
        pendingExportScope = scope
        val dateStamp = LocalDate.now().toString()
        exportZipLauncher.launch("notes-export-$dateStamp.zip")
    }

    private fun isBiometricOrDeviceCredentialAvailable(): Boolean {
        val biometricManager = BiometricManager.from(this)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
            biometricManager.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
        } else {
            val bioOk = biometricManager.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            ) == BiometricManager.BIOMETRIC_SUCCESS
            val keyguardSecure = (getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)
                ?.isDeviceSecure == true
            bioOk || keyguardSecure
        }
    }

    private fun launchBiometricPrompt() {
        if (!isLocked || biometricPromptInFlight || !isBiometricOrDeviceCredentialAvailable()) return
        biometricPromptInFlight = true
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    biometricPromptInFlight = false
                    isLocked = false
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    biometricPromptInFlight = false
                }

                override fun onAuthenticationFailed() {
                    // System prompt stays open for retry.
                }
            },
        )
        val infoBuilder = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Notes")
            .setSubtitle("Verify your identity to view your notes")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            infoBuilder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            )
        } else {
            @Suppress("DEPRECATION")
            infoBuilder.setDeviceCredentialAllowed(true)
        }
        runCatching { prompt.authenticate(infoBuilder.build()) }
            .onFailure { biometricPromptInFlight = false }
    }

    private fun applyIncomingSyncedSettings(rows: List<UserSettingEntity>) {
        if (rows.isEmpty()) return
        val byKey = rows.associateBy { it.key }

        byKey[APPEARANCE_KEY]?.let { row ->
            val prev = lastAppliedSettingTimes[row.key]
            if (prev == null || row.updatedAt > prev) {
                lastAppliedSettingTimes[row.key] = row.updatedAt
                val nextMode = when (decodeAppearance(row.value)) {
                    "light" -> AppearanceMode.LIGHT
                    "dark" -> AppearanceMode.DARK
                    else -> AppearanceMode.SYSTEM
                }
                appearanceMode = nextMode
                uiPrefs.appearanceMode = nextMode
            }
        }

        val themeV2 = byKey[APP_THEME_KEY]
        val themeV1 = byKey[OLD_APP_THEME_KEY]
        val newestThemeTime = listOfNotNull(themeV2?.updatedAt, themeV1?.updatedAt).maxOrNull()
        if (newestThemeTime != null) {
            val prev = lastAppliedSettingTimes[APP_THEME_KEY]
            if (prev == null || newestThemeTime > prev) {
                lastAppliedSettingTimes[APP_THEME_KEY] = newestThemeTime
                val choice = decodeThemeChoice(themeV2?.value, themeV1?.value)
                themeScopeAllDevices = choice?.scope == ThemeScope.ALL
                val effective = resolveEffectiveThemeName(choice, isWeb = false)
                val mappedPreset = when (effective) {
                    ThemeChoiceName.FLAT -> ThemePreset.MOSS
                    ThemeChoiceName.MINIMAL -> ThemePreset.MINIMAL
                    ThemeChoiceName.LIME -> ThemePreset.LIME
                }
                if (themePreset != ThemePreset.MIDNIGHT) {
                    themePreset = mappedPreset
                    uiPrefs.themePreset = mappedPreset
                }
            }
        }

        byKey[WRITING_KEY]?.let { row ->
            val prev = lastAppliedSettingTimes[row.key]
            if (prev == null || row.updatedAt > prev) {
                lastAppliedSettingTimes[row.key] = row.updatedAt
                val writing = decodeWritingSettings(row.value)
                blockSpacingEnabled = writing.blockSpacing
                uiPrefs.blockSpacingEnabled = writing.blockSpacing
            }
        }

        byKey[LOCK_SETTINGS_KEY]?.let { row ->
            val prev = lastAppliedSettingTimes[row.key]
            if (prev == null || row.updatedAt > prev) {
                lastAppliedSettingTimes[row.key] = row.updatedAt
                val remoteLock = decodeLockSettings(row.value)
                lockAfterMs = remoteLock.afterMs
                app.appLockStorage.lockAfterMs = remoteLock.afterMs
                val canActuallyLock = biometricAvailable || app.appLockStorage.hasPin()
                if (!remoteLock.enabled || canActuallyLock) {
                    lockEnabled = remoteLock.enabled
                    app.appLockStorage.lockEnabled = remoteLock.enabled
                }
            }
        }
    }

    private fun pushSyncedSetting(key: String, valueJson: String) {
        val userId = currentSession?.userId ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            app.repository.saveSyncedSetting(userId, key, valueJson)
            if (app.vault.hasAdoptedAccountKey()) {
                app.syncEngine.syncNow()
            }
        }
    }

    private fun evaluateMidnightSchedule() {
        val now = java.time.ZonedDateTime.now()
        val nightKey = MidnightSchedule.nightWindowKey(now)
        isNightWindow = nightKey != null
        when (
            val action = MidnightSchedule.evaluate(
                autoEnabled = midnightAutoEnabled,
                currentPreset = themePreset,
                previousPreset = uiPrefs.previousThemePreset,
                wasNightActivated = uiPrefs.midnightNightActivated,
                dismissedNightKey = uiPrefs.midnightDismissedNightKey,
                currentNightKey = nightKey,
            )
        ) {
            is MidnightSchedule.Action.ActivateMidnight -> {
                if (themePreset != ThemePreset.MIDNIGHT) {
                    uiPrefs.previousThemePreset = themePreset
                }
                uiPrefs.midnightNightActivated = true
                themePreset = ThemePreset.MIDNIGHT
                uiPrefs.themePreset = ThemePreset.MIDNIGHT
            }
            is MidnightSchedule.Action.RestoreTheme -> {
                uiPrefs.midnightNightActivated = false
                uiPrefs.midnightDismissedNightKey = null
                themePreset = action.preset
                uiPrefs.themePreset = action.preset
            }
            MidnightSchedule.Action.NoChange -> Unit
        }
    }

    private fun toggleMidnightAuto(enabled: Boolean) {
        midnightAutoEnabled = enabled
        uiPrefs.midnightAutoEnabled = enabled
        if (enabled) {
            uiPrefs.midnightDismissedNightKey = null
        }
        evaluateMidnightSchedule()
    }

    private fun toggleMidnightHeaderIcon(enabled: Boolean) {
        midnightHeaderIconEnabled = enabled
        uiPrefs.midnightHeaderIconEnabled = enabled
    }

    private fun toggleMidnightFromHeader() {
        if (themePreset == ThemePreset.MIDNIGHT) {
            selectThemePreset(uiPrefs.previousThemePreset)
        } else {
            selectThemePreset(ThemePreset.MIDNIGHT)
        }
    }

    private fun selectThemePreset(preset: ThemePreset) {
        val nightKey = MidnightSchedule.nightWindowKey(java.time.ZonedDateTime.now())
        val wasMidnight = themePreset == ThemePreset.MIDNIGHT
        if (preset == ThemePreset.MIDNIGHT) {
            if (!wasMidnight) {
                uiPrefs.previousThemePreset = themePreset
            }
            uiPrefs.midnightNightActivated = (nightKey != null)
            uiPrefs.midnightDismissedNightKey = null
        } else {
            uiPrefs.previousThemePreset = preset
            uiPrefs.midnightNightActivated = false
            if (wasMidnight && nightKey != null) {
                uiPrefs.midnightDismissedNightKey = nightKey
            }
        }
        themePreset = preset
        uiPrefs.themePreset = preset
        val wireName = when (preset) {
            ThemePreset.MOSS -> ThemeChoiceName.FLAT
            ThemePreset.MINIMAL -> ThemeChoiceName.MINIMAL
            ThemePreset.LIME -> ThemeChoiceName.LIME
            ThemePreset.MIDNIGHT -> return
        }
        val scope = if (themeScopeAllDevices) ThemeScope.ALL else ThemeScope.MOBILE
        pushSyncedSetting(APP_THEME_KEY, encodeThemeChoice(ThemeChoice(wireName, scope)))
    }

    private fun selectThemeScopeAllDevices(allDevices: Boolean) {
        themeScopeAllDevices = allDevices
        val wireName = when (themePreset) {
            ThemePreset.MOSS -> ThemeChoiceName.FLAT
            ThemePreset.MINIMAL -> ThemeChoiceName.MINIMAL
            ThemePreset.LIME -> ThemeChoiceName.LIME
            ThemePreset.MIDNIGHT -> return
        }
        val scope = if (allDevices) ThemeScope.ALL else ThemeScope.MOBILE
        pushSyncedSetting(APP_THEME_KEY, encodeThemeChoice(ThemeChoice(wireName, scope)))
    }

    private fun selectAppearanceMode(mode: AppearanceMode) {
        appearanceMode = mode
        uiPrefs.appearanceMode = mode
        val wire = when (mode) {
            AppearanceMode.LIGHT -> "light"
            AppearanceMode.DARK -> "dark"
            AppearanceMode.SYSTEM -> "system"
        }
        pushSyncedSetting(APPEARANCE_KEY, encodeAppearance(wire))
    }

    private fun toggleBlockSpacing(enabled: Boolean) {
        blockSpacingEnabled = enabled
        uiPrefs.blockSpacingEnabled = enabled
        pushSyncedSetting(WRITING_KEY, encodeWritingSettings(WritingSettings(blockSpacing = enabled)))
    }

    private fun toggleLockEnabled(enabled: Boolean) {
        lockEnabled = enabled
        app.appLockStorage.lockEnabled = enabled
        if (enabled) recordDiaryFeature("lock")
        pushSyncedSetting(LOCK_SETTINGS_KEY, encodeLockSettings(LockSettings(enabled = enabled, afterMs = lockAfterMs)))
    }

    private fun selectLockAfterMs(afterMs: Long) {
        lockAfterMs = afterMs
        app.appLockStorage.lockAfterMs = afterMs
        pushSyncedSetting(LOCK_SETTINGS_KEY, encodeLockSettings(LockSettings(enabled = lockEnabled, afterMs = afterMs)))
    }

    private fun savePin(pin: String) {
        app.appLockStorage.setPin(pin)
        hasPin = true
        if (!lockEnabled) {
            toggleLockEnabled(true)
        }
    }

    private fun removePin() {
        app.appLockStorage.clearPin()
        hasPin = false
        if (!biometricAvailable && lockEnabled) {
            toggleLockEnabled(false)
        }
    }

    private fun updateDiary(next: WeeklyDiary) {
        weeklyDiary = next
        app.appLockStorage.weeklyDiaryJson = WeeklyCountsDiary.encode(next)
    }

    private fun recordDiaryFeature(feature: String) {
        if (weeklyDiary.choice != "yes") return
        updateDiary(WeeklyCountsDiary.recordFeature(weeklyDiary, feature, System.currentTimeMillis()))
    }

    private fun toggleWeeklyCounts(enabled: Boolean) {
        val choice = if (enabled) "yes" else "no"
        updateDiary(WeeklyCountsDiary.choose(weeklyDiary, choice, System.currentTimeMillis()))
    }

    private fun closeEditor() {
        pendingNoteOpen?.cancel()
        uiPrefs.rememberOpenNote(null)
        newNoteId = null
        selectedNoteId.value = null
        selectedNoteUndoHistory = null
    }

    private fun openFolders() {
        closeEditor()
        showFoldersScreen = true
    }

    private fun openNoteWithUndoHistory(noteId: String) {
        pendingNoteOpen?.cancel()
        pendingNoteOpen = lifecycleScope.launch {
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
                    syncMessage = "Request a new sign-in link."
                    showAccountSheet = true
                    return@launch
                }
                onAuthenticated(session)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                syncMessage = e.message ?: "Couldn't complete sign-in."
                showAccountSheet = true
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
        app.appLockStorage.lastSignedInUserId = session.userId
        lastAppliedSettingTimes.clear()
        com.adawoodjee.notes.poc.editor.NotePictures.clear()
        lifecycleScope.launch(Dispatchers.IO) { com.adawoodjee.notes.poc.ui.editor.forgetShared(this@MainActivity) }
        updateSession(session)
        refreshProfileIfSignedIn()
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
                syncMessage = "Create a recovery code to sync."
                showAccountSheet = true
            }
            is RemoteKeyState.NeedsRecoveryCode -> {
                syncMessage = "Enter your recovery code to unlock notes."
                showAccountSheet = true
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

    private fun refreshProfileIfSignedIn() {
        if (currentSession == null) return
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                app.syncEngine.fetchProfile()
            }
            result.onSuccess { dto ->
                if (dto != null) {
                    profileFullName = dto.full_name
                    profileUsername = dto.username
                    app.appLockStorage.cachedProfileFullName = dto.full_name
                    app.appLockStorage.cachedProfileUsername = dto.username
                    app.appLockStorage.cachedProfileUsernameChangedAt = dto.username_changed_at
                }
            }
        }
    }

    private fun saveProfile(fullName: String, username: String) {
        lifecycleScope.launch {
            syncBusy = true
            syncMessage = null
            try {
                val trimmedFull = fullName.trim()
                val trimmedUser = username.trim()
                val usernameChanged = trimmedUser != profileUsername.orEmpty().trim()
                val result = withContext(Dispatchers.IO) {
                    app.syncEngine.updateProfile(
                        fullName = trimmedFull,
                        username = if (usernameChanged) trimmedUser.ifEmpty { null } else null,
                    )
                }
                result.onSuccess { dto ->
                    profileFullName = dto?.full_name ?: trimmedFull.ifEmpty { null }
                    profileUsername = dto?.username ?: if (usernameChanged) trimmedUser.ifEmpty { null } else profileUsername
                    app.appLockStorage.cachedProfileFullName = profileFullName
                    app.appLockStorage.cachedProfileUsername = profileUsername
                    app.appLockStorage.cachedProfileUsernameChangedAt = dto?.username_changed_at
                    syncMessage = "Profile saved."
                }.onFailure { err ->
                    syncMessage = err.message ?: "Couldn't save profile."
                }
            } finally {
                syncBusy = false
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
                syncMessage = "Save your recovery code securely."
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

    private fun rotateRecoveryCode() {
        lifecycleScope.launch {
            syncBusy = true
            syncMessage = null
            try {
                val result = withContext(Dispatchers.IO) {
                    app.syncEngine.rotateRecoveryCode()
                }
                result.onSuccess { code ->
                    generatedRecoveryCode = code
                    syncMessage = "Save your new recovery code securely."
                }.onFailure { err ->
                    syncMessage = err.message ?: "Couldn't rotate recovery code."
                }
            } finally {
                syncBusy = false
            }
        }
    }

    private fun requestAccountDeletion() {
        lifecycleScope.launch {
            syncBusy = true
            deleteError = null
            try {
                val result = withContext(Dispatchers.IO) {
                    app.syncEngine.requestAccountDeletion()
                }
                result.onSuccess {
                    showSettingsSheet = false
                    settingsInitialPage = SettingsPage.ROOT
                    SyncRetryWorker.cancel(this@MainActivity)
                }.onFailure { err ->
                    deleteError = err.message ?: "The request did not go through."
                }
            } finally {
                syncBusy = false
            }
        }
    }

    private fun cancelAccountDeletion() {
        lifecycleScope.launch {
            syncBusy = true
            suspensionError = null
            try {
                val result = withContext(Dispatchers.IO) {
                    app.syncEngine.cancelAccountDeletion()
                }
                result.onSuccess {
                    if (currentSession != null && app.vault.hasAdoptedAccountKey()) {
                        withContext(Dispatchers.IO) { app.syncEngine.syncNow() }
                    }
                }.onFailure { err ->
                    suspensionError = err.message ?: "Cancelling did not go through."
                }
            } finally {
                syncBusy = false
            }
        }
    }

    private suspend fun handlePurgedAccountWipe() {
        app.repository.wipeLocalDataOnSignOut()
        app.appLockStorage.clearAccountLocalState(clearLock = false)
        app.appLockStorage.erasedNoticePending = true
        SyncRetryWorker.cancel(this@MainActivity)
        withContext(Dispatchers.Main) {
            resetUiAfterWipe()
            accountErasedNotice = true
        }
    }

    private fun logOutAndWipe() {
        lifecycleScope.launch {
            syncBusy = true
            try {
                withContext(Dispatchers.IO) {
                    app.repository.wipeLocalDataOnSignOut()
                }
                app.appLockStorage.clearAccountLocalState(clearLock = false)
                SyncRetryWorker.cancel(this@MainActivity)
                resetUiAfterWipe()
                showAccountSheet = false
            } finally {
                syncBusy = false
            }
        }
    }

    private fun resetUiAfterWipe() {
        lastAppliedSettingTimes.clear()
        updateSession(null)
        profileFullName = null
        profileUsername = null
        keyState = null
        generatedRecoveryCode = null
        closeEditor()
        folderSelection = FolderSelection.AllNotes
        showFoldersScreen = false
        syncMessage = null
        dataMessage = null
        deleteError = null
        suspensionError = null
    }

    private fun triggerSyncNow() {
        runSyncAction(null) {
            app.syncEngine.syncNow()
        }
    }

    private fun createStressTestNote() {
        lifecycleScope.launch {
            syncBusy = true
            try {
                val id = withContext(Dispatchers.IO) {
                    app.repository.createStressTestNote(5000)
                }
                showSettingsSheet = false
                settingsInitialPage = SettingsPage.ROOT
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

    companion object {
        private const val DEFAULT_LOCK_AFTER_MS = 5L * 60L * 1000L
    }
}

@androidx.compose.runtime.Composable
private fun LaunchScreen() {
    // Match the platform splash through the first local database emission.
    androidx.compose.foundation.layout.Box(
        Modifier.fillMaxSize().background(androidx.compose.ui.res.colorResource(R.color.notes_splash_background)),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        val mark = androidx.compose.ui.res.painterResource(R.drawable.notes_splash_mark)
        androidx.compose.foundation.Image(mark, contentDescription = null, modifier = Modifier.size(288.dp))
        com.adawoodjee.notes.poc.ui.components.LoadingSpinner(
            modifier = Modifier.offset(y = 96.dp),
            color = if (androidx.compose.foundation.isSystemInDarkTheme()) {
                androidx.compose.ui.graphics.Color.LightGray
            } else {
                androidx.compose.ui.graphics.Color.DarkGray
            },
        )
    }
}
