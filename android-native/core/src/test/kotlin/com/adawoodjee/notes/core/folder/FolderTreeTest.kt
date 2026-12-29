package com.adawoodjee.notes.core.folder

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FolderTreeTest {

    private fun makeFolder(
        id: String,
        parentId: String? = null,
        name: String = id,
        kind: String = FOLDER_KIND_USER,
        depth: Int = 0,
        sortOrder: Int = 0,
        createdAt: String = "2026-12-29T08:00:00Z",
    ): FolderItem = FolderItem(
        id = id,
        userId = "user-1",
        parentId = parentId,
        name = name,
        kind = kind,
        depth = depth,
        sortOrder = sortOrder,
        includeInNotes = true,
        groupByDate = false,
        isEnabled = true,
        createdAt = createdAt,
        updatedAt = createdAt,
        decryptFailed = false,
    )

    @Test
    fun `buildTree nests children orders by sortOrder then createdAt and promotes orphans to top level`() {
        val folders = listOf(
            makeFolder(id = "root-late", sortOrder = 1, createdAt = "2026-12-29T09:00:00Z"),
            makeFolder(id = "root-early-b", sortOrder = 0, createdAt = "2026-12-29T08:05:00Z"),
            makeFolder(id = "root-early-a", sortOrder = 0, createdAt = "2026-12-29T08:01:00Z"),
            makeFolder(id = "child-2", parentId = "root-early-a", depth = 1, sortOrder = 2),
            makeFolder(id = "child-1", parentId = "root-early-a", depth = 1, sortOrder = 0),
            makeFolder(id = "grandchild", parentId = "child-1", depth = 2, sortOrder = 0),
            makeFolder(
                id = "orphan",
                parentId = "missing-parent-id",
                depth = 2,
                sortOrder = 3,
                createdAt = "2026-12-29T10:00:00Z",
            ),
        )
        val counts = mapOf(
            "root-early-a" to 4,
            "child-1" to 2,
            "grandchild" to 7,
            "orphan" to 1,
        )

        val tree = FolderTree.buildTree(folders, counts)
        assertEquals(
            listOf("root-early-a", "root-early-b", "root-late", "orphan"),
            tree.map { it.folder.id },
        )

        val firstRoot = tree[0]
        assertEquals(4, firstRoot.noteCount)
        assertEquals(listOf("child-1", "child-2"), firstRoot.children.map { it.folder.id })
        assertEquals(2, firstRoot.children[0].noteCount)
        assertEquals(0, firstRoot.children[1].noteCount)
        assertEquals(listOf("grandchild"), firstRoot.children[0].children.map { it.folder.id })
        assertEquals(7, firstRoot.children[0].children[0].noteCount)

        val orphanNode = FolderTree.findNode(tree, "orphan")
        assertNotNull(orphanNode)
        assertEquals(1, orphanNode!!.noteCount)
        assertNull(FolderTree.findNode(tree, "does-not-exist"))
    }

    @Test
    fun `collectSubtreeIds returns root and all descendants or emptyList when missing`() {
        val folders = listOf(
            makeFolder(id = "work", sortOrder = 0),
            makeFolder(id = "q1", parentId = "work", depth = 1, sortOrder = 0),
            makeFolder(id = "q2", parentId = "work", depth = 1, sortOrder = 1),
            makeFolder(id = "q1-specs", parentId = "q1", depth = 2, sortOrder = 0),
            makeFolder(id = "personal", sortOrder = 1),
        )
        val tree = FolderTree.buildTree(folders, emptyMap())

        assertEquals(
            listOf("work", "q1", "q1-specs", "q2"),
            FolderTree.collectSubtreeIds(tree, "work"),
        )
        assertEquals(
            listOf("q1", "q1-specs"),
            FolderTree.collectSubtreeIds(tree, "q1"),
        )
        assertEquals(
            listOf("personal"),
            FolderTree.collectSubtreeIds(tree, "personal"),
        )
        assertTrue(FolderTree.collectSubtreeIds(tree, "unknown").isEmpty())
    }

    @Test
    fun `sharedFolderState distinguishes empty all-null uniform folder and mixed`() {
        assertEquals(SharedFolderState.Mixed, FolderTree.sharedFolderState(emptyList()))
        assertEquals(SharedFolderState.Uniform(null), FolderTree.sharedFolderState(listOf(null)))
        assertEquals(SharedFolderState.Uniform(null), FolderTree.sharedFolderState(listOf(null, null, null)))
        assertEquals(
            SharedFolderState.Uniform("folder-a"),
            FolderTree.sharedFolderState(listOf("folder-a", "folder-a")),
        )
        assertEquals(
            SharedFolderState.Mixed,
            FolderTree.sharedFolderState(listOf("folder-a", "folder-b")),
        )
        assertEquals(
            SharedFolderState.Mixed,
            FolderTree.sharedFolderState(listOf("folder-a", null)),
        )
    }
}
