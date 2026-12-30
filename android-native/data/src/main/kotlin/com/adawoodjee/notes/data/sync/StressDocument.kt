package com.adawoodjee.notes.data.sync

import com.adawoodjee.notes.core.document.DocLine
import com.adawoodjee.notes.core.document.DocUnit
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.document.Mark

/** Shared in-memory fixture for device tests and the development settings screen. */
object StressDocument {
    fun html(lineCount: Int): String {
        require(lineCount >= 1) { "lineCount must be >= 1" }
        val boldMark = listOf(Mark(tag = "b", key = "", open = "<b>"))
        val italicMark = listOf(Mark(tag = "i", key = "", open = "<i>"))
        val codeMark = listOf(Mark(tag = "code", key = "", open = "<code>"))

        val lines = ArrayList<DocLine>(lineCount)
        lines.add(DocLine(kind = "h1", units = plainUnits("Stress Test Benchmark ($lineCount lines)")))

        for (i in 1 until lineCount) {
            val line = when (i % 10) {
                0 -> DocLine(kind = "h2", units = plainUnits("Section ${i / 10}: Performance & Sync"))
                1 -> DocLine(
                    kind = "p",
                    units = plainUnits("Paragraph $i mixes ") +
                        markedUnits("bold emphasis", boldMark) +
                        plainUnits(", ") +
                        markedUnits("italic phrasing", italicMark) +
                        plainUnits(", and ") +
                        markedUnits("AES-256-GCM", codeMark) +
                        plainUnits(" inline tokens."),
                )
                2 -> DocLine(
                    kind = "checkbox",
                    level = 0,
                    checked = (i / 10) % 2 == 0,
                    units = plainUnits("Verify 60fps scroll and caret latency on line $i"),
                )
                3 -> DocLine(
                    kind = "checkbox",
                    level = 1,
                    checked = false,
                    units = plainUnits("Nested checklist item $i under section ${i / 10}"),
                )
                4 -> DocLine(
                    kind = "ul",
                    level = 0,
                    units = plainUnits("Bullet point $i: SQLCipher local FTS5 indexing benchmark"),
                )
                5 -> DocLine(
                    kind = "ul",
                    level = 1,
                    units = plainUnits("Indented detail $i: zero-body list projection query"),
                )
                6 -> DocLine(
                    kind = "ol",
                    level = 0,
                    units = plainUnits("Ordered step $i: 3-way line merge CAS verification"),
                )
                7 -> DocLine(
                    kind = "p",
                    box = "blockquote",
                    units = plainUnits("Quoted architecture note $i: user content stays encrypted on the wire."),
                )
                8 -> DocLine(
                    kind = "h3",
                    units = plainUnits("Subsection $i — Memory & Layout Check"),
                )
                else -> DocLine(
                    kind = "p",
                    units = plainUnits("Standard prose line $i with realistic word lengths for wrapping and diffing."),
                )
            }
            lines.add(line)
        }

        return HtmlCodec.writeLines(lines)
    }

    private fun plainUnits(text: String): List<DocUnit> =
        text.map { ch -> DocUnit(ch = ch.toString()) }

    private fun markedUnits(text: String, marks: List<Mark>): List<DocUnit> =
        text.map { ch -> DocUnit(ch = ch.toString(), marks = marks) }
}
