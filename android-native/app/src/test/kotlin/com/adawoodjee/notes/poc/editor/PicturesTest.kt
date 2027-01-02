package com.adawoodjee.notes.poc.editor

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.view.MotionEvent
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import com.adawoodjee.notes.core.images.NoteImage
import com.adawoodjee.notes.core.images.imageTag
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class PicturesTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val d get() = app.resources.displayMetrics.density
    private val one = NoteImage("11111111-1111-4111-8111-111111111111", "", 200, 100)
    private val two = NoteImage("22222222-2222-4222-8222-222222222222", "A \"cat\"", 4000, 3000)
    private val p1 = "<p>${imageTag(one)}</p>"
    private val p2 = "<p>${imageTag(two)}</p>"

    @Before @After fun reset() = NotePictures.clear()

    private fun mount(body: String): Pair<FrameLayout, NotesEditText> {
        val editor = NotesEditText(app).apply {
            layoutParams = FrameLayout.LayoutParams(-1, -2)
            loadHtml("<html>\n$body\n</html>")
        }
        val host = FrameLayout(app).apply { addView(editor) }
        pass(host)
        return host to editor
    }

    private fun pass(host: FrameLayout, width: Int = 360) {
        host.measure(MeasureSpec.makeMeasureSpec((width * d).toInt(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        host.layout(0, 0, host.measuredWidth, host.measuredHeight)
    }

    private fun lines(e: NotesEditText) = checkNotNull(e.layout).let { l ->
        (0 until l.lineCount).map { "${l.getLineStart(it)}:${l.getLineTop(it)}-${l.getLineBottom(it)}" }
    }
    private fun body(e: NotesEditText) = SpannableHtmlBridge.toHtml(e.editableText)
        .removePrefix("<html>").removeSuffix("</html>").replace("\n", "")
    private fun inks(e: NotesEditText) = e.editableText.let { it.getSpans(0, it.length, PictureInk::class.java) }

    /** Put at [caret], then checked against the same note opened afresh. */
    private fun insert(start: String, caret: Int, vararg images: NoteImage = arrayOf(one)): NotesEditText {
        val (host, e) = mount(start)
        e.setSelection(caret)
        e.insertPictures(images.toList(), caret)
        pass(host)
        assertEquals("layout of $start at $caret", lines(mount(body(e)).second), lines(e))
        val after = body(e)
        e.undo()
        assertEquals("undo of $start", body(mount(start).second), body(e))
        e.redo()
        assertEquals(after, body(e))
        return e
    }

    @Test fun staysInTheTextAndKeepsItsTag() {
        val (_, e) = mount("<h1>T</h1>$p1<p>a ${imageTag(two)} b</p>")
        assertEquals("<h1>T</h1>$p1<p>a ${imageTag(two)} b</p>", body(e))
        assertEquals(listOf("Image", "A \"cat\""), inks(e).map { it.contentDescription.toString() })
    }

    @Test fun goesOnItsOwnLine() {
        assertEquals("<p>ab</p>$p1<br>", body(insert("<p>ab</p>", 2)))
        assertEquals("<p>ab</p>$p1<p>cd</p>", body(insert("<p>abcd</p>", 2)))
        assertEquals("<p>ab</p>$p1<p>cd</p>", body(insert("<p>ab</p><p>cd</p>", 2)))
        assertEquals("$p1<p>ab</p>", body(insert("<p>ab</p>", 0)))
        assertEquals("<p>ab</p>$p1<p>cd</p>", body(insert("<p>ab</p><p></p><p>cd</p>", 3)))
        assertEquals("<p>ab</p>$p1$p2<p>cd</p>", body(insert("<p>ab</p><p>cd</p>", 2, one, two)))
    }

    @Test fun goesAfterTheBlockItIsPutIn() {
        assertEquals("<h1>Title</h1>$p1<br>", body(insert("<h1>Title</h1>", 2)))
        assertEquals("<h1></h1>$p1<br>", body(insert("<h1></h1>", 0)))
        assertEquals("<h1>Title</h1>$p1<p>x</p>", body(insert("<h1>Title</h1><p>x</p>", 2)))
        assertEquals("<ul><li>a</li><li>b</li></ul>$p1<p>x</p>",
            body(insert("<ul><li>a</li><li>b</li></ul><p>x</p>", 0)))
        assertEquals("<blockquote><p>a</p><p>b</p></blockquote>$p1<h2>x</h2>",
            body(insert("<blockquote><p>a</p><p>b</p></blockquote><h2>x</h2>", 1)))
        assertEquals("<codeblock><p>a</p><p>b</p></codeblock>$p1<ul><li>x</li></ul>",
            body(insert("<codeblock><p>a</p><p>b</p></codeblock><ul><li>x</li></ul>", 1)))
    }

    @Test fun leavesMarksAroundItAlone() {
        assertEquals("<p><b>ab</b></p>$p1<p><b>cd</b></p>", body(insert("<p><b>abcd</b></p>", 2)))
        assertEquals("<p><b>ab</b></p>$p1<br>", body(insert("<p><b>ab</b></p>", 2)))
    }

    @Test fun writingGoesOnBelowIt() {
        val (_, e) = mount("<p>ab</p><p>cd</p>")
        e.insertPictures(listOf(one), 2)
        e.editableText.insert(e.selectionStart, "x")
        assertEquals("<p>ab</p>$p1<p>xcd</p>", body(e))
    }

    @Test fun keepsRoomBeforeItIsRead() {
        val (host, e) = mount("<p>a</p>$p2<p>b</p>")
        val room = (360 - 44) * 3000 / 4000
        fun height() = e.layout.getLineBottom(1) - e.layout.getLineTop(1)
        assertTrue("${height() / d}", height() in ((room + 4) * d).toInt()..((room + 24) * d).toInt())
        val before = lines(e)
        NotePictures.seed(two.id, Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888))
        e.redrawPictures()
        pass(host)
        assertEquals(before, lines(e))
        pass(host, 700)
        assertEquals((480 * d).roundToInt(), inks(e).single().width)
        pass(host)
        assertEquals(before, lines(e))
    }

    @Test fun drawsThePictureWhereItsRoomIs() {
        val red = Bitmap.createBitmap(20, 10, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val (host, e) = mount("<p>a</p>$p1<p>b</p>")
        val shot = Bitmap.createBitmap(host.width, host.height, Bitmap.Config.ARGB_8888)
        // The empty box first, as on a phone.
        host.draw(Canvas(shot))
        NotePictures.seed(one.id, red)
        host.draw(Canvas(shot))
        val box = checkNotNull(e.pictureBox(inks(e).single()))
        assertEquals(200 * d, box.width(), 1f)
        assertEquals(100 * d, box.height(), 1f)
        assertEquals(Color.RED, shot.getPixel(box.centerX().toInt(), box.centerY().toInt()))
        assertFalse(Color.RED == shot.getPixel(box.centerX().toInt(), box.bottom.toInt() + 3))
        assertFalse("the corners are round", Color.RED == shot.getPixel(box.left.toInt() + 2, box.top.toInt() + 2))
    }

    @Test fun aTapOpensItWithoutTheKeyboard() {
        NotePictures.seed(one.id, Bitmap.createBitmap(20, 10, Bitmap.Config.ARGB_8888))
        val (_, e) = mount("<p>a</p>$p1<p>b</p>")
        var opened: TappedPicture? = null
        e.onPictureTapped = { opened = it }
        val box = checkNotNull(e.pictureBox(inks(e).single()))
        fun tap(x: Float, y: Float) {
            for ((action, time) in listOf(MotionEvent.ACTION_DOWN to 0L, MotionEvent.ACTION_UP to 40L)) {
                e.dispatchTouchEvent(MotionEvent.obtain(0, time, action, x, y, 0))
            }
        }
        tap(box.centerX(), box.centerY())
        assertEquals(one, opened?.image)
        assertFalse(e.isFocused)
        opened = null
        tap(box.right + 30 * d, box.centerY())
        assertNull(opened)
    }

    @Test fun describesAndRemoves() {
        val (host, e) = mount("<p>a</p>$p1<p>b</p>$p1")
        e.changePicture(6, one.id, "Two \"dogs\"")
        assertEquals("<p>a</p>$p1<p>b</p><p>${imageTag(one.copy(alt = "Two \"dogs\""))}</p>", body(e))
        e.changePicture(2, one.id, null)
        pass(host)
        assertEquals("<p>a</p><p>b</p><p>${imageTag(one.copy(alt = "Two \"dogs\""))}</p>", body(e))
        e.undo()
        assertEquals("<p>a</p>$p1<p>b</p><p>${imageTag(one.copy(alt = "Two \"dogs\""))}</p>", body(e))
        e.changePicture(0, two.id, null)
        assertEquals("<p>a</p>$p1<p>b</p><p>${imageTag(one.copy(alt = "Two \"dogs\""))}</p>", body(e))
    }

    @Test fun aPlaceFollowsWhatIsTypedBeforeIt() {
        val (_, e) = mount("<p>ab</p><p>cd</p>")
        e.setSelection(2)
        val place = e.markPlace()
        e.editableText.insert(0, "xyz")
        assertEquals(5, e.takePlace(place))
        e.loadHtml("<html>\n<p>q</p>\n</html>")
        assertEquals(1, e.takePlace(place))
    }

    @Test fun copiesBetweenNotes() {
        val (_, from) = mount("<p>ab</p>$p2<p>cd</p>")
        from.setSelection(1, 6)
        from.onTextContextMenuItem(android.R.id.cut)
        assertEquals("<p>ad</p>", body(from))
        val clip = checkNotNull(app.getSystemService(ClipboardManager::class.java).primaryClip)
        assertEquals("b\nA \"cat\"\nc", clip.getItemAt(0).text.toString())
        val (host, to) = mount("<h1>T</h1><p>xy</p>")
        to.setSelection(3)
        to.onTextContextMenuItem(android.R.id.paste)
        pass(host)
        assertEquals("<h1>T</h1><p>xb</p>$p2<p>cy</p>", body(to))
        assertEquals(1, inks(to).size)
        to.undo()
        assertEquals("<h1>T</h1><p>xy</p>", body(to))
    }

    @Test fun neverPastesAnEmptyPictureMark() {
        app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", "a\uFFFCb"))
        val (_, e) = mount("<p>x</p>")
        e.setSelection(1)
        e.onTextContextMenuItem(android.R.id.paste)
        assertEquals("<p>xab</p>", body(e))
    }

    @Test fun takesPastedPicturesButPrefersText() {
        val (_, e) = mount("<p>x</p>")
        val got = mutableListOf<Uri>()
        e.onPicturesReceived = { uris, _ -> got += uris }
        val board = app.getSystemService(ClipboardManager::class.java)
        val uri = Uri.parse("content://pictures/1")
        board.setPrimaryClip(ClipData("", arrayOf("image/png"), ClipData.Item(uri)))
        e.setSelection(1)
        e.onTextContextMenuItem(android.R.id.paste)
        assertEquals(listOf(uri), got)
        assertEquals("<p>x</p>", body(e))
        got.clear()
        board.setPrimaryClip(ClipData("", arrayOf("text/plain", "image/png"), ClipData.Item("words", null, uri)))
        e.onTextContextMenuItem(android.R.id.paste)
        assertTrue(got.isEmpty())
        assertEquals("<p>xwords</p>", body(e))
    }
}
