package com.adawoodjee.notes.poc.editor

import android.app.Application
import android.graphics.Bitmap
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import com.adawoodjee.notes.poc.ui.theme.LinkStyle
import com.adawoodjee.notes.poc.ui.theme.UiPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Real text metrics. The rule under test: after any live change the editor must be laid
 * out exactly as if the note had just been opened.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class CardAndCodeLayoutTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val d get() = app.resources.displayMetrics.density
    private val url = "https://dolomites.org"

    @Before @After fun reset() {
        LinkPreviews.evict(url)
        LinkPreviews.evict("https://i.o")
        UiPreferences(app).linkStyle = LinkStyle.TITLE
    }

    private fun mount(html: String): Pair<FrameLayout, NotesEditText> {
        val editor = NotesEditText(app).apply {
            layoutParams = FrameLayout.LayoutParams(-1, -2)
            loadHtml(html)
        }
        val host = FrameLayout(app).apply { addView(editor) }
        pass(host)
        return host to editor
    }

    /** One ordinary frame: only views which asked for layout are measured again. */
    private fun pass(host: FrameLayout) {
        host.measure(MeasureSpec.makeMeasureSpec((360 * d).toInt(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        host.layout(0, 0, host.measuredWidth, host.measuredHeight)
    }

    private fun lines(e: NotesEditText): List<String> = checkNotNull(e.layout).let { l ->
        (0 until l.lineCount).map { "${l.getLineStart(it)}:${l.getLineTop(it)}-${l.getLineBaseline(it)}-${l.getLineBottom(it)}" }
    }

    private fun ink(e: NotesEditText) = e.editableText.let { it.getSpans(0, it.length, LinkInk::class.java).single() }
    private fun inkWidth(e: NotesEditText) = ink(e).let {
        it.getSize(e.paint, e.editableText, e.editableText.getSpanStart(it), e.editableText.getSpanEnd(it), null)
    }

    @Test fun everyStyleChangeLaysOutLikeAFreshNote() {
        val long = "$url/a/very/long/path/that/certainly/wraps/onto/another/visual/line/index.html"
        val failures = mutableListOf<String>()
        for (image in listOf(false, true)) for (address in listOf(url, long)) for (template in listOf(
            "<p>%s</p><p>Below</p>", "<p>Before %s after the card and enough words to wrap to a second line</p><p>Below</p>",
            "<p>Above</p><ul><li>%s tail</li></ul><p>Below</p>", "<p>Above</p><p>%s</p>",
        )) {
            LinkPreviews.evict(address)
            if (image) LinkPreviews.seed(address, LinkPreview("Dolomites", Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888)))
            val start = template.format("<a href=\"$address\" data-notes-layout=\"url\">$address</a>")
            val (host, e) = mount("<html>\n$start\n</html>")
            repeat(5) { step ->
                val at = e.editableText.indexOf(address)
                checkNotNull(e.cycleLink(checkNotNull(e.findLinkAtOffset(e.editableText, at + 2)), 1))
                pass(host)
                val style = e.editableText.getSpans(0, e.editableText.length, LinkMarkSpan::class.java).single().layout
                val fresh = mount(SpannableHtmlBridge.toHtml(e.editableText)).second
                if (lines(e) != lines(fresh) || e.height != fresh.height) {
                    failures += "image=$image long=${address == long} $template step=$step $style\n live ${e.height} ${lines(e)}\n open ${fresh.height} ${lines(fresh)}"
                }
            }
            LinkPreviews.evict(address)
        }
        assertTrue("${failures.size} stale layouts\n" + failures.take(6).joinToString("\n"), failures.isEmpty())
    }

    @Test fun firstOpenReservesRoomForTheCard() {
        LinkPreviews.seed(url, LinkPreview("Dolomites", Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888)))
        val (host, e) = mount("<html>\n<p>A</p><p><a href=\"$url\" data-notes-layout=\"square\">$url</a></p><p>B</p>\n</html>")
        pass(host)
        assertEquals(e.layout.height + e.totalPaddingTop + e.totalPaddingBottom, e.height)
    }

    @Test fun failedPreviewKeepsItsStatusReadable() {
        val bad = "https://i.o"
        val (host, e) = mount("<html>\n<p><a href=\"$bad\" data-notes-layout=\"pill\">$bad</a></p>\n</html>")
        assertTrue("short card is only ${inkWidth(e) / d}dp", inkWidth(e) >= 180 * d)
        LinkPreviews.fail(bad)
        e.refreshLinks(bad)
        pass(host)
        val text = android.graphics.Paint().apply { textSize = 12 * d }
        val needed = (59 + 9 + 10 + 8) * d + text.measureText(app.getString(com.adawoodjee.notes.poc.R.string.link_preview_unavailable))
        assertTrue("status needs $needed, card is ${inkWidth(e)}", inkWidth(e) >= needed)
    }

    @Test fun aFailedFetchReportsBackExactlyOnce() {
        var calls = 0
        // Plain http is refused before any connection is opened.
        LinkPreviews.request(app, "http://127.0.0.1", true) { calls++ }
        val end = System.currentTimeMillis() + 5000
        while (calls == 0 && System.currentTimeMillis() < end) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            Thread.sleep(10)
        }
        assertEquals(1, calls)
        assertTrue(LinkPreviews.broken("http://127.0.0.1"))
        assertTrue(!LinkPreviews.pending("http://127.0.0.1"))
        LinkPreviews.evict("http://127.0.0.1")
    }

    @Test fun codeLinesAreEvenAndTighterThanBody() {
        val (_, e) = mount("<html>\n<p>one body line</p><p>two body line</p><codeblock><p>alpha</p><p>beta</p><p></p><p>delta</p><p>omega</p></codeblock><p>after</p>\n</html>")
        val l = e.layout
        fun pitch(i: Int) = l.getLineBaseline(i + 1) - l.getLineBaseline(i)
        val code = (2..5).map(::pitch)
        assertTrue("uneven $code", code.max() - code.min() <= 1)
        assertTrue("code ${code[0] / d}dp, body ${pitch(0) / d}dp", code[0] <= 19 * d && code[0] < pitch(0))
    }

    @Test fun codeFitsAThirdMoreTextPerLine() {
        val (_, e) = mount("<html>\n<codeblock><p>${"x".repeat(200)}</p></codeblock>\n</html>")
        assertTrue("only ${e.layout.getLineEnd(0)} per line", e.layout.getLineEnd(0) >= 34)
    }

    @Test fun codePanelGapsMatchAboveAndBelow() {
        for (tail in listOf("", "<p>after</p>")) {
            val (_, e) = mount("<html>\n<codeblock><p>ALPHA</p><p>OMEGA</p></codeblock>$tail\n</html>")
            val l = e.layout
            val bounds = android.graphics.Rect()
            android.text.TextPaint(e.paint).also { EditorType.applyCode(it, inline = false) }.getTextBounds("A", 0, 1, bounds)
            val above = l.getLineBaseline(0) - bounds.height() - l.getLineTop(0)
            val below = l.getLineBottom(1) - l.getLineBaseline(1)
            assertEquals("tail='$tail'", above / d, below / d, 1f)
        }
    }

    @Test fun cardsLeaveOnlyAnOrdinaryGapBelow() {
        LinkPreviews.seed(url, LinkPreview("Dolomites", Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888)))
        for (style in listOf("pill", "square")) {
            val (_, e) = mount("<html>\n<p><a href=\"$url\" data-notes-layout=\"$style\">$url</a></p><p>B</p><p>C</p>\n</html>")
            val l = e.layout
            val card = l.getLineBottom(0) - l.getLineBaseline(0)
            val text = l.getLineBottom(1) - l.getLineBaseline(1)
            assertEquals(style, text / d, card / d, 1f)
        }
    }

    @Test fun codePanelStaysWholeAcrossBlankLines() {
        val (host, e) = mount("<html>\n<p>before</p><codeblock><p>alpha</p><p></p><p>omega</p></codeblock><p>after</p>\n</html>")
        val picture = Bitmap.createBitmap(e.width, e.height, Bitmap.Config.ARGB_8888)
        host.draw(android.graphics.Canvas(picture))
        val l = e.layout
        val x = e.totalPaddingLeft - (6 * d).toInt()
        fun inked(line: Int) = picture.getPixel(x, e.totalPaddingTop + (l.getLineTop(line) + l.getLineBottom(line)) / 2) != 0
        assertEquals(listOf(false, true, true, true, false), (0..4).map(::inked))
    }

    @Test fun theCardItselfRedrawsWhenItsFetchFails() {
        val refused = "http://127.0.0.1"
        val (_, e) = mount("<html>\n<p><a href=\"$refused\" data-notes-layout=\"pill\">$refused</a></p>\n</html>")
        val before = ink(e)
        e.retryLinkPreview(refused)
        val end = System.currentTimeMillis() + 5000
        while (ink(e) === before && System.currentTimeMillis() < end) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            Thread.sleep(10)
        }
        assertTrue("card never changed", ink(e) !== before)
        LinkPreviews.evict(refused)
    }
}
