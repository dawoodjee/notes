package com.adawoodjee.notes.poc.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View.MeasureSpec
import android.view.inputmethod.EditorInfo
import androidx.test.platform.app.InstrumentationRegistry
import com.adawoodjee.notes.poc.ui.theme.LinkStyle
import com.adawoodjee.notes.poc.ui.theme.UiPreferences
import org.junit.Assert.assertEquals
import org.junit.Test

class LinkPresentationDeviceTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val context = runner.targetContext

    @Test fun cachedPreviewHasAnOfflineTitleAndImage() {
        val file = LinkPreviewCache.file(context.cacheDir, "https://example.invalid/test")
        try {
            val sample = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            LinkPreviewCache.write(file, LinkPreview("Alpine trail", sample))
            val preview = checkNotNull(LinkPreviewCache.read(file))
            assertEquals("Alpine trail", preview.title)
            assertEquals(32, preview.image?.width)
            check(!file.readBytes().decodeToString().contains("Alpine trail"))
        } finally {
            file.delete()
        }
    }

    @Test fun keyboardShortcutsAndAllFourLayouts() = runner.runOnMainSync {
        val editor = NotesEditText(context).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(-1, -2)
        }
        val prefs = UiPreferences(context)
        val before = prefs.linkStyle
        val input = checkNotNull(editor.onCreateInputConnection(EditorInfo()))
        try {
            prefs.linkStyle = LinkStyle.TITLE
            editor.loadHtml("<html>\n<br>\n</html>")
            repeat(4) { check(input.commitText("-", 1)) }
            check("<hr>" in editor.flushHtmlNow())
            check(input.deleteSurroundingText(1, 0))
            assertEquals("----", editor.text.toString())
            editor.loadHtml("<html>\n<br>\n</html>")
            check(input.commitText("dolomites.org", 1))
            check(input.commitText(" ", 1))
            var target = checkNotNull(editor.findLinkAtOffset(editor.editableText, 2))
            val canvas = Canvas(Bitmap.createBitmap(900, 1000, Bitmap.Config.ARGB_8888))
            for (style in LinkStyle.entries) {
                assertEquals(style, target.layout)
                editor.measure(MeasureSpec.makeMeasureSpec(900, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
                editor.layout(0, 0, 900, editor.measuredHeight)
                editor.draw(canvas)
                if (style == LinkStyle.PILL || style == LinkStyle.SQUARE) {
                    check(editor.editableText.getSpans(0, editor.length(), LinkInk::class.java).size == 1)
                }
                target = checkNotNull(editor.cycleLink(target, 1))
            }
            assertEquals(LinkStyle.TITLE, target.layout)
        } finally {
            prefs.linkStyle = before
            input.closeConnection()
        }
    }
}
