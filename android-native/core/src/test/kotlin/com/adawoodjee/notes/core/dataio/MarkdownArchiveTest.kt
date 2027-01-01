package com.adawoodjee.notes.core.dataio

import com.adawoodjee.notes.core.document.HtmlCodec
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MarkdownArchiveTest {
    @Test fun standaloneDivider() {
        assertEquals("<html><p>Above</p><hr><p>Below</p></html>",
            flat(MarkdownCodec.markdownToHtml("Above\n\n---\n\nBelow")))
    }

    private fun flat(html: String): String = html.replace("\n", "")

    @Test
    fun `htmlToMarkdown and markdownToHtml round-trip all editor constructs`() {
        val storedBodies = listOf(
            "<html><h1>Title</h1><p>body</p></html>",
            "<html><h2>sub</h2><h6>tiny</h6></html>",
            "<html><p><b>b</b> <i>i</i> <u>u</u> <s>s</s> <code>c</code></p></html>",
            "<html><p><a href=\"https://example.com\">sample text</a></p></html>",
            "<html><ul><li>one</li><li>two</li></ul></html>",
            "<html><ul data-type=\"dash\"><li>one</li><li>two</li></ul></html>",
            "<html><ol><li>one</li><li>two</li></ol></html>",
            "<html><ul data-type=\"checkbox\"><li checked>done</li><li>todo</li></ul></html>",
            "<html><blockquote><p>a quote</p></blockquote></html>",
            "<html><codeblock><p>line one</p><p>line two</p></codeblock></html>",
            "<html><p><img src=\"https://example.com/x.png\"/></p></html>",
        )

        for (body in storedBodies) {
            val md = MarkdownCodec.htmlToMarkdown(body).markdown
            val htmlBack = MarkdownCodec.markdownToHtml(md)
            assertEquals(body, flat(htmlBack), "Failed round-trip for $body (md=$md)")
            assertNotNull(HtmlCodec.readLines(htmlBack), "HtmlCodec.readLines rejected $htmlBack")
        }

        // Seeded blank note exports as empty string and imports back as empty string
        assertEquals("", MarkdownCodec.htmlToMarkdown("<html>\n<h1></h1>\n</html>").markdown)
        assertEquals("", MarkdownCodec.markdownToHtml("   \n\n"))
    }

    @Test
    fun `escaping preserves literal Markdown punctuation intraword underscores and structural line starts`() {
        val literalBody =
            "<html><p>*star* _u_ snake_case_name # not heading 1. not list &amp;copy; a &lt; b</p></html>"
        val exported = MarkdownCodec.htmlToMarkdown(literalBody).markdown
        assertTrue(exported.contains("snake_case_name"), "Intraword underscores must not be escaped: $exported")
        assertTrue(exported.contains("\\&copy;"), "Entity-like text must be escaped: $exported")
        assertEquals(literalBody, flat(MarkdownCodec.markdownToHtml(exported)))

        val structureLookalikes =
            "<html><p># hash</p><p>- dash</p><p>1. one</p><p>&gt; quote</p><p>---</p></html>"
        val exportedLines = MarkdownCodec.htmlToMarkdown(structureLookalikes).markdown
        assertEquals(structureLookalikes, flat(MarkdownCodec.markdownToHtml(exportedLines)))

        // Trailing space inside bold moves outside markers so CommonMark parses emphasis
        assertEquals(
            "**bold** text\n",
            MarkdownCodec.htmlToMarkdown("<html><p><b>bold </b>text</p></html>").markdown,
        )

        // Backticks inside inline code and codeblocks expand fence length
        assertEquals(
            "``a`b``\n",
            MarkdownCodec.htmlToMarkdown("<html><p><code>a`b</code></p></html>").markdown,
        )
        assertEquals(
            "````\n```\n````\n",
            MarkdownCodec.htmlToMarkdown("<html><codeblock><p>```</p></codeblock></html>").markdown,
        )
    }

    @Test
    fun `nested bullet dashed ordered and checklist trees round-trip and report unmapped tags`() {
        val mixedNestedMd = "* a\n  1. b\n     - [x] c"
        val mixedHtml = MarkdownCodec.markdownToHtml(mixedNestedMd)
        assertEquals(
            "<html><ul><li>a<ol><li>b<ul data-type=\"checkbox\"><li checked>c</li></ul></li></ol></li></ul></html>",
            flat(mixedHtml),
        )
        assertNotNull(HtmlCodec.readLines(mixedHtml))

        val dashedAndDotted = "- a\n  * b\n- c\n"
        val converted = MarkdownCodec.markdownToHtml(dashedAndDotted)
        assertEquals(dashedAndDotted, MarkdownCodec.htmlToMarkdown(converted).markdown)

        // Unknown tags preserve inner text and report in unmappedTags
        val unmappedRes = MarkdownCodec.htmlToMarkdown("<html><p><mark>kept</mark></p></html>")
        assertEquals("kept\n", unmappedRes.markdown)
        assertEquals(listOf("mark"), unmappedRes.unmappedTags)

        // Security boundary on markdownToHtml: strip javascript: links, event handlers, and <script> tags
        assertNull(MarkdownCodec.safeHref("java\tscript:alert(1)"))
        assertEquals("https://example.com", MarkdownCodec.safeHref("https://example.com"))
        assertEquals(
            "<html><p>click</p></html>",
            flat(MarkdownCodec.markdownToHtml("[click](javascript:alert(1))")),
        )
        assertEquals(
            "<html><p><img src=\"https://e.com/x.png\"/></p></html>",
            flat(MarkdownCodec.markdownToHtml("<img src=\"https://e.com/x.png\" onerror=\"alert(1)\">")),
        )
        assertEquals(
            "<html><p>alert(1)</p></html>",
            flat(MarkdownCodec.markdownToHtml("<script>alert(1)</script>")),
        )
    }

    @Test
    fun `ArchiveLayout safeName uniqueName planExport and buildImportTree match specification`() {
        // safeName: slashes, Windows-illegal chars, trailing dots, Windows reserved names, emoji code-point truncation
        assertEquals("a-b-c-d-e-f-g-h-i-j", ArchiveLayout.safeName("a/b\\c:d*e?f\"g<h>i|j", "x"))
        assertEquals("Untitled", ArchiveLayout.safeName("   ", "Untitled"))
        assertEquals("Notes", ArchiveLayout.safeName("Notes...", "x"))
        assertEquals("CON_", ArchiveLayout.safeName("CON", "x"))
        assertEquals("com1_", ArchiveLayout.safeName("com1", "x"))
        val longEmoji = "\uD83D\uDE00".repeat(150)
        val cappedEmoji = ArchiveLayout.safeName(longEmoji, "x")
        assertEquals(100, cappedEmoji.codePointCount(0, cappedEmoji.length))
        assertEquals("\uD83D\uDE00".repeat(100), cappedEmoji)

        // uniqueName: case-insensitive deduplication
        val taken = HashSet<String>()
        assertEquals("Notes.md", ArchiveLayout.uniqueName("Notes", taken, ".md"))
        assertEquals("notes (2).md", ArchiveLayout.uniqueName("notes", taken, ".md"))
        assertEquals("Notes (3).md", ArchiveLayout.uniqueName("Notes", taken, ".md"))

        // planExport: scopes, empty intermediate dirs, decryptFailed skip, trash dir collision
        val folders = listOf(
            LayoutFolder(id = "w", name = "Work", parentId = null, includeInNotes = true),
            LayoutFolder(id = "p", name = "Projects", parentId = "w", includeInNotes = true),
            LayoutFolder(id = "q", name = "Q3", parentId = "p", includeInNotes = true),
            LayoutFolder(id = "h", name = "Hidden", parentId = null, includeInNotes = false),
            LayoutFolder(id = "r", name = "Recently Deleted", parentId = null, includeInNotes = true),
        )
        val notes = listOf(
            LayoutNote(id = "1", title = "Plan", body = "<html><h1>Plan</h1></html>", folderId = "q", isTrashed = false),
            LayoutNote(id = "2", title = "Loose", body = "<html><h1>Loose</h1></html>", folderId = null, isTrashed = false),
            LayoutNote(id = "3", title = "Secret", body = "<html><h1>Secret</h1></html>", folderId = "h", isTrashed = false),
            LayoutNote(id = "4", title = "Gone", body = "<html><h1>Gone</h1></html>", folderId = "w", isTrashed = true),
            LayoutNote(id = "5", title = "Mine", body = "<html><h1>Mine</h1></html>", folderId = "r", isTrashed = false),
            LayoutNote(id = "6", title = "", body = "", folderId = null, isTrashed = false, decryptFailed = true),
        )

        val everythingPlan = ArchiveLayout.planExport(
            folders = folders,
            notes = notes,
            scope = ExportScope.Everything,
            exportedAt = "2026-12-30T00:00:00Z",
        )
        assertEquals(EXPORT_MARKER, everythingPlan.entries.first().path)
        assertEquals(4, everythingPlan.noteCount)
        assertEquals(1, everythingPlan.trashedCount)
        assertEquals(1, everythingPlan.skipped.size)

        val filePaths = everythingPlan.entries
            .map { it.path }
            .filter { !it.endsWith("/") && it != EXPORT_MARKER }
            .sorted()
        assertEquals(
            listOf(
                "Hidden/Secret.md",
                "Loose.md",
                "Recently Deleted (2)/Mine.md",
                "Recently Deleted/Work/Gone.md",
                "Work/Projects/Q3/Plan.md",
            ),
            filePaths,
        )
        val dirPaths = everythingPlan.entries.map { it.path }.filter { it.endsWith("/") }
        assertTrue("Work/" in dirPaths && "Work/Projects/" in dirPaths)

        val allNotesPlan = ArchiveLayout.planExport(folders, notes, ExportScope.AllNotes, "2026-12-30T00:00:00Z")
        val allNotesFiles = allNotesPlan.entries
            .map { it.path }
            .filter { !it.endsWith("/") && it != EXPORT_MARKER }
            .sorted()
        // AllNotes excludes trashed notes and includeInNotes=false ("Hidden"), and since no trash exists,
        // user folder "Recently Deleted" doesn't collide!
        assertEquals(listOf("Loose.md", "Recently Deleted/Mine.md", "Work/Projects/Q3/Plan.md"), allNotesFiles)

        val folderPlan = ArchiveLayout.planExport(folders, notes, ExportScope.Folder("p"), "2026-12-30T00:00:00Z")
        assertEquals(
            listOf("Projects/Q3/Plan.md"),
            folderPlan.entries.map { it.path }.filter { !it.endsWith("/") && it != EXPORT_MARKER },
        )

        // buildImportTree: single-wrapper unwrap, stop at marker, __MACOSX skip, Recently Deleted routing
        val foreignWrapped = ArchiveLayout.buildImportTree(
            listOf(
                ImportZipEntry("MyVault/Shopping.md", "\uFEFFBuy milk"),
                ImportZipEntry("__MACOSX/._Shopping.md", "junk"),
                ImportZipEntry("MyVault/.DS_Store", "junk"),
                ImportZipEntry("MyVault/diagram.png", "binary"),
            ),
        )
        assertFalse(foreignWrapped.fromThisApp)
        assertEquals(listOf("Shopping"), foreignWrapped.root.files.map { it.stem })
        assertEquals("Buy milk", foreignWrapped.root.files[0].text)
        assertEquals(listOf(IgnoredEntry("MyVault/diagram.png", "not a Markdown or text file")), foreignWrapped.ignored)

        val rezippedAppExport = ArchiveLayout.buildImportTree(
            listOf(
                ImportZipEntry("Wrapper/$EXPORT_MARKER", "{}"),
                ImportZipEntry("Wrapper/Work/Plan.md", "# Plan"),
                ImportZipEntry("Wrapper/Recently Deleted/Work/Gone.md", "# Gone"),
            ),
        )
        assertTrue(rezippedAppExport.fromThisApp)
        assertEquals(listOf("Work"), rezippedAppExport.root.dirs.map { it.name })
        assertEquals(1, rezippedAppExport.trash.size)
        assertEquals("Gone", rezippedAppExport.trash[0].stem)
        assertEquals(listOf("Work"), rezippedAppExport.trash[0].folderPath)

        // withTitleHeading: prepends escaped title heading only when body doesn't already start with stem
        assertEquals("# Shopping\n\nBuy milk", ArchiveLayout.withTitleHeading("Buy milk", "Shopping"))
        assertEquals("# Shopping\n\nBuy milk", ArchiveLayout.withTitleHeading("# Shopping\n\nBuy milk", "Shopping"))
        assertEquals("# A \\*Star\\* Note\n", ArchiveLayout.withTitleHeading("", "A *Star* Note"))
    }
}
