package com.adawoodjee.notes.core.images

import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The same rules as tests/images.test.ts. */
class ImagePlanTest {
    private val now = Instant.parse("2027-01-02T12:00:00Z").toEpochMilli()
    private val day = 24 * 60 * 60 * 1000L
    private fun ago(days: Double) = Instant.ofEpochMilli(now - (days * day).toLong()).toString()
    private fun row(id: String, sent: String? = null, wanted: String? = null) = ImageState(id, sent, wanted)
    private fun plan(rows: List<ImageState>, held: Map<String, Long?> = emptyMap(), used: Set<String>? = null) =
        planImages(rows, held, used, now)

    @Test
    fun `sends what was never sent or is asked for, unless no note shows it`() {
        val held = mapOf<String, Long?>("new" to null, "sent" to null, "wanted" to null, "removed" to null)
        val rows = listOf(row("new"), row("sent", ago(1.0)), row("wanted", ago(9.0), ago(0.1)), row("removed"))
        assertEquals(listOf("new", "wanted"), plan(rows, held, setOf("new", "sent", "wanted")).send)
        assertEquals(listOf("new", "wanted", "removed"), plan(rows, held, null).send)
    }

    @Test
    fun `fetches while the store has it, and asks again after`() {
        val rows = listOf(row("fresh", ago(6.4)), row("old", ago(6.6)), row("asked", ago(9.0), ago(1.0)),
            row("unsent"), row("unused", ago(1.0)))
        val plan = plan(rows, used = setOf("fresh", "old", "asked", "unsent"))
        assertEquals(listOf("fresh"), plan.fetch)
        assertEquals(listOf("old"), plan.ask)
        assertEquals(emptyList<String>(), plan(rows).fetch)
    }

    @Test
    fun `removes a file only after 30 days without a note, and never on a guess`() {
        val held = mapOf("used" to null, "back" to now - day, "first" to null, "waiting" to now - 29 * day,
            "gone" to now - 30 * day, "future" to now + day)
        val plan = plan(emptyList(), held, setOf("used", "back"))
        assertEquals(listOf("back"), plan.usedAgain)
        assertEquals(listOf("first", "future"), plan.nowUnused)
        assertEquals(listOf("gone"), plan.remove)
        assertEquals(emptyList<String>(), plan(emptyList(), held, null).remove)
    }

    @Test
    fun `finds the images a note shows`() {
        val id = "3f0c9a52-6a1e-4c0b-9a57-0d6a1a2b3c4d"
        val tag = imageTag(NoteImage(id, "Tea & \"cake\"", 320, 240))
        assertEquals("<img src=\"notes-image:$id\" alt=\"Tea &amp; &quot;cake&quot;\" width=\"320\" height=\"240\"/>", tag)
        assertEquals(NoteImage(id, "Tea & \"cake\"", 320, 240), noteImage(tag))
        assertEquals(setOf(id), imageIdsIn("<html>\n<p>$tag and ${tag.replace(id, id.uppercase())}</p>\n</html>"))
        assertNull(noteImage("<img src=\"https://example.test/a.png\"/>"))
        assertEquals(emptySet<String>(), imageIdsIn("<p>notes-image:$id</p>"))
        assertNull(imageIdOf("notes-image:../../etc"))
    }

    @Test
    fun `fits inside the longest side`() {
        assertEquals(2048 to 1536, fitInside(4032, 3024))
        assertEquals(300 to 200, fitInside(300, 200))
        assertEquals(2048 to 1, fitInside(50_000, 3))
    }
}
