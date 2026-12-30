package com.adawoodjee.notes.poc.editor

import android.graphics.Bitmap
import android.graphics.Canvas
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.adawoodjee.notes.core.folder.*
import com.adawoodjee.notes.data.db.NoteEntity
import com.adawoodjee.notes.data.db.NoteListItem
import com.adawoodjee.notes.poc.ui.editor.NoteEditorScreen
import com.adawoodjee.notes.poc.ui.folders.FoldersScreen
import com.adawoodjee.notes.poc.ui.list.NotesListScreen
import com.adawoodjee.notes.poc.ui.theme.AppearanceMode
import com.adawoodjee.notes.poc.ui.theme.NotesTheme
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Synthetic content only. Render the app window without system UI or other apps. */
class ScreenAuditTest {
    @Test fun listFoldersAndEditor() {
        val stamp = java.time.OffsetDateTime.now().toString()
        val folders = List(320) { i ->
            val name = listOf("Projects", "Travel", "Reading", "Personal", "Archive").getOrNull(i) ?: "Folder $i"
            FolderItem("f$i", null, null, name, FOLDER_KIND_USER, 0, i, true, true, true, stamp, stamp, false)
        }
        val tree = folders.mapIndexed { i, f -> FolderNode(f, 12 + i, emptyList()) }
        val notes = List(1500) { i ->
            NoteListItem("n$i", listOf("Weekend plans", "A long title to test how notes wrap across the screen", "Book list", "Journal").getOrNull(i) ?: "Note $i",
                if (i % 3 == 0) "" else "A few things to remember for next week", stamp, i < 2,
                if (i % 2 == 0) null else "f1", false, "clean", false)
        }
        val note = NoteEntity("n0", null, "Weekend plans", "",
            "<html>\n<h1>Weekend plans</h1>\n<p>Bring a camera and a jacket.</p>\n<ul><li>Walk by the lake</li><li>Picnic</li></ul>\n</html>",
            "", null, false, false, null, false, stamp, stamp, null, "", "clean", false)
        val page = mutableStateOf("list")
        val scroll = mutableStateOf(false)
        val done = CountDownLatch(1)
        val frames = mutableListOf<Long>()
        val metrics = Window.OnFrameMetricsAvailableListener { _, frame, _ ->
            frames.add(frame.getMetric(FrameMetrics.TOTAL_DURATION) / 1000)
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(ComponentActivity::class.java).use { scene ->
            scene.onActivity { host ->
                host.enableEdgeToEdge()
                host.setContent {
                    val state = rememberLazyListState()
                    val density = LocalDensity.current.density
                    LaunchedEffect(scroll.value) {
                        if (scroll.value) {
                            state.animateScrollBy(2800f * density, tween(1800, easing = LinearEasing))
                            check(state.firstVisibleItemIndex > 5)
                            done.countDown()
                        }
                    }
                    NotesTheme(appearanceMode = if (page.value.endsWith("Dark")) AppearanceMode.DARK else AppearanceMode.LIGHT) {
                        when (page.value.removeSuffix("Dark")) {
                            "list" -> NotesListScreen(notes, null, listState = state, folderTitle = "All Notes",
                                selection = FolderSelection.AllNotes, folders = folders, groupByDate = true,
                                searchQuery = "", sessionEmail = "alex@example.test", profileFullName = "Alex Cole",
                                showSyncIssueLed = true, onOpenFolders = {}, onSearchQueryChange = {}, onOpenNote = {},
                                onCreateNote = {}, onTogglePin = {}, onShareNote = {}, onDuplicateNote = {},
                                onMoveNotes = { _, _ -> }, onCreateFolder = { _, _ -> }, onTrashNote = {},
                                onTrashNotes = {}, onOpenSync = {}, onOpenSettings = {}, onOpenAbout = {})
                            "folders" -> FoldersScreen(tree, rememberLazyListState(), emptySet(), {}, notes.size,
                                4, FolderSelection.AllNotes, "alex@example.test", "AC", "Alex Cole", true,
                                {}, { _, _ -> }, { _, _ -> }, {}, {}, { _, _ -> }, {}, {}, {}, {})
                            "editor" -> NoteEditorScreen(note, folders, null, "ul", HighlightHue.PURPLE,
                                onRememberListKind = {}, onSelectHue = {}, onSaveBody = { _, _ -> },
                                onSaveUndoHistory = { _, _ -> }, onDeleteIfBlank = {}, onMoveNote = { _, _ -> },
                                onCreateFolder = { _, _ -> }, onTogglePin = {}, onTrash = {}, onNavigateBack = {})
                        }
                    }
                }
            }
            for (name in listOf("list", "folders", "editor", "editorDark", "foldersDark", "listDark")) {
                scene.onActivity { page.value = name }
                Thread.sleep(450)
                instrumentation.waitForIdleSync()
                lateinit var image: Bitmap
                scene.onActivity {
                    val view = it.window.decorView
                    image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                    view.draw(Canvas(image))
                }
                instrumentation.targetContext.openFileOutput("audit-$name.png", 0).use {
                    image.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                image.recycle()
            }
            scene.onActivity {
                it.window.addOnFrameMetricsAvailableListener(metrics, Handler(Looper.getMainLooper()))
                scroll.value = true
            }
            check(done.await(12, TimeUnit.SECONDS))
            scene.onActivity {
                it.window.removeOnFrameMetricsAvailableListener(metrics)
                val times = frames.sorted()
                check(times.isNotEmpty())
                Log.i("Audit19", "frames=${times.size} medianUs=${times[times.size / 2]} p95Us=${times[times.size * 95 / 100]} over32ms=${times.count { t -> t > 32000 }}")
            }
        }
    }
}
