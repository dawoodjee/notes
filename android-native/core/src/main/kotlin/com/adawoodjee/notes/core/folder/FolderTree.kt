package com.adawoodjee.notes.core.folder

const val MAX_FOLDER_DEPTH: Int = 4
const val FOLDER_KIND_USER: String = "user"
const val FOLDER_KIND_SKILLS: String = "skills"

sealed interface FolderSelection {
    data object AllNotes : FolderSelection
    data object RecentlyDeleted : FolderSelection
    data class Folder(val id: String) : FolderSelection
}

data class FolderItem(
    val id: String,
    val userId: String?,
    val parentId: String?,
    val name: String,
    val kind: String,
    val depth: Int,
    val sortOrder: Int,
    val includeInNotes: Boolean,
    val groupByDate: Boolean,
    val isEnabled: Boolean,
    val createdAt: String,
    val updatedAt: String,
    val decryptFailed: Boolean,
)

data class FolderNode(
    val folder: FolderItem,
    val noteCount: Int,
    val children: List<FolderNode>,
)

sealed interface SharedFolderState {
    data class Uniform(val folderId: String?) : SharedFolderState
    data object Mixed : SharedFolderState
}

object FolderTree {
    private val FOLDER_ORDER: Comparator<FolderItem> =
        compareBy<FolderItem>({ it.sortOrder }, { it.createdAt }, { it.id })

    /**
     * Builds an ordered folder hierarchy from a flat list of [FolderItem]s.
     *
     * - Folders whose [FolderItem.parentId] is missing (orphans) or forms a cycle are promoted
     *   to top-level rather than dropped.
     * - Every level is ordered by [FolderItem.sortOrder] ascending, then [FolderItem.createdAt] ascending.
     */
    fun buildTree(
        folders: List<FolderItem>,
        noteCounts: Map<String, Int>,
    ): List<FolderNode> {
        if (folders.isEmpty()) return emptyList()

        val byId = LinkedHashMap<String, FolderItem>(folders.size)
        for (folder in folders) {
            byId[folder.id] = folder
        }

        val childrenByParent = LinkedHashMap<String?, MutableList<FolderItem>>()
        for (folder in byId.values) {
            val effectiveParentId = resolveEffectiveParentId(folder, byId)
            childrenByParent.getOrPut(effectiveParentId) { ArrayList() }.add(folder)
        }

        for (siblings in childrenByParent.values) {
            siblings.sortWith(FOLDER_ORDER)
        }

        val visited = HashSet<String>(byId.size)
        fun toNode(item: FolderItem): FolderNode {
            visited.add(item.id)
            val childItems = childrenByParent[item.id].orEmpty()
            val childNodes = ArrayList<FolderNode>(childItems.size)
            for (child in childItems) {
                if (child.id !in visited) {
                    childNodes.add(toNode(child))
                }
            }
            return FolderNode(
                folder = item,
                noteCount = noteCounts[item.id] ?: 0,
                children = childNodes,
            )
        }

        val roots = childrenByParent[null].orEmpty()
        val result = ArrayList<FolderNode>(roots.size)
        for (root in roots) {
            if (root.id !in visited) {
                result.add(toNode(root))
            }
        }

        // Backstop in case a multi-node cycle had no natural root: promote remaining unvisited items in order.
        if (visited.size < byId.size) {
            val leftovers = byId.values.filter { it.id !in visited }.sortedWith(FOLDER_ORDER)
            for (leftover in leftovers) {
                if (leftover.id !in visited) {
                    result.add(toNode(leftover))
                }
            }
        }

        return result
    }

    private fun resolveEffectiveParentId(
        folder: FolderItem,
        byId: Map<String, FolderItem>,
    ): String? {
        val directParentId = folder.parentId ?: return null
        if (directParentId == folder.id) return null
        val directParent = byId[directParentId] ?: return null

        // Walk ancestors up to byId.size steps to verify no cycle loops back to folder.id.
        var cursor: FolderItem? = directParent
        var steps = 0
        while (cursor != null && steps <= byId.size) {
            val nextParentId = cursor.parentId ?: return directParentId
            if (nextParentId == folder.id) {
                return null
            }
            cursor = byId[nextParentId]
            steps++
        }
        return directParentId
    }

    /**
     * Collects [id] followed by all descendant folder IDs beneath it in [nodes].
     * Returns [emptyList] if [id] is not present in [nodes].
     */
    fun collectSubtreeIds(
        nodes: List<FolderNode>,
        id: String,
    ): List<String> {
        val target = findNode(nodes, id) ?: return emptyList()
        val out = ArrayList<String>()
        fun walk(node: FolderNode) {
            out.add(node.folder.id)
            for (child in node.children) {
                walk(child)
            }
        }
        walk(target)
        return out
    }

    /**
     * Finds the [FolderNode] matching [id] anywhere in [nodes], or `null` if absent.
     */
    fun findNode(
        nodes: List<FolderNode>,
        id: String,
    ): FolderNode? {
        for (node in nodes) {
            if (node.folder.id == id) return node
            val foundInChild = findNode(node.children, id)
            if (foundInChild != null) return foundInChild
        }
        return null
    }

    /**
     * Summarizes the folder assignment across a selection of notes:
     * - Empty list -> [SharedFolderState.Mixed]
     * - All `null` -> `SharedFolderState.Uniform(null)`
     * - All identical folder ID -> `SharedFolderState.Uniform(id)`
     * - Disagreeing assignments -> [SharedFolderState.Mixed]
     */
    fun sharedFolderState(folderIds: List<String?>): SharedFolderState {
        if (folderIds.isEmpty()) return SharedFolderState.Mixed
        val first = folderIds[0]
        for (i in 1 until folderIds.size) {
            if (folderIds[i] != first) return SharedFolderState.Mixed
        }
        return SharedFolderState.Uniform(first)
    }
}
