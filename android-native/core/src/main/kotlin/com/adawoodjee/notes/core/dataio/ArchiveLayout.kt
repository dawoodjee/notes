package com.adawoodjee.notes.core.dataio

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

const val EXPORT_MARKER: String = ".notes-export.json"
const val TRASH_DIR: String = "Recently Deleted"

data class LayoutFolder(
    val id: String,
    val name: String,
    val parentId: String?,
    val includeInNotes: Boolean,
)

data class LayoutNote(
    val id: String,
    val title: String,
    val body: String,
    val folderId: String?,
    val isTrashed: Boolean,
    val decryptFailed: Boolean = false,
)

sealed interface ExportScope {
    data object Everything : ExportScope
    data object AllNotes : ExportScope
    data class Folder(val folderId: String) : ExportScope
}

data class ZipEntryData(
    val path: String,
    val content: String,
)

data class SkippedNote(
    val title: String,
    val reason: String,
)

data class SimplifiedNote(
    val title: String,
    val tags: List<String>,
)

data class ExportPlan(
    val entries: List<ZipEntryData>,
    val noteCount: Int,
    val trashedCount: Int,
    val skipped: List<SkippedNote>,
    val simplified: List<SimplifiedNote>,
)

data class ImportZipEntry(
    val path: String,
    val text: String?,
)

data class ImportFile(
    val stem: String,
    val path: String,
    val text: String,
)

data class ImportDir(
    val name: String,
    val files: List<ImportFile>,
    val dirs: List<ImportDir>,
)

data class TrashedImportFile(
    val stem: String,
    val path: String,
    val text: String,
    val folderPath: List<String>,
) {
    fun toImportFile(): ImportFile = ImportFile(stem = stem, path = path, text = text)
}

data class IgnoredEntry(
    val path: String,
    val reason: String,
)

data class ImportTree(
    val root: ImportDir,
    val trash: List<TrashedImportFile>,
    val ignored: List<IgnoredEntry>,
    val fromThisApp: Boolean,
)

/**
 * Pure archive folder/filename layout and export/import planning.
 * Parity with `lib/dataio/archiveLayout.ts`.
 */
object ArchiveLayout {
    const val EXPORT_MARKER: String = com.adawoodjee.notes.core.dataio.EXPORT_MARKER
    const val TRASH_DIR: String = com.adawoodjee.notes.core.dataio.TRASH_DIR

    private const val MAX_NAME_CODE_POINTS: Int = 100
    private val CONTROL_CHARS_RE: Regex = Regex("[\\u0000-\\u001f\\u007f]")
    private val ILLEGAL_FILENAME_CHARS_RE: Regex = Regex("[/\\\\:*?\"<>|]")
    private val WHITESPACE_RUN_RE: Regex = Regex("\\s+")
    private val EDGE_DOTS_OR_SPACES_RE: Regex = Regex("^[.\\s]+|[.\\s]+$")
    private val WINDOWS_RESERVED_RE: Regex =
        Regex("^(con|prn|aux|nul|com[1-9]|lpt[1-9])$", RegexOption.IGNORE_CASE)
    private val NOTE_EXTENSIONS_RE: Regex =
        Regex("\\.(md|markdown|txt)$", RegexOption.IGNORE_CASE)
    private val HEADING_PREFIX_RE: Regex = Regex("^#{1,6}\\s+")
    private val HEADING_PUNCT_ESCAPE_RE: Regex = Regex("([\\\\`*_\\[\\]<~])")

    fun safeName(raw: String, fallback: String): String {
        var name = raw
            .replace(CONTROL_CHARS_RE, "")
            .replace(ILLEGAL_FILENAME_CHARS_RE, "-")
            .replace(WHITESPACE_RUN_RE, " ")
            .trim()

        name = takeCodePoints(name, MAX_NAME_CODE_POINTS)
        name = name.replace(EDGE_DOTS_OR_SPACES_RE, "")
        if (name.isEmpty()) return fallback
        if (WINDOWS_RESERVED_RE.matches(name)) return "${name}_"
        return name
    }

    fun uniqueName(
        name: String,
        taken: MutableSet<String>,
        suffix: String = "",
    ): String {
        var candidate = name + suffix
        var n = 2
        while (candidate.lowercase() in taken) {
            candidate = "$name ($n)$suffix"
            n++
        }
        taken.add(candidate.lowercase())
        return candidate
    }

    fun planExport(
        folders: List<LayoutFolder>,
        notes: List<LayoutNote>,
        scope: ExportScope,
        exportedAt: String,
        converted: Map<String, MarkdownResult>? = null,
        imagePath: (src: String) -> String? = { null },
    ): ExportPlan {
        val byId = folders.associateBy { it.id }
        val childrenOf = LinkedHashMap<String?, MutableList<LayoutFolder>>()
        for (f in folders) {
            val key = if (f.parentId != null && byId.containsKey(f.parentId)) f.parentId else null
            childrenOf.getOrPut(key) { ArrayList() }.add(f)
        }

        val subtree = HashSet<String>()
        if (scope is ExportScope.Folder) {
            fun walk(id: String) {
                if (!subtree.add(id)) return
                for (child in childrenOf[id].orEmpty()) {
                    walk(child.id)
                }
            }
            walk(scope.folderId)
        }
        val excluded = folders.asSequence()
            .filter { !it.includeInNotes }
            .map { it.id }
            .toSet()

        fun inScope(note: LayoutNote): Boolean {
            if (note.isTrashed) return scope is ExportScope.Everything
            return when (scope) {
                is ExportScope.Everything -> true
                is ExportScope.Folder -> note.folderId != null && note.folderId in subtree
                is ExportScope.AllNotes -> note.folderId == null || note.folderId !in excluded
            }
        }

        val dirName = HashMap<String, String>(folders.size)
        val rootTaken = HashSet<String>()
        val hasTrash = scope is ExportScope.Everything && notes.any { it.isTrashed }
        if (hasTrash) {
            rootTaken.add(TRASH_DIR.lowercase())
        }

        fun assign(parentKey: String?, taken: MutableSet<String>) {
            val kids = childrenOf[parentKey].orEmpty()
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
            for (f in kids) {
                dirName[f.id] = uniqueName(safeName(f.name, "Untitled folder"), taken)
                assign(f.id, HashSet())
            }
        }
        assign(null, rootTaken)

        fun pathOf(folderId: String?): String {
            val parts = ArrayDeque<String>()
            var current = folderId?.let { byId[it] }
            val visited = HashSet<String>()
            while (current != null && visited.add(current.id)) {
                parts.addFirst(dirName.getValue(current.id))
                if (scope is ExportScope.Folder && current.id == scope.folderId) break
                current = current.parentId?.let { byId[it] }
            }
            return if (parts.isNotEmpty()) "${parts.joinToString("/")}/" else ""
        }

        val fileEntries = ArrayList<ZipEntryData>()
        var noteCount = 0
        var trashedCount = 0
        val skipped = ArrayList<SkippedNote>()
        val simplified = ArrayList<SimplifiedNote>()
        val takenIn = HashMap<String, MutableSet<String>>()
        val dirs = HashSet<String>()

        fun addDir(path: String) {
            val parts = path.split('/').filter { it.isNotEmpty() }
            for (i in 1..parts.size) {
                dirs.add("${parts.subList(0, i).joinToString("/")}/")
            }
        }

        for (note in notes) {
            if (!inScope(note)) continue
            if (note.decryptFailed) {
                skipped.add(
                    SkippedNote(
                        title = note.title.ifEmpty { "Unreadable note" },
                        reason = "could not be decrypted on this device",
                    ),
                )
                continue
            }

            var dir = pathOf(note.folderId)
            if (note.isTrashed) {
                dir = "$TRASH_DIR/$dir"
            }

            val result = converted?.get(note.id) ?: MarkdownCodec.htmlToMarkdown(note.body) { src ->
                imagePath(src)?.let { "../".repeat(dir.count { c -> c == '/' }) + it }
            }
            val taken = takenIn.getOrPut(dir) { HashSet() }
            val file = uniqueName(safeName(note.title, "Untitled"), taken, ".md")

            if (dir.isNotEmpty()) addDir(dir)
            fileEntries.add(ZipEntryData(path = dir + file, content = result.markdown))
            if (result.unmappedTags.isNotEmpty()) {
                simplified.add(SimplifiedNote(title = note.title, tags = result.unmappedTags))
            }
            if (note.isTrashed) {
                trashedCount++
            } else {
                noteCount++
            }
        }

        for (f in folders) {
            if (scope is ExportScope.Folder && f.id !in subtree) continue
            if (scope is ExportScope.AllNotes && f.id in excluded) continue
            val folderPath = pathOf(f.id)
            if (folderPath.isNotEmpty()) addDir(folderPath)
        }

        val markerJson = Json.encodeToString(
            buildJsonObject {
                put("app", "notes")
                put("format", 1)
                put("exportedAt", exportedAt)
            },
        ) + "\n"

        val allEntries = ArrayList<ZipEntryData>(1 + dirs.size + fileEntries.size)
        allEntries.add(ZipEntryData(path = EXPORT_MARKER, content = markerJson))
        for (dirPath in dirs.sorted()) {
            allEntries.add(ZipEntryData(path = dirPath, content = ""))
        }
        allEntries.addAll(fileEntries)

        return ExportPlan(
            entries = allEntries,
            noteCount = noteCount,
            trashedCount = trashedCount,
            skipped = skipped,
            simplified = simplified,
        )
    }

    fun buildImportTree(entries: List<ImportZipEntry>): ImportTree {
        class MutableDir(val name: String) {
            val files = ArrayList<ImportFile>()
            val dirs = ArrayList<MutableDir>()

            fun toImmutable(): ImportDir = ImportDir(
                name = name,
                files = files.toList(),
                dirs = dirs.map { it.toImmutable() },
            )
        }

        val root = MutableDir("")
        val ignored = ArrayList<IgnoredEntry>()
        var markerDir: String? = null

        fun dirAt(segments: List<String>): MutableDir {
            var node = root
            for (seg in segments) {
                var next = node.dirs.firstOrNull { it.name == seg }
                if (next == null) {
                    next = MutableDir(seg)
                    node.dirs.add(next)
                }
                node = next
            }
            return node
        }

        for (entry in entries) {
            val segments = entry.path
                .replace('\\', '/')
                .split('/')
                .filter { it.isNotEmpty() && it != "." && it != ".." }
            if (segments.isEmpty()) continue

            val isDir = entry.path.endsWith("/") || entry.path.endsWith("\\") || entry.text == null
            val name = segments.last()

            if (segments[0] == "__MACOSX") continue
            if (!isDir && name == EXPORT_MARKER) {
                markerDir = segments.dropLast(1).joinToString("/")
                continue
            }
            if (segments.any { it.startsWith(".") }) continue

            if (isDir) {
                dirAt(segments)
                continue
            }
            if (!NOTE_EXTENSIONS_RE.containsMatchIn(name)) {
                ignored.add(
                    IgnoredEntry(
                        path = segments.joinToString("/"),
                        reason = "not a Markdown or text file",
                    ),
                )
                continue
            }

            val cleanText = entry.text.orEmpty().removePrefix("\uFEFF")
            val stem = name.replace(NOTE_EXTENSIONS_RE, "")
            dirAt(segments.dropLast(1)).files.add(
                ImportFile(
                    stem = stem,
                    path = segments.joinToString("/"),
                    text = cleanText,
                ),
            )
        }

        var top = root.toImmutable()
        var topPath = ""
        while (top.files.isEmpty() && top.dirs.size == 1 && topPath != markerDir) {
            top = top.dirs[0]
            topPath = if (topPath.isEmpty()) top.name else "$topPath/${top.name}"
        }

        val trash = ArrayList<TrashedImportFile>()
        val trashDir = top.dirs.firstOrNull { it.name == TRASH_DIR }
        if (trashDir != null) {
            fun collect(d: ImportDir, folderPath: List<String>) {
                for (f in d.files) {
                    trash.add(
                        TrashedImportFile(
                            stem = f.stem,
                            path = f.path,
                            text = f.text,
                            folderPath = folderPath,
                        ),
                    )
                }
                for (sub in d.dirs) {
                    collect(sub, folderPath + sub.name)
                }
            }
            collect(trashDir, emptyList())
            top = top.copy(dirs = top.dirs.filter { it !== trashDir })
        }

        return ImportTree(
            root = top,
            trash = trash,
            ignored = ignored,
            fromThisApp = markerDir != null,
        )
    }

    fun withTitleHeading(markdown: String, stem: String): String {
        val firstLine = markdown.split('\n').firstOrNull { it.trim().isNotEmpty() }?.trim().orEmpty()
        val firstText = firstLine.replace(HEADING_PREFIX_RE, "").trim()
        if (firstText.equals(stem.trim(), ignoreCase = true)) {
            return markdown
        }
        val escapedStem = stem.replace(HEADING_PUNCT_ESCAPE_RE, "\\\\$1")
        val heading = "# $escapedStem"
        return if (markdown.trim().isNotEmpty()) "$heading\n\n$markdown" else "$heading\n"
    }

    private fun takeCodePoints(text: String, maxCodePoints: Int): String {
        if (text.length <= maxCodePoints) return text
        val count = text.codePointCount(0, text.length)
        if (count <= maxCodePoints) return text
        val endIdx = text.offsetByCodePoints(0, maxCodePoints)
        return text.substring(0, endIdx)
    }
}
