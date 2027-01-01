package com.adawoodjee.notes.poc.ui.list

import com.adawoodjee.notes.data.db.NoteListItem
import java.time.OffsetDateTime
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class NoteGroupSection(
    val header: String,
    val items: List<NoteListItem>,
)

private val MONTH_FORMATTER = DateTimeFormatter.ofPattern("MMMM", Locale.getDefault())
private val TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm")
private val WEEKDAY_FORMATTER = DateTimeFormatter.ofPattern("EEEE", Locale.getDefault())
private val SHORT_DATE_FORMATTER = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())

fun groupNoteListItems(
    items: List<NoteListItem>,
    groupByDate: Boolean = true,
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
): List<NoteGroupSection> {
    if (items.isEmpty()) return emptyList()

    val pinned = items.filter { it.isPinned }
    val unpinned = items.filterNot { it.isPinned }

    val sections = mutableListOf<NoteGroupSection>()
    if (pinned.isNotEmpty()) {
        sections.add(NoteGroupSection(header = "Pinned", items = pinned))
    }

    if (!groupByDate) {
        if (unpinned.isNotEmpty()) {
            sections.add(NoteGroupSection(header = "", items = unpinned))
        }
        return sections
    }

    val buckets = LinkedHashMap<String, MutableList<NoteListItem>>()
    for (item in unpinned) {
        val date = parseLocalDate(item.updatedAt, zoneId)
        val header = when {
            date == null -> "Undated"
            !date.isBefore(today) -> "Today"
            date == today.minusDays(1) -> "Yesterday"
            date.isAfter(today.minusDays(7)) -> "Previous 7 Days"
            date.isAfter(today.minusDays(30)) -> "Previous 30 Days"
            date.year == today.year -> date.format(MONTH_FORMATTER)
            else -> date.year.toString()
        }
        buckets.getOrPut(header) { mutableListOf() }.add(item)
    }

    val undated = buckets.remove("Undated")
    for ((header, bucketItems) in buckets) {
        sections.add(NoteGroupSection(header = header, items = bucketItems))
    }
    if (undated != null) sections.add(NoteGroupSection("Undated", undated))
    return sections
}

fun formatNoteRowDate(
    iso: String,
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
): String = try {
    val zoned = OffsetDateTime.parse(iso).atZoneSameInstant(zoneId)
    val date = zoned.toLocalDate()
    when {
        date == today -> zoned.format(TIME_FORMATTER)
        date == today.minusDays(1) -> "Yesterday"
        date.isAfter(today.minusDays(7)) -> date.format(WEEKDAY_FORMATTER)
        else -> date.format(SHORT_DATE_FORMATTER)
    }
} catch (_: Exception) {
    ""
}

private fun parseLocalDate(iso: String, zoneId: ZoneId): LocalDate? = try {
    OffsetDateTime.parse(iso).atZoneSameInstant(zoneId).toLocalDate()
} catch (_: Exception) {
    null
}
