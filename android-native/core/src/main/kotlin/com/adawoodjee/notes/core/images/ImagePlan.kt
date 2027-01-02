package com.adawoodjee.notes.core.images

import java.time.OffsetDateTime

/**
 * What this device should do now about each image. The rules and the reasons are
 * in lib/images/plan.ts; both have the same tests.
 */
data class ImageState(val id: String, val sentAt: String?, val wantedAt: String?)

class ImagePlan {
    val send = ArrayList<String>()
    val fetch = ArrayList<String>()
    val ask = ArrayList<String>()
    val nowUnused = ArrayList<String>()
    val usedAgain = ArrayList<String>()
    val remove = ArrayList<String>()
}

private const val DAY = 24 * 60 * 60 * 1000L
/** Less than the store's 7 days, so nobody starts a download as the file goes. */
private const val WAITS_MS = 6 * DAY + DAY / 2
private const val KEEP_UNUSED_MS = 30 * DAY

/**
 * @param held files on this device, and since when no note has used each (null: in use)
 * @param used images in any note here, Trash included. NULL WHEN IT CAN'T BE TOLD, such as with
 *   a note that wouldn't decrypt: guessing "unused" would delete what may be the last copy.
 */
fun planImages(rows: List<ImageState>, held: Map<String, Long?>, used: Set<String>?, now: Long): ImagePlan {
    val plan = ImagePlan()
    for (row in rows) {
        val sentAt = row.sentAt
        if (row.id in held) {
            // Removed again before it was sent: nobody is waiting for it.
            if (row.wantedAt != null || sentAt == null && used?.contains(row.id) != false) plan.send.add(row.id)
        } else if (used?.contains(row.id) == true && sentAt != null) {
            // Never sent: its own device sends it without being asked.
            if (now - OffsetDateTime.parse(sentAt).toInstant().toEpochMilli() < WAITS_MS) plan.fetch.add(row.id)
            else if (row.wantedAt == null) plan.ask.add(row.id)
        }
    }
    if (used == null) return plan
    for ((id, since) in held) {
        if (id in used) {
            if (since != null) plan.usedAgain.add(id)
        } else if (since == null || since > now) {
            // In the future means the clock was wrong then. Start counting again.
            plan.nowUnused.add(id)
        } else if (now - since >= KEEP_UNUSED_MS) {
            plan.remove.add(id)
        }
    }
    return plan
}

const val LONGEST_SIDE = 2048
/** What is accepted to begin with, and what an image may be once made smaller and encrypted. */
const val MAX_INPUT = 50 * 1024 * 1024
const val MAX_FILE = 5 * 1024 * 1024
const val MAX_PIXELS = 80_000_000L

fun fitInside(width: Int, height: Int, longest: Int = LONGEST_SIDE): Pair<Int, Int> {
    val scale = minOf(1.0, longest.toDouble() / maxOf(width, height))
    return maxOf(1, Math.round(width * scale).toInt()) to maxOf(1, Math.round(height * scale).toInt())
}
