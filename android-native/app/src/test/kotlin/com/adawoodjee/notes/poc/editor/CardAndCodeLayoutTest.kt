package com.adawoodjee.notes.poc.editor

import android.app.Application
import android.graphics.Bitmap
import android.view.View.MeasureSpec
import android.view.MotionEvent
import android.view.InputDevice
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

    @Test fun pillSaysNoTitleOnlyOnceThePageHasAnswered() {
        val note = "<html>\n<p><a href=\"$url\" data-notes-layout=\"pill\">$url</a></p>\n</html>"
        assertEquals("dolomites.org", ink(mount(note).second).subtitle)
        LinkPreviews.seed(url, LinkPreview(null, Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888)))
        assertEquals("No title", ink(mount(note).second).subtitle)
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

    @Test fun codePanelLinesUpWithTheTextAroundIt() {
        val (host, e) = mount("<html>\n<p>before</p><codeblock><p>alpha</p><p>omega</p></codeblock><p>after</p>\n</html>")
        val picture = Bitmap.createBitmap(e.width, e.height, Bitmap.Config.ARGB_8888)
        host.draw(android.graphics.Canvas(picture))
        val l = e.layout
        val seam = e.totalPaddingTop + l.getLineBottom(1)
        val inked = (0 until e.width).filter { picture.getPixel(it, seam) != 0 }
        assertEquals(e.totalPaddingLeft, inked.first())
        assertEquals(e.width - e.totalPaddingRight - 1, inked.last())
        assertEquals(0f, l.getPrimaryHorizontal(0), 0f)
        assertEquals("code keeps its room inside the panel", 12f, l.getPrimaryHorizontal(l.getLineStart(1)) / d, 1f)
    }

    @Test fun anEmptySecondCodeLineLeavesTheFirstOneAlone() {
        fun first(body: String) = mount("<html>\n<codeblock>$body</codeblock>\n</html>").second.let {
            (it.layout.getLineBaseline(0) / d) to (it.layout.getPrimaryHorizontal(0) / d)
        }
        val usual = first("<p>alpha</p><p>omega</p>")
        assertEquals(usual, first("<p>alpha</p><p></p>"))
        assertEquals(usual, first("<p>alpha</p><p></p><p>omega</p>"))
    }

    @Test fun codePanelStaysWholeAcrossBlankLines() {
        val (host, e) = mount("<html>\n<p>before</p><codeblock><p>alpha</p><p></p><p>omega</p></codeblock><p>after</p>\n</html>")
        val picture = Bitmap.createBitmap(e.width, e.height, Bitmap.Config.ARGB_8888)
        host.draw(android.graphics.Canvas(picture))
        val l = e.layout
        val x = e.width - e.totalPaddingRight - (4 * d).toInt()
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

    private fun attached(html: String): NotesEditText {
        val activity = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val editor = NotesEditText(activity).apply { loadHtml(html) }
        activity.setContentView(editor, FrameLayout.LayoutParams(-1, -2))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        check(editor.isAttachedToWindow && editor.width > 0)
        return editor
    }

    @org.robolectric.annotation.Implements(value = LinkPreviewCache::class, isInAndroidSdk = false)
    internal class PreviewDisk {
        @org.robolectric.annotation.Implementation
        fun read(file: java.io.File) = LinkPreview("Mountains", Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888))
    }

    @Config(shadows = [PreviewDisk::class])
    @Test fun delayedRetryUpdatesBothCardsInTheWindow() {
        LinkPreviews.fail(url)
        val card = """<p><a href="$url" data-notes-layout="square">$url</a></p>"""
        val e = attached("<html>\n$card$card<p>Below</p>\n</html>")
        val before = e.height
        e.retryLinkPreview(url)
        val end = System.currentTimeMillis() + 5000
        while (LinkPreviews.pending(url) && System.currentTimeMillis() < end) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            Thread.sleep(10)
        }
        org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
        check(LinkPreviews.cached(url)?.image != null)
        val l = e.layout
        assertTrue(e.height > before)
        assertEquals(lines(e).toString(), l.getLineTop(1), l.getLineTop(2) - l.getLineTop(1))
    }

    @Test fun retryDoesNotSettleForACachedTitle() {
        val address = "http://127.0.0.1"
        LinkPreviews.seed(address, LinkPreview("Old title", null))
        var done = false
        LinkPreviews.retry(app, address) { done = true }
        try {
            assertTrue(LinkPreviews.pending(address))
        } finally {
            val end = System.currentTimeMillis() + 5000
            while (!done && System.currentTimeMillis() < end) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                Thread.sleep(10)
            }
            LinkPreviews.evict(address)
        }
    }

    @Test fun doubleTapOpensCardWithoutShowingOptions() {
        LinkPreviews.seed(url, LinkPreview("Mountains", null))
        val e = attached("<html>\n<p><a href=\"$url\" data-notes-layout=\"pill\">$url</a></p>\n</html>")
        var taps = 0
        e.onLinkTapped = { taps++ }
        fun tap() {
            val now = android.os.SystemClock.uptimeMillis()
            for (action in 0..1) {
                val event = android.view.MotionEvent.obtain(now, now + action * 20, action,
                    e.totalPaddingLeft + 24*d, e.totalPaddingTop + 24*d, 0)
                e.onTouchEvent(event)
                event.recycle()
            }
        }
        tap()
        org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
        assertEquals(0, taps)
        tap()
        org.robolectric.shadows.ShadowLooper.idleMainLooper(500, java.util.concurrent.TimeUnit.MILLISECONDS)
        assertEquals(0, taps)
        assertEquals(url, org.robolectric.Shadows.shadowOf(app).nextStartedActivity.dataString)
        tap()
        org.robolectric.shadows.ShadowLooper.idleMainLooper(500, java.util.concurrent.TimeUnit.MILLISECONDS)
        assertEquals(1, taps)
    }
    private fun click(e: NotesEditText, button: Int, shift: Float = 0f) {
        val now = android.os.SystemClock.uptimeMillis()
        val pointer = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_MOUSE }
        val coords = MotionEvent.PointerCoords().apply {
            x = e.totalPaddingLeft + 20*d + shift
            y = e.totalPaddingTop + e.layout.getLineBottom(0)/2f
        }
        for (action in 0..1) {
            val event = MotionEvent.obtain(now, now + action*20, action, 1, arrayOf(pointer), arrayOf(coords),
                0, if (action == 0) button else 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0)
            e.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    @Test fun secondaryDoubleClickDoesNotOpen() {
        LinkPreviews.seed(url, LinkPreview("Mountains", null))
        val e = attached("""<p><a href="$url" data-notes-layout="pill">$url</a></p>""")
        e.clearFocus()
        e.onLinkTapped = {}
        repeat(2) { click(e, MotionEvent.BUTTON_SECONDARY) }
        assertEquals(null, org.robolectric.Shadows.shadowOf(app).nextStartedActivity)
    }

    /** Injected and accessibility clicks can arrive from a mouse without naming a button. */
    @Test fun unnamedButtonDoubleClickOpens() {
        LinkPreviews.seed(url, LinkPreview("Mountains", null))
        val e = attached("""<p><a href="$url" data-notes-layout="pill">$url</a></p>""")
        e.clearFocus()
        e.onLinkTapped = {}
        repeat(2) { click(e, 0) }
        assertEquals(url, org.robolectric.Shadows.shadowOf(app).nextStartedActivity?.dataString)
    }

    @Test fun primaryDoubleClickOpensOnceAndSingleClickShowsOptions() {
        LinkPreviews.seed(url, LinkPreview("Mountains", Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888)))
        val intents = org.robolectric.Shadows.shadowOf(app)
        for (style in listOf("title", "url", "pill", "square")) for (focused in listOf(false, true)) {
            val e = attached("""<p><a href="$url" data-notes-layout="$style">$url</a></p>""")
            if (focused) e.requestFocus() else e.clearFocus()
            e.setSelection(0)
            assertEquals(focused, e.isFocused)
            assertEquals(style, e.findLinkAtOffset(e.editableText, 0)?.layout?.name?.lowercase())
            var taps = 0
            e.onLinkTapped = { taps++ }
            click(e, MotionEvent.BUTTON_PRIMARY)
            org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
            click(e, MotionEvent.BUTTON_PRIMARY, 3f)
            org.robolectric.shadows.ShadowLooper.idleMainLooper(500, java.util.concurrent.TimeUnit.MILLISECONDS)
            assertEquals("$style focused=$focused", url, intents.nextStartedActivity?.dataString)
            assertEquals(null, intents.nextStartedActivity)
            assertEquals(0, taps)
            assertTrue(!e.hasSelection())
            click(e, MotionEvent.BUTTON_PRIMARY)
            org.robolectric.shadows.ShadowLooper.idleMainLooper(500, java.util.concurrent.TimeUnit.MILLISECONDS)
            assertEquals(1, taps)
        }
    }
}
