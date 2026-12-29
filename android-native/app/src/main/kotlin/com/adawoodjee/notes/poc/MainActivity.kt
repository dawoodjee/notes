package com.adawoodjee.notes.poc

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.data.security.AuthSession
import com.adawoodjee.notes.data.sync.RemoteKeyState
import com.adawoodjee.notes.data.sync.SyncNoticePolicy
import com.adawoodjee.notes.poc.editor.HighlightHue
import com.adawoodjee.notes.poc.editor.HighlightPalette
import com.adawoodjee.notes.poc.ui.editor.NoteEditorScreen
import com.adawoodjee.notes.poc.ui.list.NotesListScreen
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

        val activeNotesFlow = searchQuery
            .flatMapLatest { query -> app.repository.searchNotes(query) }
            .stateIn(lifecycleScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val selectedNoteFlow = selectedNoteId
            .flatMapLatest { id ->
                if (id == null) flowOf(null) else app.repository.observeNote(id)
            }
            .stateIn(lifecycleScope, SharingStarted.WhileSubscribed(5_000), null)

        val issuesFlow = app.repository.observeSyncIssues()
            .stateIn(lifecycleScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        handleAuthDeepLink(intent)

        setContent {
            val notes by activeNotesFlow.collectAsState()
            val query by searchQuery.collectAsState()
            val selectedId by selectedNoteId.collectAsState()
            val selectedNote by selectedNoteFlow.collectAsState()
            val syncStatus by app.repository.syncStatus.collectAsState()
            val issues by issuesFlow.collectAsState()
            val showSyncIssueLed = issues.isNotEmpty() && SyncNoticePolicy.shouldShowListNoticePill(
                issues = issues,
                showSyncNoticesSetting = showSyncNotices,
            )

            NotesTheme(preset = themePreset, appearanceMode = appearanceMode) {
                val openNote = selectedNote
                if (selectedId != null && openNote != null) {
                    NoteEditorScreen(
                        note = openNote,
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
                        onDeleteIfBlank = { id -> app.repository.deleteIfBlank(id) },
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
                        onNavigateBack = { selectedNoteId.value = null },
                    )
                } else {
                    NotesListScreen(
                        notes = notes,
                        searchQuery = query,
                        sessionEmail = currentSession?.email,
                        showSyncIssueLed = showSyncIssueLed,
                        onSearchQueryChange = { searchQuery.value = it },
                        onOpenNote = { id -> selectedNoteId.value = id },
                        onCreateNote = {
                            lifecycleScope.launch {
                                val id = withContext(Dispatchers.IO) {
                                    app.repository.createBlankNote()
                                }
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
        if (currentSession != null && app.vault.hasAdoptedAccountKey()) {
            lifecycleScope.launch(Dispatchers.IO) {
                app.syncEngine.syncNow()
            }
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
