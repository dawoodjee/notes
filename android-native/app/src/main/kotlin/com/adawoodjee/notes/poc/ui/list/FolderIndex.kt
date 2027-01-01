package com.adawoodjee.notes.poc.ui.list

import com.adawoodjee.notes.core.folder.FolderItem
import com.adawoodjee.notes.core.folder.FolderNode
import com.adawoodjee.notes.core.folder.FolderTree
import com.adawoodjee.notes.data.db.NoteListItem

/** Build on changes to Room data. A folder tap only looks up the prepared rows. */
internal class FolderIndex(notes: List<NoteListItem>, val folders: List<FolderItem>) {
    val byId = folders.associateBy { it.id }
    val all = notes.filter { byId[it.folderId]?.includeInNotes != false }
    private val rows = mutableMapOf<String, MutableList<NoteListItem>>()
    val tree: List<FolderNode>
    val allSections = groupNoteListItems(all)
    val sections: Map<String, List<NoteGroupSection>>

    init {
        // Use the resolved tree so orphaned and cyclic parent references are safe.
        val parents = mutableMapOf<String, String>()
        fun indexParents(nodes: List<FolderNode>) {
            for (node in nodes) {
                for (child in node.children) parents[child.folder.id] = node.folder.id
                indexParents(node.children)
            }
        }
        val roots = FolderTree.buildTree(folders, emptyMap())
        indexParents(roots)
        for (note in notes) {
            var id = note.folderId
            while (id != null) {
                rows.getOrPut(id) { mutableListOf() }.add(note)
                id = parents[id]
            }
        }
        fun counted(node: FolderNode): FolderNode = node.copy(
            noteCount = rows[node.folder.id]?.size ?: 0,
            children = node.children.map(::counted),
        )
        tree = roots.map(::counted)
        sections = rows.mapValues { (id, items) ->
            groupNoteListItems(items, groupByDate = byId[id]?.groupByDate == true)
        }
    }

    fun notesFor(id: String): List<NoteListItem> = rows[id].orEmpty()
}
