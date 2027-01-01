package com.adawoodjee.notes.core.counts

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToLong

val WEEKLY_FEATURES: List<String> = listOf(
    "search",
    "find",
    "folders",
    "pins",
    "checklists",
    "lists",
    "headings",
    "colours",
    "lock",
    "files",
)

@Serializable
data class DiaryWeek(
    val week: String,
    val days: List<String> = emptyList(),
    val seconds: Long = 0L,
    val used: List<String> = emptyList(),
)

@Serializable
data class LastWeekRange(
    val days: String,
    val time: String,
    val used: List<String>,
)

@Serializable
data class WeeklyMessage(
    val on: String,
    val version: String,
    val sync: Boolean,
    val started: String,
    @SerialName("first_this_month")
    val firstThisMonth: Boolean,
    @SerialName("back_after_a_break")
    val backAfterABreak: Boolean,
    val notes: String,
    @SerialName("last_week")
    val lastWeek: LastWeekRange? = null,
)

@Serializable
data class WeeklyDiary(
    val v: Int = 1,
    val choice: String = WeeklyCountsDiary.CHOICE_UNASKED,
    val started: String? = null,
    val card: List<String>? = null,
    val counted: Boolean? = null,
    val sent: String? = null,
    val now: DiaryWeek? = null,
    val before: DiaryWeek? = null,
    val last: WeeklyMessage? = null,
)

data class ThisWeekSummary(
    val days: String,
    val time: String,
    val used: String,
)

data class CardPromptDecision(
    val show: Boolean,
    val diary: WeeklyDiary,
)

/**
 * Anonymous, zero-ID, zero-PII device-side weekly diary and coarse-range summary builder.
 * Exact parity with `lib/counts/diary.ts`.
 */
@OptIn(ExperimentalSerializationApi::class)
object WeeklyCountsDiary {
    const val CHOICE_UNASKED: String = "unasked"
    const val CHOICE_YES: String = "yes"
    const val CHOICE_NO: String = "no"

    private const val CARD_DAYS: Int = 3
    private const val CARD_REST_DAYS: Long = 30L
    private val RETURN_MILESTONE_WEEKS: Set<Int> = setOf(1, 4, 8, 12)
    private val VALID_CHOICES: Set<String> = setOf(CHOICE_UNASKED, CHOICE_YES, CHOICE_NO)

    private val diaryJson: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun dayOf(epochMs: Long): String =
        Instant.ofEpochMilli(epochMs).atOffset(ZoneOffset.UTC).toLocalDate().toString()

    /**
     * Returns the ISO-8601 date (`YYYY-MM-DD`) of the Monday of [epochMs]'s week in UTC.
     */
    fun weekOf(epochMs: Long): String {
        val utcDate = Instant.ofEpochMilli(epochMs).atOffset(ZoneOffset.UTC).toLocalDate()
        val sinceMonday = (utcDate.dayOfWeek.value - 1).toLong()
        return utcDate.minusDays(sinceMonday).toString()
    }

    fun firstOpening(epochMs: Long, alreadyHere: Boolean = false): WeeklyDiary =
        WeeklyDiary(
            v = 1,
            choice = CHOICE_UNASKED,
            started = if (alreadyHere) null else weekOf(epochMs),
            card = emptyList(),
        )

    fun cardFor(
        diary: WeeklyDiary,
        epochMs: Long,
        hasWritten: Boolean,
    ): CardPromptDecision {
        if (diary.choice != CHOICE_UNASKED || !hasWritten) {
            return CardPromptDecision(show = false, diary = diary)
        }
        val today = dayOf(epochMs)
        val shown = diary.card.orEmpty()
        if (today in shown) {
            return CardPromptDecision(show = true, diary = diary)
        }
        if (shown.size < CARD_DAYS) {
            return CardPromptDecision(
                show = true,
                diary = diary.copy(card = shown + today),
            )
        }
        if (abs(daysBetween(shown[0], today)) < CARD_REST_DAYS) {
            return CardPromptDecision(show = false, diary = diary)
        }
        return CardPromptDecision(
            show = true,
            diary = diary.copy(card = listOf(today)),
        )
    }

    /**
     * Applies the user's `"yes"` or `"no"` choice. Choosing `"no"` erases all recorded dates,
     * weeks, and history, retaining only `WeeklyDiary(v = 1, choice = "no")`.
     */
    fun choose(diary: WeeklyDiary, choice: String, epochMs: Long): WeeklyDiary {
        if (choice == CHOICE_NO) {
            return WeeklyDiary(v = 1, choice = CHOICE_NO)
        }
        if (choice != CHOICE_YES) return diary
        if (diary.choice == CHOICE_YES) return diary
        val isNew = diary.started == weekOf(epochMs)
        return recordOpen(
            WeeklyDiary(
                v = 1,
                choice = CHOICE_YES,
                started = if (isNew) diary.started else null,
            ),
            epochMs,
        )
    }

    fun recordOpen(diary: WeeklyDiary, epochMs: Long): WeeklyDiary {
        if (diary.choice != CHOICE_YES) return diary
        val rotated = ensureThisWeek(diary, epochMs)
        val currentWeek = rotated.now!!
        val today = dayOf(epochMs)
        if (today in currentWeek.days) return rotated
        return rotated.copy(
            now = currentWeek.copy(days = currentWeek.days + today),
        )
    }

    fun recordTime(diary: WeeklyDiary, seconds: Long, epochMs: Long): WeeklyDiary {
        if (diary.choice != CHOICE_YES || seconds <= 0L) return diary
        val opened = recordOpen(diary, epochMs)
        val currentWeek = opened.now!!
        return opened.copy(
            now = currentWeek.copy(seconds = currentWeek.seconds + seconds),
        )
    }

    fun recordFeature(diary: WeeklyDiary, feature: String, epochMs: Long): WeeklyDiary {
        if (diary.choice != CHOICE_YES || feature !in WEEKLY_FEATURES) return diary
        val rotated = ensureThisWeek(diary, epochMs)
        val currentWeek = rotated.now!!
        if (feature in currentWeek.used) return rotated
        return rotated.copy(
            now = currentWeek.copy(used = currentWeek.used + feature),
        )
    }

    fun secondsToCount(lastLookMs: Long, nowMs: Long, inUse: Boolean): Long {
        if (!inUse) return 0L
        val elapsedSec = ((nowMs - lastLookMs) / 1000.0).roundToLong()
        return elapsedSec.coerceIn(0L, 90L)
    }

    fun isDue(diary: WeeklyDiary, epochMs: Long): Boolean {
        if (diary.choice != CHOICE_YES) return false
        val lastSent = diary.sent ?: return true
        val weeks = weeksBetween(lastSent, weekOf(epochMs))
        return weeks > 0 || weeks < -4
    }

    fun buildAnonymousMessage(
        diary: WeeklyDiary,
        epochMs: Long,
        noteCount: Int,
        syncEnabled: Boolean,
        appVersion: String,
        platform: String = "android",
    ): WeeklyMessage {
        val week = weekOf(epochMs)
        val before = diary.before
        return WeeklyMessage(
            on = platform,
            version = appVersion,
            sync = syncEnabled,
            started = startedLabel(diary, week),
            firstThisMonth = diary.sent?.take(7) != week.take(7),
            backAfterABreak = before?.let { weeksBetween(it.week, week) > 4 } ?: false,
            notes = noteCountRange(noteCount),
            lastWeek = before?.let { prev ->
                LastWeekRange(
                    days = daysRange(prev.days.size),
                    time = timeRange(prev.seconds),
                    used = WEEKLY_FEATURES.filter { it in prev.used },
                )
            },
        )
    }

    fun markSent(
        diary: WeeklyDiary,
        message: WeeklyMessage,
        epochMs: Long,
    ): WeeklyDiary {
        val week = weekOf(epochMs)
        return diary.copy(
            before = null,
            sent = week,
            last = message,
            counted = if (diary.started == week) true else diary.counted,
        )
    }

    fun thisWeekHere(diary: WeeklyDiary, epochMs: Long): ThisWeekSummary? {
        if (diary.choice != CHOICE_YES) return null
        val week = diary.now?.takeIf { it.week == weekOf(epochMs) }
        val usedOrdered = WEEKLY_FEATURES
            .filter { week?.used?.contains(it) == true }
            .joinToString(", ")
        return ThisWeekSummary(
            days = "${week?.days?.size ?: 0} of 7",
            time = inWords(week?.seconds ?: 0L),
            used = if (usedOrdered.isNotEmpty()) {
                usedOrdered.replaceFirstChar { it.uppercaseChar() }
            } else {
                "Nothing yet"
            },
        )
    }

    fun encode(diary: WeeklyDiary): String =
        diaryJson.encodeToString(diary)

    fun decode(raw: String?): WeeklyDiary? {
        if (raw.isNullOrBlank()) return null
        return try {
            val element = diaryJson.parseToJsonElement(raw)
            if (element !is JsonObject) return null
            val parsed = diaryJson.decodeFromJsonElement(WeeklyDiary.serializer(), element)
            if (parsed.v == 1 && parsed.choice in VALID_CHOICES) parsed else null
        } catch (_: Exception) {
            null
        }
    }

    private fun ensureThisWeek(diary: WeeklyDiary, epochMs: Long): WeeklyDiary {
        val week = weekOf(epochMs)
        if (diary.now?.week == week) return diary
        val before = diary.now ?: diary.before
        return diary.copy(
            before = before,
            now = DiaryWeek(week = week, days = emptyList(), seconds = 0L, used = emptyList()),
        )
    }

    private fun startedLabel(diary: WeeklyDiary, week: String): String {
        val started = diary.started ?: return "joined later"
        if (started == week) return "this week"
        if (diary.counted != true) return "joined later"
        val weeks = weeksBetween(started, week)
        if (weeks !in RETURN_MILESTONE_WEEKS) return "another week"
        return if (weeks == 1) "1 week ago" else "$weeks weeks ago"
    }

    private fun noteCountRange(count: Int): String = when {
        count < 1 -> "0"
        count < 5 -> "1-4"
        count < 20 -> "5-19"
        count < 100 -> "20-99"
        else -> "100+"
    }

    private fun daysRange(daysCount: Int): String = when {
        daysCount < 2 -> "1"
        daysCount < 4 -> "2-3"
        daysCount < 6 -> "4-5"
        else -> "6-7"
    }

    private fun timeRange(seconds: Long): String {
        val minutes = seconds / 60.0
        return when {
            minutes < 5.0 -> "under 5 min"
            minutes < 30.0 -> "5-30 min"
            minutes < 120.0 -> "30-120 min"
            else -> "over 2 hours"
        }
    }

    private fun inWords(seconds: Long): String {
        val minutes = seconds / 60L
        if (minutes < 1L) return "Under a minute"
        val hours = minutes / 60L
        val remMins = minutes % 60L
        return buildList {
            if (hours > 0L) add("$hours h")
            if (remMins > 0L) add("$remMins min")
        }.joinToString(" ")
    }

    private fun daysBetween(fromIsoDate: String, toIsoDate: String): Long =
        ChronoUnit.DAYS.between(LocalDate.parse(fromIsoDate), LocalDate.parse(toIsoDate))

    private fun weeksBetween(fromIsoDate: String, toIsoDate: String): Int =
        (daysBetween(fromIsoDate, toIsoDate) / 7.0).roundToLong().toInt()
}
