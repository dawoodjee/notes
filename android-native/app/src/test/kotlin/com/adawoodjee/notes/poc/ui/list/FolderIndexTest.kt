package com.adawoodjee.notes.poc.ui.list

import com.adawoodjee.notes.data.db.FolderEntity
import com.adawoodjee.notes.data.db.NoteListItem
import com.adawoodjee.notes.data.db.toFolderItem
import org.junit.Assert.assertEquals
import org.junit.Test

class FolderIndexTest {
    private val time = "2026-12-30T12:00:00Z"
    private fun folder(id: String, parent: String? = null, visible: Boolean = true) = FolderEntity(
        id = id, parentId = parent, name = "Same name", includeInNotes = visible,
        createdAt = time, updatedAt = time,
    ).toFolderItem()

    private fun note(id: String, folder: String?) =
        NoteListItem(id, id, "", time, false, folder, false, "clean", false)

    @Test fun switchesByIdPreserveDescendantsCountsAndRecency() {
        val rows = listOf(note("1", "child"), note("2", "other"), note("3", "parent"), note("4", null))
        val index = FolderIndex(rows, listOf(folder("parent"), folder("child", "parent", false), folder("other")))
        assertEquals(listOf(rows[0], rows[2]), index.notesFor("parent"))
        assertEquals(listOf(rows[1]), index.notesFor("other"))
        assertEquals(listOf(rows[0]), index.notesFor("child"))
        assertEquals(rows.drop(1), index.all)
        assertEquals(2, index.tree.single { it.folder.id == "parent" }.noteCount)
        assertEquals(index.notesFor("parent"), index.sections.getValue("parent").flatMap { it.items })
    }

    @Test fun movingLastNoteLeavesEmptyFolderSelectable() {
        val folders = listOf(folder("a"), folder("b"))
        val before = FolderIndex(listOf(note("1", "a")), folders)
        val after = FolderIndex(listOf(note("1", "b")), folders)
        assertEquals(1, before.notesFor("a").size)
        assertEquals(0, after.notesFor("a").size)
        assertEquals("a", after.byId["a"]?.id)
        assertEquals(1, after.notesFor("b").size)
    }
}
