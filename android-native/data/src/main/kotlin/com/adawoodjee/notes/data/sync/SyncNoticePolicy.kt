package com.adawoodjee.notes.data.sync

import com.adawoodjee.notes.data.db.SyncIssueEntity
import java.time.Duration
import java.time.Instant

/**
 * Escalation policy governing when durable [SyncIssueEntity] rows surface on the main Notes list.
 *
 * Routine connectivity hiccups are excluded before reaching `sync_issues`; genuine sync issues
 * stay tucked inside Settings > Advanced until they either persist past [ESCALATION_OCCURRENCES_THRESHOLD]
 * repeated occurrences (`>= 4`) or remain unresolved for at least [ESCALATION_AGE_HOURS] hours,
 * unless the user explicitly enables [showSyncNoticesSetting].
 */
object SyncNoticePolicy {
    const val ESCALATION_OCCURRENCES_THRESHOLD: Int = 3
    const val ESCALATION_AGE_HOURS: Long = 24L

    fun shouldShowListNoticePill(
        issues: List<SyncIssueEntity>,
        showSyncNoticesSetting: Boolean,
        now: Instant = Instant.now(),
    ): Boolean {
        if (issues.isEmpty()) return false
        if (showSyncNoticesSetting) return true
        return issues.any { issue ->
            if (issue.occurrences > ESCALATION_OCCURRENCES_THRESHOLD) {
                true
            } else {
                val originIso = issue.firstOccurredAt.ifBlank { issue.occurredAt }
                val agedOut = try {
                    Duration.between(Instant.parse(originIso), now).toHours() >= ESCALATION_AGE_HOURS
                } catch (_: Exception) {
                    false
                }
                agedOut
            }
        }
    }
}
