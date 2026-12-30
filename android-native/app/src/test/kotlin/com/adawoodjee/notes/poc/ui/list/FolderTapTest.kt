package com.adawoodjee.notes.poc.ui.list

import android.app.Application
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.adawoodjee.notes.data.db.NoteListItem
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.adawoodjee.notes.core.folder.FolderSelection
import com.adawoodjee.notes.data.db.FolderEntity
import com.adawoodjee.notes.data.db.toFolderItem
import com.adawoodjee.notes.poc.ui.folders.FoldersScreen
import com.adawoodjee.notes.poc.ui.folders.FolderPickerSheet
import com.adawoodjee.notes.core.folder.SharedFolderState
import com.adawoodjee.notes.poc.ui.theme.NotesTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp")
class FolderTapTest {
    @get:Rule val compose = createComposeRule()

    @Test fun movePickerOpensCurrentBranchAndKeepsCreationReachable() {
        val folders = List(320) { i ->
            FolderEntity(id = "$i", name = "Folder $i", parentId = if (i == 1) "0" else null,
                createdAt = "", updatedAt = "").toFolderItem()
        }
        var destination: String? = null
        compose.setContent {
            NotesTheme {
                FolderPickerSheet(null, 1, folders, SharedFolderState.Uniform("1"),
                    onDismiss = {}, onSelect = { destination = it }, onCreateFolder = { _, _ -> })
            }
        }
        compose.onNodeWithText("Folder 1").assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithContentDescription("Collapse").performClick()
        compose.onNodeWithText("Folder 1").assertDoesNotExist()
        compose.onNodeWithContentDescription("Expand").performClick()
        compose.onNodeWithText("Folder 1").assertIsDisplayed()
        compose.onNodeWithText("Folder 319").assertDoesNotExist()
        val create = compose.onNodeWithText("New Folder").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(320)
        org.junit.Assert.assertEquals(create, compose.onNodeWithText("New Folder").fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithText("Folder 319").assertIsDisplayed().performClick()
        org.junit.Assert.assertEquals("319", destination)
    }

    @Test fun tappingFoldersAndReturningKeepsHeaderInPlace() {
        val folders = listOf("Work", "Home").map {
            FolderEntity(id = it, name = it, createdAt = "", updatedAt = "").toFolderItem()
        }
        val note = NoteListItem("1", "A note", "Sample", "2026-12-30T12:00:00Z",
            false, "Home", false, "clean", false)
        val index = FolderIndex(listOf(note), folders)
        compose.setContent {
            var selection by remember { mutableStateOf<FolderSelection>(FolderSelection.AllNotes) }
            var picking by remember { mutableStateOf(true) }
            val scroll = rememberLazyListState()
            NotesTheme {
                if (picking) {
                    FoldersScreen(
                        folderTree = index.tree, scrollState = scroll, currentSelection = selection,
                        expandedIds = emptySet(), onExpandedIdsChange = {}, allNotesCount = 0, trashCount = 0,
                        sessionEmail = null, initials = "", displayName = "", showSyncIssueLed = false,
                        onSelectFolder = { selection = it; picking = false },
                        onCreateFolder = { _, _ -> }, onRenameFolder = { _, _ -> },
                        onToggleIncludeInNotes = {}, onToggleGroupByDate = {}, onReorderTopLevelFolder = { _, _ -> },
                        onDeleteFolder = {}, onOpenSync = {}, onOpenSettings = {}, onOpenAbout = {},
                    )
                } else {
                    val id = (selection as? FolderSelection.Folder)?.id
                    NotesListScreen(
                        notes = id?.let(index::notesFor) ?: index.all,
                        preparedSections = id?.let { index.sections[it].orEmpty() } ?: index.allSections,
                        selection = selection,
                        folderTitle = (selection as? FolderSelection.Folder)?.id ?: "All Notes",
                        folders = folders, groupByDate = false, searchQuery = "", sessionEmail = null,
                        showSyncIssueLed = false, onOpenFolders = { picking = true },
                        onSearchQueryChange = {}, onOpenNote = {}, onCreateNote = {}, onTogglePin = {},
                        onShareNote = {}, onDuplicateNote = {}, onMoveNotes = { _, _ -> },
                        onCreateFolder = { _, _ -> }, onTrashNote = {}, onTrashNotes = {},
                        onOpenSync = {}, onOpenSettings = {}, onOpenAbout = {},
                    )
                }
            }
        }
        val title = compose.onNodeWithText("Folders").fetchSemanticsNode().boundsInRoot.topLeft
        val menu = compose.onNodeWithContentDescription("Account and settings").fetchSemanticsNode().boundsInRoot.center
        for (name in listOf("All Notes", "Home", "Work", "All Notes", "Home")) {
            compose.onNodeWithText(name).performTouchInput { click() }
            org.junit.Assert.assertEquals(name, title, compose.onNodeWithText(name).fetchSemanticsNode().boundsInRoot.topLeft)
            org.junit.Assert.assertEquals(menu, compose.onNodeWithContentDescription("Account and settings").fetchSemanticsNode().boundsInRoot.center)
            if (name == "Home") {
                val row = compose.onNodeWithText("A note").fetchSemanticsNode().boundsInRoot
                compose.onNodeWithText("A note").performTouchInput { swipeLeft(durationMillis = 45) }
                compose.waitForIdle()
                val actions = listOf("Share", "Move", "Delete").map {
                    compose.onNodeWithContentDescription(it).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                }
                org.junit.Assert.assertEquals(row.topRight, actions.last().topRight)
                org.junit.Assert.assertEquals(row.bottomRight, actions.last().bottomRight)
                for ((left, right) in actions.zipWithNext()) {
                    org.junit.Assert.assertEquals(left.size, right.size)
                    org.junit.Assert.assertEquals(left.topRight, right.topLeft)
                }
            }
            compose.onNodeWithContentDescription("Back to folders").performTouchInput { click() }
            compose.onNodeWithText("Folders").assertIsDisplayed()
        }
    }
}
