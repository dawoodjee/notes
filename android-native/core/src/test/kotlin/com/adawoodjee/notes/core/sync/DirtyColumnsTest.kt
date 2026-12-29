package com.adawoodjee.notes.core.sync

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DirtyColumnsTest {

    @Test
    fun `encode and decode roundtrip exact Postgres column names`() {
        assertEquals("", encode(emptySet()))
        assertEquals(emptySet<NoteColumn>(), decode(""))
        assertEquals(emptySet<NoteColumn>(), decode("   "))

        val cols = setOf(
            NoteColumn.IS_PINNED,
            NoteColumn.UPDATED_AT,
            NoteColumn.FOLDER_ID,
            NoteColumn.IS_TRASHED,
            NoteColumn.TRASHED_AT,
            NoteColumn.IS_HIDDEN_FROM_API,
        )
        val raw = encode(cols)
        assertEquals("is_pinned,is_trashed,trashed_at,folder_id,is_hidden_from_api,updated_at", raw)
        assertEquals(cols, decode(raw))
    }

    @Test
    fun `markDirty accumulates columns and collapses to ALL wildcard`() {
        var dirty = ""
        dirty = markDirty(dirty, NoteColumn.IS_PINNED, NoteColumn.UPDATED_AT)
        assertEquals("is_pinned,updated_at", dirty)

        dirty = markDirty(dirty, NoteColumn.FOLDER_ID, NoteColumn.IS_PINNED)
        assertEquals("is_pinned,folder_id,updated_at", dirty)

        dirty = markDirty(dirty, NoteColumn.ALL)
        assertEquals("*", dirty)
        assertEquals(setOf(NoteColumn.ALL), decode(dirty))

        // Once ALL, marking more columns stays "*"
        dirty = markDirty(dirty, NoteColumn.TITLE)
        assertEquals("*", dirty)
    }

    @Test
    fun `isMetadataOnly detects metadata edits vs body edits vs empty vs ALL`() {
        assertFalse(isMetadataOnly(emptySet()))
        assertFalse(isMetadataOnly(setOf(NoteColumn.ALL)))
        assertFalse(isMetadataOnly(setOf(NoteColumn.BODY)))
        assertFalse(isMetadataOnly(setOf(NoteColumn.BODY, NoteColumn.TITLE, NoteColumn.UPDATED_AT)))

        assertTrue(isMetadataOnly(setOf(NoteColumn.IS_PINNED, NoteColumn.UPDATED_AT)))
        assertTrue(isMetadataOnly(setOf(NoteColumn.IS_TRASHED, NoteColumn.TRASHED_AT, NoteColumn.UPDATED_AT)))
        assertTrue(isMetadataOnly(setOf(NoteColumn.FOLDER_ID)))
        assertTrue(isMetadataOnly(setOf(NoteColumn.IS_HIDDEN_FROM_API)))
        assertTrue(isMetadataOnly(setOf(NoteColumn.TITLE, NoteColumn.UPDATED_AT)))
    }
}
