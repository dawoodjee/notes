package com.adawoodjee.notes.poc.editor

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class EditorSnapshot(
    val html: String,
    val selectionStart: Int,
    val selectionEnd: Int,
)

@Serializable
private data class SerializedSnapshot(
    val html: String,
    val selectionStart: Int = 0,
    val selectionEnd: Int = 0,
)

@Serializable
private data class SerializedUndoHistory(
    val currentIndex: Int,
    val entries: List<SerializedSnapshot>,
)

/**
 * Pure, coalesced snapshot undo/redo stack for rich note editing.
 *
 * - Coalesces rapid typing within [coalesceWindowMs] (~700ms) inside the same block & word run.
 * - Breaks coalescing automatically on time gaps, word boundaries, block/newline splits, pastes,
 *   markup/tag changes, or explicit [forceBoundary] actions (formatting toggles, checkbox ticks).
 * - Retains at most [maxSize] snapshots (default 60).
 */
class UndoRedoStack(
    private val maxSize: Int = DEFAULT_MAX_SIZE,
    private val coalesceWindowMs: Long = DEFAULT_COALESCE_WINDOW_MS,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    init {
        require(maxSize >= 2) { "maxSize must be >= 2, got $maxSize" }
    }

    private val entries = ArrayDeque<EditorSnapshot>(maxSize)
    private var currentIndex: Int = -1
    private var lastRecordTimeMs: Long = 0L
    private var lastEditCoalescible: Boolean = false

    val canUndo: Boolean
        get() = currentIndex > 0

    val canRedo: Boolean
        get() = currentIndex >= 0 && currentIndex < entries.lastIndex

    val size: Int
        get() = entries.size

    fun current(): EditorSnapshot? =
        if (currentIndex in entries.indices) entries[currentIndex] else null

    fun reset(initial: EditorSnapshot) {
        revision = Any()
        entries.clear()
        entries.addLast(initial)
        currentIndex = 0
        lastRecordTimeMs = clock()
        lastEditCoalescible = false
    }

    // Enrich the edit in place. Typing since the request must stay independently undoable.
    internal fun completeLink(action: EditorSnapshot, before: String, after: String, occurrence: Int) {
        val first = entries.indexOfFirst { it === action }
        if (first < 0) return
        for (i in first..currentIndex) {
            val entry = entries[i]
            var start = -before.length
            repeat(occurrence + 1) {
                start = entry.html.indexOf(before, start + before.length)
                if (start < 0) return
            }
            entries[i] = entry.copy(html = entry.html.replaceRange(start, start + before.length, after))
            revision = Any()
        }
    }

    fun breakCoalescing() {
        lastEditCoalescible = false
    }

    fun record(
        snapshot: EditorSnapshot,
        forceBoundary: Boolean = false,
        timestampMs: Long = clock(),
    ) {
        revision = Any()
        if (entries.isEmpty()) {
            entries.addLast(snapshot)
            currentIndex = 0
            lastRecordTimeMs = timestampMs
            lastEditCoalescible = !forceBoundary
            return
        }

        val active = entries[currentIndex]
        if (active.html == snapshot.html) {
            entries[currentIndex] = snapshot
            if (forceBoundary) {
                lastEditCoalescible = false
            }
            return
        }

        // Discard any redo tail ahead of currentIndex.
        while (entries.lastIndex > currentIndex) {
            entries.removeLast()
        }

        val elapsed = (timestampMs - lastRecordTimeMs).coerceAtLeast(0L)
        val coalesce = !forceBoundary &&
            lastEditCoalescible &&
            currentIndex > 0 &&
            shouldCoalesce(prev = active, next = snapshot, elapsedMs = elapsed)

        if (coalesce) {
            entries[currentIndex] = snapshot
        } else {
            entries.addLast(snapshot)
            currentIndex = entries.lastIndex
            while (entries.size > maxSize) {
                entries.removeFirst()
                currentIndex = (currentIndex - 1).coerceAtLeast(0)
            }
        }

        lastRecordTimeMs = timestampMs
        lastEditCoalescible = !forceBoundary
    }

    fun undo(): EditorSnapshot? {
        if (!canUndo) return null
        revision = Any()
        currentIndex--
        lastEditCoalescible = false
        return entries[currentIndex]
    }

    fun redo(): EditorSnapshot? {
        if (!canRedo) return null
        revision = Any()
        currentIndex++
        lastEditCoalescible = false
        return entries[currentIndex]
    }

    // Capture only immutable values on the editor thread. A fresh identity also
    // distinguishes a newly mounted editor with the same history length.
    internal class Export(val revision: Any, val encode: () -> String)
    private var revision = Any()

    fun serialize(): String = capture().encode()

    internal fun capture(): Export {
        val payload = SerializedUndoHistory(
            currentIndex = currentIndex,
            entries = entries.map { snap ->
                SerializedSnapshot(
                    html = snap.html,
                    selectionStart = snap.selectionStart,
                    selectionEnd = snap.selectionEnd,
                )
            },
        )
        return Export(revision) { historyJson.encodeToString(payload) }
    }

    /**
     * Restores persisted undo/redo snapshots from [serialized].
     *
     * - Bounds restored entries to [maxSize].
     * - If [currentHtml] differs from the restored active entry (e.g. an edit synced from another
     *   device while closed), appends [currentHtml] as a new top undoable step rather than discarding
     *   prior history.
     * - Returns `false` without modifying current state if [serialized] is malformed or empty.
     */
    fun restoreFrom(serialized: String, currentHtml: String): Boolean {
        if (serialized.isBlank()) return false
        val decoded = try {
            historyJson.decodeFromString<SerializedUndoHistory>(serialized)
        } catch (_: Exception) {
            return false
        }
        if (decoded.entries.isEmpty()) return false

        val rawIndex = decoded.currentIndex.coerceIn(0, decoded.entries.lastIndex)
        val excess = (decoded.entries.size - maxSize).coerceAtLeast(0)
        val boundedList = if (excess > 0) {
            decoded.entries.subList(excess, decoded.entries.size)
        } else {
            decoded.entries
        }
        var adjustedIndex = (rawIndex - excess).coerceIn(0, boundedList.lastIndex)

        val rebuilt = ArrayDeque<EditorSnapshot>(maxSize)
        for (item in boundedList) {
            rebuilt.addLast(
                EditorSnapshot(
                    html = item.html,
                    selectionStart = item.selectionStart.coerceAtLeast(0),
                    selectionEnd = item.selectionEnd.coerceAtLeast(0),
                ),
            )
        }

        if (rebuilt[adjustedIndex].html != currentHtml) {
            while (rebuilt.lastIndex > adjustedIndex) {
                rebuilt.removeLast()
            }
            rebuilt.addLast(
                EditorSnapshot(
                    html = currentHtml,
                    selectionStart = 0,
                    selectionEnd = 0,
                ),
            )
            while (rebuilt.size > maxSize) {
                rebuilt.removeFirst()
            }
            adjustedIndex = rebuilt.lastIndex
        }

        revision = Any()
        entries.clear()
        entries.addAll(rebuilt)
        currentIndex = adjustedIndex
        lastRecordTimeMs = clock()
        lastEditCoalescible = false
        return true
    }

    private fun shouldCoalesce(
        prev: EditorSnapshot,
        next: EditorSnapshot,
        elapsedMs: Long,
    ): Boolean {
        if (elapsedMs > coalesceWindowMs) return false

        val prevHtml = prev.html
        val nextHtml = next.html
        if (countNewlines(prevHtml) != countNewlines(nextHtml)) return false

        // Compute common prefix & suffix to inspect the exact edit delta.
        val minLen = minOf(prevHtml.length, nextHtml.length)
        var prefixLen = 0
        while (prefixLen < minLen && prevHtml[prefixLen] == nextHtml[prefixLen]) {
            prefixLen++
        }

        var prevSuffix = prevHtml.length
        var nextSuffix = nextHtml.length
        while (
            prevSuffix > prefixLen &&
            nextSuffix > prefixLen &&
            prevHtml[prevSuffix - 1] == nextHtml[nextSuffix - 1]
        ) {
            prevSuffix--
            nextSuffix--
        }

        val removedLen = prevSuffix - prefixLen
        val insertedLen = nextSuffix - prefixLen

        // Paste / large deletion or simultaneous replace breaks coalescing.
        if (removedLen > MAX_COALESCE_DELTA_CHARS || insertedLen > MAX_COALESCE_DELTA_CHARS) {
            return false
        }
        if (removedLen > 0 && insertedLen > 0) {
            return false
        }

        // Any markup tag edit (`<` / `>`) breaks coalescing.
        for (i in prefixLen until prevSuffix) {
            val ch = prevHtml[i]
            if (ch == '<' || ch == '>') return false
        }
        for (i in prefixLen until nextSuffix) {
            val ch = nextHtml[i]
            if (ch == '<' || ch == '>') return false
        }

        // Word boundary: transitioning from trailing space to the start of a new word.
        if (insertedLen > 0 && removedLen == 0 && prefixLen > 0) {
            val charBefore = prevHtml[prefixLen - 1]
            val firstInserted = nextHtml[prefixLen]
            if ((charBefore == ' ' || charBefore == '\u00a0') && !firstInserted.isWhitespace()) {
                return false
            }
        }

        return true
    }

    private fun countNewlines(text: String): Int {
        var count = 0
        for (ch in text) {
            if (ch == '\n') count++
        }
        return count
    }

    companion object {
        const val DEFAULT_MAX_SIZE: Int = 60
        const val DEFAULT_COALESCE_WINDOW_MS: Long = 700L
        private const val MAX_COALESCE_DELTA_CHARS: Int = 20

        private val historyJson: Json = Json {
            ignoreUnknownKeys = true
        }
    }
}
