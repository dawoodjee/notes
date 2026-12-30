package com.adawoodjee.notes.poc.editor

import android.app.Application
import android.content.Context
import android.graphics.Typeface
import android.text.TextPaint
import com.adawoodjee.notes.core.document.NoteDocument
import com.adawoodjee.notes.core.document.TextBlockSegment
import com.adawoodjee.notes.poc.ui.sync.APP_CHANGELOG
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class HeadingSpacingAndCodePillTest {

    private fun createEditor(html: String): NotesEditText {
        val ctx: Context = RuntimeEnvironment.getApplication()
        val editor = NotesEditText(ctx)
        val doc = NoteDocument.fromHtml(html)
        val lines = (doc.segments.first() as TextBlockSegment).lines
        editor.loadLines(lines)
        return editor
    }

    @Test
    fun headingSpacingUpdatesAndClearsWhenFormattingChanges() {
        val editor = createEditor("<h1>Title</h1><p>Body</p>")
        val ed = editor.editableText!!

        fun firstLineSpacing(): Int {
            val lEnd = SpannableHtmlBridge.findParagraphEnd(ed, 0)
            return ed.getSpans(0, lEnd, BlockSpacingSpan::class.java).firstOrNull()?.extraBottomPx ?: 0
        }

        val h1Spacing = firstLineSpacing()
        assertTrue(h1Spacing > 0)

        // Change h1 -> h2: spacing shrinks
        editor.setSelection(0)
        editor.setBlockStyle("h2")
        val h2Spacing = firstLineSpacing()
        assertTrue(h2Spacing in 1 until h1Spacing)

        // Change h2 -> h3: spacing shrinks further
        editor.setBlockStyle("h3")
        val h3Spacing = firstLineSpacing()
        assertTrue(h3Spacing in 1 until h2Spacing)

        // Change h3 -> body (p): spacing is completely removed
        editor.setBlockStyle("p")
        assertEquals(0, firstLineSpacing())

        // Change back to h1 -> blockquote: spacing is completely removed
        editor.setBlockStyle("h1")
        assertEquals(h1Spacing, firstLineSpacing())
        editor.setBlockStyle("blockquote")
        assertEquals(0, firstLineSpacing())
    }

    @Test
    fun inlineCodeSpanLeavesBackgroundToRoundedPillDrawer() {
        val span = InlineCodeSpan(bgColor = 0xFFE9EBE2.toInt())
        val tp = TextPaint()
        tp.bgColor = 0
        span.updateDrawState(tp)
        assertEquals(Typeface.MONOSPACE, tp.typeface)
        assertEquals(0, tp.bgColor)
    }

    @Test
    fun changelogIsPopulatedForCurrentBuild() {
        assertTrue(APP_CHANGELOG.isNotEmpty())
        assertTrue(APP_CHANGELOG.first().version.startsWith("0.6.0-dev"))
    }
}
