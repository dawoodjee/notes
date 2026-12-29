package com.adawoodjee.notes.data.sync

import com.adawoodjee.notes.data.db.SyncIssueEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class SyncNoticePolicyTest {
    private val baseNow = Instant.parse("2026-12-29T12:00:00Z")

    @Test
    fun `returns false when issues list is empty even if setting is enabled`() {
        assertFalse(
            SyncNoticePolicy.shouldShowListNoticePill(
                issues = emptyList(),
                showSyncNoticesSetting = false,
                now = baseNow,
            ),
        )
        assertFalse(
            SyncNoticePolicy.shouldShowListNoticePill(
                issues = emptyList(),
                showSyncNoticesSetting = true,
                now = baseNow,
            ),
        )
    }

    @Test
    fun `returns false when setting is OFF and occurrences are 1 to 3 under 24 hours`() {
        val recentFirst = "2026-12-28T13:00:00Z" // 23h ago (< 24h)
        for (count in 1..3) {
            val issue = SyncIssueEntity(
                key = "note:1",
                noteId = "1",
                message = "Merge conflict",
                occurredAt = "2026-12-29T11:55:00Z",
                occurrences = count,
                firstOccurredAt = recentFirst,
            )
            assertFalse(
                "Expected pill hidden for occurrences=$count under 24h when setting OFF",
                SyncNoticePolicy.shouldShowListNoticePill(
                    issues = listOf(issue),
                    showSyncNoticesSetting = false,
                    now = baseNow,
                ),
            )
        }
    }

    @Test
    fun `escalates to true at 4 or more occurrences even under 24 hours`() {
        val issue = SyncIssueEntity(
            key = "app:sync",
            noteId = null,
            message = "HTTP 500",
            occurredAt = "2026-12-29T11:59:00Z",
            occurrences = 4,
            firstOccurredAt = "2026-12-29T11:50:00Z",
        )
        assertTrue(
            SyncNoticePolicy.shouldShowListNoticePill(
                issues = listOf(issue),
                showSyncNoticesSetting = false,
                now = baseNow,
            ),
        )
    }

    @Test
    fun `escalates to true when firstOccurredAt is at least 24 hours old even at 1 occurrence`() {
        val exactly24hOld = SyncIssueEntity(
            key = "note:aged",
            noteId = "aged",
            message = "Note could not be decrypted",
            occurredAt = "2026-12-28T12:00:00Z",
            occurrences = 1,
            firstOccurredAt = "2026-12-28T12:00:00Z",
        )
        assertTrue(
            SyncNoticePolicy.shouldShowListNoticePill(
                issues = listOf(exactly24hOld),
                showSyncNoticesSetting = false,
                now = baseNow,
            ),
        )

        // Blank firstOccurredAt falls back cleanly to occurredAt
        val fallbackOrigin = SyncIssueEntity(
            key = "note:migrated",
            noteId = "migrated",
            message = "Migrated issue",
            occurredAt = "2026-12-28T10:00:00Z",
            occurrences = 1,
            firstOccurredAt = "",
        )
        assertTrue(
            SyncNoticePolicy.shouldShowListNoticePill(
                issues = listOf(fallbackOrigin),
                showSyncNoticesSetting = false,
                now = baseNow,
            ),
        )
    }

    @Test
    fun `returns true immediately for any issue when showSyncNoticesSetting is ON`() {
        val freshIssue = SyncIssueEntity(
            key = "note:fresh",
            noteId = "fresh",
            message = "Fresh sync issue",
            occurredAt = "2026-12-29T11:59:59Z",
            occurrences = 1,
            firstOccurredAt = "2026-12-29T11:59:59Z",
        )
        assertTrue(
            SyncNoticePolicy.shouldShowListNoticePill(
                issues = listOf(freshIssue),
                showSyncNoticesSetting = true,
                now = baseNow,
            ),
        )
    }

    @Test
    fun `malformed timestamp does not throw and treats issue as not aged out`() {
        val malformed = SyncIssueEntity(
            key = "note:bad-ts",
            noteId = "bad-ts",
            message = "Bad timestamp",
            occurredAt = "not-an-iso-date",
            occurrences = 2,
            firstOccurredAt = "also-invalid",
        )
        assertFalse(
            SyncNoticePolicy.shouldShowListNoticePill(
                issues = listOf(malformed),
                showSyncNoticesSetting = false,
                now = baseNow,
            ),
        )
    }
}
