package com.adawoodjee.notes.poc.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UndoRedoStackTest {

    private fun snap(body: String, cursor: Int = body.length): EditorSnapshot =
        EditorSnapshot(
            html = "<html>\n<p>$body</p>\n</html>",
            selectionStart = cursor,
            selectionEnd = cursor,
        )

    @Test
    fun coalescesRapidTypingWithinWindowAndSameWord() {
        var now = 1_000L
        val stack = UndoRedoStack(clock = { now })
        val initial = snap("", 0)
        stack.reset(initial)

        assertFalse(stack.canUndo)
        assertFalse(stack.canRedo)

        val typed = listOf("H", "He", "Hel", "Hell", "Hello")
        for (word in typed) {
            now += 120L
            stack.record(snap(word), forceBoundary = false)
        }

        assertTrue(stack.canUndo)
        assertFalse(stack.canRedo)

        // Entire rapid typing burst coalesces into a single undo step back to initial.
        val undone = stack.undo()
        assertEquals(initial, undone)
        assertFalse(stack.canUndo)
        assertTrue(stack.canRedo)

        val redone = stack.redo()
        assertEquals(snap("Hello"), redone)
    }

    @Test
    fun breaksCoalescingOnTimeGapWordBoundaryNewlineAndForcedBoundary() {
        var now = 10_000L
        val stack = UndoRedoStack(clock = { now })
        val s0 = snap("", 0)
        stack.reset(s0)

        // First word coalesced: "Hi "
        now += 100L
        stack.record(snap("H"))
        now += 100L
        stack.record(snap("Hi"))
        now += 100L
        stack.record(snap("Hi "))

        // Word boundary: space -> non-space starts second step: "Hi there"
        now += 100L
        stack.record(snap("Hi t"))
        now += 100L
        stack.record(snap("Hi there"))

        // Time gap > 700ms starts third step: "Hi there!"
        now += 900L
        stack.record(snap("Hi there!"))

        // Forced boundary (formatting toggle) starts fourth step
        now += 50L
        val boldSnap = EditorSnapshot(
            html = "<html>\n<p><b>Hi there!</b></p>\n</html>",
            selectionStart = 9,
            selectionEnd = 9,
        )
        stack.record(boldSnap, forceBoundary = true)

        // Newline / block split starts fifth step
        now += 50L
        val multilineSnap = EditorSnapshot(
            html = "<html>\n<p><b>Hi there!</b></p>\n<p>Next</p>\n</html>",
            selectionStart = 14,
            selectionEnd = 14,
        )
        stack.record(multilineSnap, forceBoundary = false)

        assertEquals(boldSnap, stack.undo())
        assertEquals(snap("Hi there!"), stack.undo())
        assertEquals(snap("Hi there"), stack.undo())
        assertEquals(snap("Hi "), stack.undo())
        assertEquals(s0, stack.undo())
        assertNull(stack.undo())
    }

    @Test
    fun undoRedoRoundtripAndClearsRedoTailOnNewEdit() {
        var now = 5_000L
        val stack = UndoRedoStack(clock = { now })
        val s0 = snap("Zero")
        val s1 = snap("One")
        val s2 = snap("Two")
        val s3 = snap("Three")

        stack.reset(s0)
        stack.record(s1, forceBoundary = true)
        stack.record(s2, forceBoundary = true)

        assertEquals(s1, stack.undo())
        assertTrue(stack.canUndo)
        assertTrue(stack.canRedo)

        // Recording a new edit while mid-history clears redo stack
        now += 1_000L
        stack.record(s3, forceBoundary = true)
        assertFalse(stack.canRedo)
        assertNull(stack.redo())

        assertEquals(s1, stack.undo())
        assertEquals(s0, stack.undo())
        assertFalse(stack.canUndo)
    }

    @Test
    fun respectsMaxHistorySize60() {
        val stack = UndoRedoStack(maxSize = 60)
        stack.reset(snap("Step 0"))

        for (i in 1..75) {
            stack.record(snap("Step $i"), forceBoundary = true)
        }

        var undoSteps = 0
        var lastUndone: EditorSnapshot? = null
        while (stack.canUndo) {
            lastUndone = stack.undo()
            undoSteps++
        }

        // 60 snapshots total => 59 undo transitions back to oldest retained snapshot ("Step 16")
        assertEquals(59, undoSteps)
        assertEquals(snap("Step 16"), lastUndone)
        assertFalse(stack.canUndo)
    }

    @Test
    fun capturedHistorySurvivesEditsAndTracksUndoAndRedo() {
        val stack = UndoRedoStack(maxSize = 5)
        stack.reset(snap("A"))
        stack.record(snap("B"), forceBoundary = true)
        val frozen = stack.capture()
        val json = stack.serialize()
        assertTrue(frozen.revision === stack.capture().revision)
        stack.undo()
        val undone = stack.capture()
        assertTrue(undone.revision !== frozen.revision)
        stack.redo()
        assertTrue(stack.capture().revision !== undone.revision)
        stack.record(snap("C"))
        assertEquals(json, frozen.encode())
        val restored = UndoRedoStack(maxSize = 5)
        assertTrue(restored.restoreFrom(undone.encode(), snap("A").html))
        assertEquals(snap("B"), restored.redo())
    }

    @Test
    fun serializeAndRestoreFromRoundtripsHistoryAndPreservesExternalEditsAndHandlesMalformedJson() {
        val original = UndoRedoStack(maxSize = 5)
        val s0 = snap("Draft 0")
        val s1 = snap("Draft 1")
        val s2 = snap("Draft 2")
        original.reset(s0)
        original.record(s1, forceBoundary = true)
        original.record(s2, forceBoundary = true)
        // Undo once so current = s1 and redo tail = [s2]
        assertEquals(s1, original.undo())

        val json = original.serialize()

        // 1. Exact roundtrip when currentHtml matches restored current (s1): preserves both undo & redo!
        val restoredSame = UndoRedoStack(maxSize = 5)
        assertTrue(restoredSame.restoreFrom(json, currentHtml = s1.html))
        assertEquals(s1, restoredSame.current())
        assertTrue(restoredSame.canUndo)
        assertTrue(restoredSame.canRedo)
        assertEquals(s2, restoredSame.redo())
        assertEquals(s1, restoredSame.undo())
        assertEquals(s0, restoredSame.undo())

        // 2. External edit on another device while closed: currentHtml != s1.html -> appended as new top step!
        val externalHtml = "<html>\n<p>Edited on tablet</p>\n</html>"
        val restoredExternal = UndoRedoStack(maxSize = 5)
        assertTrue(restoredExternal.restoreFrom(json, currentHtml = externalHtml))
        assertEquals(externalHtml, restoredExternal.current()?.html)
        assertTrue("External edit must be undoable back to previous device state", restoredExternal.canUndo)
        assertFalse("Redo tail before external edit is cleared", restoredExternal.canRedo)
        assertEquals(s1, restoredExternal.undo())
        assertEquals(externalHtml, restoredExternal.redo()?.html)

        // 3. Bounding restored entries to smaller maxSize
        val tinyStack = UndoRedoStack(maxSize = 2)
        assertTrue(tinyStack.restoreFrom(json, currentHtml = externalHtml))
        assertEquals(2, tinyStack.size)
        assertEquals(s1, tinyStack.undo())
        assertFalse(tinyStack.canUndo)

        // 4. Malformed or blank JSON returns false without crashing or corrupting existing stack
        assertFalse(tinyStack.restoreFrom("", currentHtml = externalHtml))
        assertFalse(tinyStack.restoreFrom("{not-valid-json", currentHtml = externalHtml))
        assertFalse(tinyStack.restoreFrom("""{"currentIndex":0,"entries":[]}""", currentHtml = externalHtml))
        assertEquals(s1, tinyStack.current())
    }
}
