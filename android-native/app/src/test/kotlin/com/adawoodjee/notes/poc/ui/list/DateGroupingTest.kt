package com.adawoodjee.notes.poc.ui.list

import com.adawoodjee.notes.data.db.NoteListItem
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class DateGroupingTest {
    private val today = LocalDate.of(2026, 12, 30)
    private val zone = ZoneOffset.ofHours(2)
    private fun note(days: Long) = NoteListItem(
        "$days", "", "", "${today.minusDays(days)}T08:00:00Z", false, null, false, "clean", false,
    )

    @Test fun calendarBucketsMatchOriginalList() {
        val rows = listOf(note(2).copy(updatedAt = "?"), note(45).copy(isPinned = true)) +
            listOf(-1L, 0L, 1L, 6L, 7L, 29L, 30L, 400L, 500L).map(::note)
        val groups = groupNoteListItems(rows, true, today, zone)
        assertEquals(listOf("Pinned", "Today", "Yesterday", "Previous 7 Days", "Previous 30 Days",
            today.minusDays(30).month.getDisplayName(TextStyle.FULL, Locale.getDefault()), "2025", "Undated"),
            groups.map { it.header })
        assertEquals(rows.size, groups.sumOf { it.items.size })
        assertEquals(listOf("Pinned", ""), groupNoteListItems(rows, false, today, zone).map { it.header })
    }

    @Test fun metadataUsesLocalMidnightAndWeekday() {
        assertEquals("00:05", formatNoteRowDate("2026-12-29T22:05:00Z", today, zone))
        val synced = note(0).copy(updatedAt = "2026-12-29T22:05:00.123456+00:00")
        assertEquals("00:05", formatNoteRowDate(synced.updatedAt, today, zone))
        assertEquals("Today", groupNoteListItems(listOf(synced), true, today, zone).single().header)
        assertEquals("Yesterday", formatNoteRowDate(note(1).updatedAt, today, zone))
        assertEquals(today.minusDays(6).dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()),
            formatNoteRowDate(note(6).updatedAt, today, zone))
    }
}
