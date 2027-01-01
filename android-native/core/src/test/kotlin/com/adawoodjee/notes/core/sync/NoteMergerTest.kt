package com.adawoodjee.notes.core.sync

import com.adawoodjee.notes.core.document.isWellFormedHtml
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NoteMergerTest {

    /** The same cases as `/tests/mergeNote.test.ts`: both merges must agree. */
    @Test
    fun `links merge as they do in the other apps`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "tests/fixtures/linkMerges.json").exists() }
        val cases = Json.parseToJsonElement(File(root, "tests/fixtures/linkMerges.json").readText()).jsonArray
        val wrong = cases.mapNotNull { case ->
            fun field(name: String) = case.jsonObject.getValue(name).jsonPrimitive.content
            val got = mergeBothWays(doc(field("base")), doc(field("a")), doc(field("b")))
            val want = flat(doc(field("want")))
            if (got == want) null else "${field("name")}\n  want $want\n  got  $got"
        }
        assertTrue(wrong.isEmpty(), wrong.joinToString("\n"))
    }

    private fun doc(vararg blocks: String): String = "<html>\n${blocks.joinToString("\n")}\n</html>"
    private fun flat(html: String): String = html.replace("\n", "")

    private fun mergeBothWays(base: String, a: String, b: String): String {
        val ab = mergeNote(base, a, b)
        val ba = mergeNote(base, b, a)
        assertNotNull(ab)
        assertNotNull(ba)
        assertTrue(isWellFormedHtml(ab!!.body))
        assertTrue(isWellFormedHtml(ba!!.body))
        assertEquals(flat(ab.body), flat(ba.body), "Merge must be deterministic regardless of upload order")
        return flat(ab.body)
    }

    @Test
    fun `concurrent edits on different lines and different words in same line merge cleanly`() {
        val base = doc("<h1>List</h1>", "<p>buy milk today</p>", "<p>call the bank</p>")
        assertEquals(
            flat(doc("<h1>List</h1>", "<p>buy oat milk today</p>", "<p>call the bank again</p>")),
            mergeBothWays(base, base.replace("milk", "oat milk"), base.replace("bank", "bank again")),
        )
        assertEquals(
            flat(doc("<h1>List</h1>", "<p>get milk tomorrow</p>", "<p>call the bank</p>")),
            mergeBothWays(base, base.replace("buy", "get"), base.replace("today", "tomorrow")),
        )
    }

    @Test
    fun `conflicting edits to the same words keep both lines deterministically`() {
        val base = doc("<h1>List</h1>", "<p>buy milk today</p>", "<p>call the bank</p>")
        val got = mergeBothWays(
            base,
            base.replace("today", "tomorrow"),
            base.replace("today", "on Friday"),
        )
        val opt1 = flat(base.replace("<p>buy milk today</p>", "<p>buy milk tomorrow</p>\n<p>buy milk on Friday</p>"))
        val opt2 = flat(base.replace("<p>buy milk today</p>", "<p>buy milk on Friday</p>\n<p>buy milk tomorrow</p>"))
        assertTrue(got == opt1 || got == opt2, "Expected both conflicting lines kept, got: $got")
    }

    @Test
    fun `delete vs edit keeps edited line while tick or style alone does not resurrect deleted line`() {
        val base = doc("<h1>List</h1>", "<p>buy milk today</p>", "<p>call the bank</p>")
        // Deleted on one side, edited words on the other -> edited line stays
        assertEquals(
            flat(base.replace("milk", "oat milk")),
            mergeBothWays(base, doc("<h1>List</h1>", "<p>call the bank</p>"), base.replace("milk", "oat milk")),
        )

        // Deleted on one side, only ticked on the other -> stays deleted
        val checklist = doc("<ul data-type=\"checkbox\">", "<li>one</li>", "<li>two</li>", "</ul>")
        assertEquals(
            flat(checklist.replace("<li>one</li>\n", "")),
            mergeBothWays(
                checklist,
                checklist.replace("<li>one</li>\n", ""),
                checklist.replace("<li>one", "<li checked>one"),
            ),
        )
    }

    @Test
    fun `moved line edited on other device ends up moved and edited once`() {
        val base = doc("<h1>List</h1>", "<p>buy milk today</p>", "<p>call the bank</p>")
        val moved = doc("<h1>List</h1>", "<p>call the bank</p>", "<p>buy milk today</p>")
        assertEquals(
            flat(moved.replace("the bank", "the big bank")),
            mergeBothWays(base, moved, base.replace("the bank", "the big bank")),
        )
    }

    @Test
    fun `nested list merge preserves data-indent levels checklists and emoji`() {
        val base = doc(
            "<h1>T</h1>",
            "<ul>\n<li>a<ul data-type=\"dash\">\n<li>b</li>\n<li>c<ul data-indent=\"1\">\n<li>deep</li>\n</ul>\n</li>\n</ul>\n</li>\n</ul>",
            "<p>see 😀</p>",
            "<p>last</p>",
        )
        val a = base.replace("last", "last one")
        val b = base.replace("<h1>T</h1>", "<h1>Title</h1>").replace("<li>deep", "<li>very deep")
        assertEquals(flat(b.replace("last", "last one")), mergeBothWays(base, a, b))

        // Indenting an item while the other device edits its text
        val flatList = doc("<ul>\n<li>one</li>\n<li>two</li>\n</ul>")
        val indented = doc("<ul>\n<li>one<ul>\n<li>two</li>\n</ul>\n</li>\n</ul>")
        assertEquals(
            flat(indented.replace("two", "two more")),
            mergeBothWays(flatList, indented, flatList.replace("two", "two more")),
        )
    }

    @Test
    fun `mergeNote returns null for unparseable HTML`() {
        val tableDoc = doc("<p>one</p>", "<table><tr><td>x</td></tr></table>")
        assertNull(mergeNote(tableDoc, tableDoc, tableDoc))
    }

    @Test
    fun `planUpload and writeBackLocal preserve typing done mid-flight`() {
        val ancestor = doc("<h1>Note</h1>", "<p>Line one</p>", "<p>Line two</p>")
        val readAtStart = ancestor.replace("Line one", "Line one local")
        val server = ancestor.replace("Line two", "Line two server")

        // 1. Plan upload merges local and server changes
        val plan = planUpload(ancestor = ancestor, local = readAtStart, server = server)
        assertEquals(UploadOutcome.MERGED, plan.outcome)
        assertEquals(
            doc("<h1>Note</h1>", "<p>Line one local</p>", "<p>Line two server</p>"),
            plan.body,
        )

        // 2a. User did NOT type during upload -> write merged back
        val idleWriteBack = writeBackLocal(
            readAtStart = readAtStart,
            rowNow = readAtStart,
            merged = plan.body,
        )
        assertEquals(plan.body, idleWriteBack.body)
        assertEquals(UploadOutcome.CLEAN, idleWriteBack.outcome)

        // 2b. User KEPT typing during upload -> mid-flight typing is replayed onto merged!
        val rowNow = readAtStart.replace("Line one local", "Line one local + typed mid-flight")
        val activeWriteBack = writeBackLocal(
            readAtStart = readAtStart,
            rowNow = rowNow,
            merged = plan.body,
        )
        assertEquals(UploadOutcome.MERGED, activeWriteBack.outcome)
        assertEquals(
            doc("<h1>Note</h1>", "<p>Line one local + typed mid-flight</p>", "<p>Line two server</p>"),
            activeWriteBack.body,
        )

        // 2c. Row already equals merged -> null (no write needed)
        val noOpWriteBack = writeBackLocal(
            readAtStart = readAtStart,
            rowNow = plan.body,
            merged = plan.body,
        )
        assertNull(noOpWriteBack.body)
        assertEquals(UploadOutcome.CLEAN, noOpWriteBack.outcome)

        // 3. No ancestor falls back to OVERWROTE when server differs
        val noBasePlan = planUpload(ancestor = null, local = readAtStart, server = server)
        assertEquals(readAtStart, noBasePlan.body)
        assertEquals(UploadOutcome.OVERWROTE, noBasePlan.outcome)

        // 4. Clean fast path when server equals ancestor
        val cleanPlan = planUpload(ancestor = ancestor, local = readAtStart, server = ancestor)
        assertEquals(readAtStart, cleanPlan.body)
        assertEquals(UploadOutcome.CLEAN, cleanPlan.outcome)
        assertFalse(cleanPlan.outcome == UploadOutcome.MERGED)

        // 5. Server row not yet created (null server) uploads cleanly
        val newServerPlan = planUpload(ancestor = null, local = readAtStart, server = null)
        assertEquals(readAtStart, newServerPlan.body)
        assertEquals(UploadOutcome.CLEAN, newServerPlan.outcome)

        // 6. Unparseable HTML (e.g. <table>) non-overlapping edits merge via raw HTML fallback
        val tableBase = doc("<p>one</p>", "<table><tr><td>x</td></tr></table>", "<p>two</p>")
        val tablePlan = planUpload(
            ancestor = tableBase,
            local = tableBase.replace("one", "one a"),
            server = tableBase.replace("two", "two b"),
        )
        assertEquals(UploadOutcome.MERGED, tablePlan.outcome)
        assertEquals(tableBase.replace("one", "one a").replace("two", "two b"), tablePlan.body)
    }

    @Test
    fun `inline mark merges half-written word joins punctuation affinity and 40-round concurrent typing`() {
        val base = doc("<h1>List</h1>", "<p>buy milk today</p>", "<p>call the bank</p>")
        // Bold + italic on same word both survive
        val styled = mergeBothWays(base, base.replace("milk", "<b>milk</b>"), base.replace("milk", "<i>milk</i>"))
        assertTrue(styled.contains("<b><i>milk</i></b>") || styled.contains("<i><b>milk</b></i>"))

        // Punctuation affinity (hugs)
        val hello = doc("<p>say hello</p>")
        assertEquals(
            flat(doc("<p>say hello!) now world</p>")),
            mergeBothWays(hello, doc("<p>say hello!) now</p>"), doc("<p>say hello world</p>")),
        )
        assertEquals(
            flat(doc("<p>say again (hello</p>")),
            mergeBothWays(hello, doc("<p>say (hello</p>"), doc("<p>say again hello</p>")),
        )

        // Half-written word extended on both devices does not duplicate the line
        val halfWord = mergeBothWays(doc("<p>say hel</p>"), doc("<p>say hello</p>"), doc("<p>say help</p>"))
        assertEquals(1, halfWord.split("say").size - 1)

        // 40 rounds of concurrent letter-by-letter typing at front and back of a single line
        var rolling = doc("<p>shared line</p>")
        val backChars = "first second third fourth fifth sixth one ".reversed()
        val frontChars = " alpha beta gamma delta epsilon zeta eta"
        for (i in 0 until 40) {
            val localEdit = rolling.replace("</p>", "${frontChars[i]}</p>")
            val serverEdit = rolling.replace("<p>", "<p>${backChars[i]}")
            rolling = planUpload(rolling, localEdit, serverEdit).body
        }
        assertEquals(1, Regex("<p>").findAll(rolling).count())
        for (w in listOf("alpha", "beta", "gamma", "delta", "epsilon", "zeta", "second", "third", "fourth", "fifth", "sixth")) {
            assertEquals(1, rolling.split(w).size - 1, "Expected word '$w' exactly once in $rolling")
        }
    }
}
