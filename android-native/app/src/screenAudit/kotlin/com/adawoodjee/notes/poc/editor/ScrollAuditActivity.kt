package com.adawoodjee.notes.poc.editor

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.FrameMetrics
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalDensity
import com.adawoodjee.notes.core.folder.*
import com.adawoodjee.notes.data.db.NoteListItem
import com.adawoodjee.notes.poc.ui.list.NotesListScreen
import com.adawoodjee.notes.poc.ui.theme.AppearanceMode
import com.adawoodjee.notes.poc.ui.theme.NotesTheme
import kotlinx.coroutines.delay

/** Run the Dev19 list workload with full release shrinking, outside the test runner. */
class ScrollAuditActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val stamp = java.time.OffsetDateTime.now().toString()
        val folders = List(320) { i ->
            val name = listOf("Projects", "Travel", "Reading", "Personal", "Archive").getOrNull(i) ?: "Folder $i"
            FolderItem("f$i", null, null, name, FOLDER_KIND_USER, 0, i, true, true, true, stamp, stamp, false)
        }
        val notes = List(1500) { i ->
            NoteListItem("n$i", listOf("Weekend plans", "A long title to test how notes wrap across the screen", "Book list", "Journal").getOrNull(i) ?: "Note $i",
                if (i % 3 == 0) "" else "A few things to remember for next week", stamp, i < 2,
                if (i % 2 == 0) null else "f1", false, "clean", false)
        }
        setContent {
            val state = rememberLazyListState()
            val density = LocalDensity.current.density
            NotesTheme(appearanceMode = AppearanceMode.DARK) {
                NotesListScreen(notes, null, listState = state, folderTitle = "All Notes",
                    selection = FolderSelection.AllNotes, folders = folders, groupByDate = true,
                    searchQuery = "", sessionEmail = "alex@example.test", profileFullName = "Alex Cole",
                    showSyncIssueLed = true, onOpenFolders = {}, onSearchQueryChange = {}, onOpenNote = {},
                    onCreateNote = {}, onTogglePin = {}, onShareNote = {}, onDuplicateNote = {},
                    onMoveNotes = { _, _ -> }, onCreateFolder = { _, _ -> }, onTrashNote = {},
                    onTrashNotes = {}, onOpenSync = {}, onOpenSettings = {}, onOpenAbout = {})
            }
            LaunchedEffect(state) {
                repeat(3) { pass ->
                    state.scrollToItem(0)
                    delay(750)
                    val frames = mutableListOf<Long>()
                    val listener = Window.OnFrameMetricsAvailableListener { _, frame, _ ->
                        frames.add(frame.getMetric(FrameMetrics.TOTAL_DURATION) / 1000)
                    }
                    window.addOnFrameMetricsAvailableListener(listener, Handler(Looper.getMainLooper()))
                    try {
                        state.animateScrollBy(2800f * density, tween(1800, easing = LinearEasing))
                        check(state.firstVisibleItemIndex > 5)
                    } finally {
                        window.removeOnFrameMetricsAvailableListener(listener)
                    }
                    frames.sort()
                    check(frames.isNotEmpty())
                    Log.i("ScrollAudit", "pass=$pass frames=${frames.size} medianUs=${frames[frames.size / 2]} " +
                        "p95Us=${frames[frames.size * 95 / 100]} over32ms=${frames.count { it > 32000 }}")
                }
                finish()
            }
        }
    }
}
