package com.adawoodjee.notes.core.counts

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant

class WeeklyCountsDiaryTest {
    private fun ms(iso: String): Long {
        val full = if (iso.length == 10) "${iso}T12:00:00Z" else iso
        return Instant.parse(full).toEpochMilli()
    }

    @Test
    fun `weekOf always computes UTC Monday including across year boundaries`() {
        assertEquals("2027-01-04", WeeklyCountsDiary.weekOf(ms("2027-01-04")))
        assertEquals("2027-01-04", WeeklyCountsDiary.weekOf(ms("2027-01-10T23:59:59Z")))
        assertEquals("2027-01-11", WeeklyCountsDiary.weekOf(ms("2027-01-11T00:00:00Z")))
        assertEquals("2026-12-28", WeeklyCountsDiary.weekOf(ms("2027-01-01")))
    }

    @Test
    fun `choose no wipes all history and nothing is recorded without yes`() {
        val wed = ms("2027-01-06")
        val fresh = WeeklyCountsDiary.firstOpening(wed, alreadyHere = false)
        assertFalse(WeeklyCountsDiary.isDue(fresh, ms("2027-02-06")))

        // Recording before 'yes' is a complete no-op
        val untouched = WeeklyCountsDiary.recordFeature(
            WeeklyCountsDiary.recordTime(
                WeeklyCountsDiary.recordOpen(fresh, wed),
                seconds = 600L,
                epochMs = wed,
            ),
            feature = "search",
            epochMs = wed,
        )
        assertEquals(fresh, untouched)

        // Opting in records usage; opting out ('no') wipes everything except choice = "no"
        var active = WeeklyCountsDiary.choose(fresh, "yes", wed)
        active = WeeklyCountsDiary.recordTime(active, seconds = 1200L, epochMs = wed)
        active = WeeklyCountsDiary.recordFeature(active, feature = "folders", epochMs = wed)
        val msg = WeeklyCountsDiary.buildAnonymousMessage(
            diary = active,
            epochMs = wed,
            noteCount = 12,
            syncEnabled = true,
            appVersion = "1.0.0",
        )
        active = WeeklyCountsDiary.markSent(active, msg, wed)
        assertNotNull(active.last)

        val wiped = WeeklyCountsDiary.choose(active, "no", ms("2027-01-07"))
        assertEquals(WeeklyDiary(v = 1, choice = "no"), wiped)
        assertEquals("""{"v":1,"choice":"no"}""", WeeklyCountsDiary.encode(wiped))

        // Re-enabling after 'no' reports "joined later", never leaking prior start date
        val rejoined = WeeklyCountsDiary.choose(wiped, "yes", ms("2027-01-07"))
        val rejoinedMsg = WeeklyCountsDiary.buildAnonymousMessage(
            diary = rejoined,
            epochMs = ms("2027-01-07"),
            noteCount = 2,
            syncEnabled = false,
            appVersion = "1.0.0",
        )
        assertEquals("joined later", rejoinedMsg.started)
    }

    @Test
    fun `recordOpen recordTime recordFeature buildAnonymousMessage and thisWeekHere match diary parity`() {
        val wed = ms("2027-01-06")
        var diary = WeeklyCountsDiary.choose(
            WeeklyCountsDiary.firstOpening(wed, alreadyHere = false),
            "yes",
            wed,
        )
        // First week message has null lastWeek and "this week" started label
        val firstMsg = WeeklyCountsDiary.buildAnonymousMessage(
            diary = diary,
            epochMs = wed,
            noteCount = 3,
            syncEnabled = false,
            appVersion = "0.5.0",
        )
        assertEquals("this week", firstMsg.started)
        assertTrue(firstMsg.firstThisMonth)
        assertFalse(firstMsg.backAfterABreak)
        assertEquals("1-4", firstMsg.notes)
        assertNull(firstMsg.lastWeek)
        diary = WeeklyCountsDiary.markSent(diary, firstMsg, wed)

        // Add usage across two days in week 1, features in reverse order + unknown feature ignored
        diary = WeeklyCountsDiary.recordTime(diary, seconds = 4_350L, epochMs = wed)
        diary = WeeklyCountsDiary.recordFeature(diary, feature = "folders", epochMs = wed)
        diary = WeeklyCountsDiary.recordFeature(diary, feature = "search", epochMs = wed)
        diary = WeeklyCountsDiary.recordFeature(diary, feature = "unknown_private_feature", epochMs = wed)
        diary = WeeklyCountsDiary.recordOpen(diary, ms("2027-01-08"))

        // thisWeekHere reports exact device-local figures
        assertEquals(
            ThisWeekSummary(
                days = "2 of 7",
                time = "1 h 12 min",
                used = "Search, folders",
            ),
            WeeklyCountsDiary.thisWeekHere(diary, ms("2027-01-08")),
        )

        // Next Monday (2027-01-11): rotates week 1 into `before` and builds coarse anonymous ranges
        val nextMon = ms("2027-01-11")
        diary = WeeklyCountsDiary.recordOpen(diary, nextMon)
        assertTrue(WeeklyCountsDiary.isDue(diary, nextMon))
        val week2Msg = WeeklyCountsDiary.buildAnonymousMessage(
            diary = diary,
            epochMs = nextMon,
            noteCount = 125,
            syncEnabled = true,
            appVersion = "0.5.0",
        )
        assertEquals(
            WeeklyMessage(
                on = "android",
                version = "0.5.0",
                sync = true,
                started = "1 week ago",
                firstThisMonth = false,
                backAfterABreak = false,
                notes = "100+",
                lastWeek = LastWeekRange(
                    days = "2-3",
                    time = "30-120 min",
                    used = listOf("search", "folders"),
                ),
            ),
            week2Msg,
        )

        // Encode/decode round-trip and malformed JSON rejection
        diary = WeeklyCountsDiary.markSent(diary, week2Msg, nextMon)
        val encoded = WeeklyCountsDiary.encode(diary)
        assertFalse(encoded.contains("2027-01-06"), "Individual dates from prior week must be dropped after markSent")
        assertEquals(diary, WeeklyCountsDiary.decode(encoded))
        assertNull(WeeklyCountsDiary.decode(null))
        assertNull(WeeklyCountsDiary.decode(""))
        assertNull(WeeklyCountsDiary.decode("[]"))
        assertNull(WeeklyCountsDiary.decode("""{"v":2,"choice":"yes"}"""))
        assertNull(WeeklyCountsDiary.decode("""{"v":1,"choice":"invalid"}"""))
    }
}
