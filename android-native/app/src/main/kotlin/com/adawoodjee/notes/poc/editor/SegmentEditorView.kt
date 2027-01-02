package com.adawoodjee.notes.poc.editor

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.widget.NestedScrollView
import com.adawoodjee.notes.core.document.DocLine
import com.adawoodjee.notes.core.document.FindMatch
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.document.ImageSegment
import com.adawoodjee.notes.core.document.LinkCardSegment
import com.adawoodjee.notes.core.document.NoteDocument
import com.adawoodjee.notes.core.document.NoteSegment
import com.adawoodjee.notes.core.document.TextBlockSegment
import com.adawoodjee.notes.poc.ui.components.NotesIcons
import com.adawoodjee.notes.poc.ui.theme.NotesColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun NoteDocument.layoutKey() = segments.map {
    when (it) {
        is TextBlockSegment -> it.id
        is ImageSegment -> it
        is LinkCardSegment -> it
    }
}

internal fun segmentHistory(json: String?, segment: TextBlockSegment): String? {
    if (json == null) return null
    return try {
        val stack = org.json.JSONObject(json).getJSONObject("segments").getString(segment.id)
        val history = org.json.JSONObject(stack)
        val saved = history.getJSONArray("entries").getJSONObject(history.getInt("currentIndex"))
        stack.takeIf { saved.getString("html") == HtmlCodec.writeLines(segment.lines) }
    } catch (_: org.json.JSONException) {
        null
    }
}

/**
 * Bridges Compose toolbars/ViewModels to the active native [NotesEditText] instance(s)
 * without triggering Compose recomposition on normal typing keystrokes.
 */
class SegmentEditorController {
    // Created on a worker, consumed once by the first native view on the UI thread.
    private var preparedBlock: PreparedBlock? = null
    private class PreparedBlock(
        val lines: List<DocLine>,
        val colors: EditorStyleColors,
        val spacing: Boolean,
        val html: String,
        val text: android.text.SpannableStringBuilder,
        val snapshot: ParagraphSnapshot?,
    )

    internal suspend fun prepareDocument(html: String, colors: EditorStyleColors, spacing: Boolean): NoteDocument {
        val (document, block) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val doc = NoteDocument.fromHtml(html)
            val segment = doc.segments.singleOrNull() as? TextBlockSegment
            doc to segment?.lines?.takeIf { it.isNotEmpty() }?.let { lines ->
                val text = SpannableHtmlBridge.buildSpannable(lines, colors, spacing)
                val snapshot = if (text.length >= DocumentEditable.LARGE_DOCUMENT) {
                    ParagraphSnapshot().also { it.refresh(text) }
                } else null
                PreparedBlock(lines, colors, spacing, HtmlCodec.writeLines(lines), text, snapshot)
            }
        }
        preparedBlock = block
        return document
    }

    internal fun loadInitialBlock(editor: NotesEditText, lines: List<DocLine>) {
        val block = preparedBlock
        preparedBlock = null
        if (block != null && block.lines === lines && block.colors == editor.styleColors &&
            block.spacing == editor.blockSpacingEnabled
        ) {
            editor.loadLines(lines, block.html, block.text)
            (editor.editableText as? DocumentEditable)?.snapshot = block.snapshot
        } else {
            editor.loadLines(lines)
        }
    }

    internal var onPictureTapped: ((TappedPicture) -> Unit)? = null
    internal var onPicturesReceived: ((NotesEditText, List<android.net.Uri>, Any) -> Unit)? = null

    internal fun redrawPictures() {
        for (ref in segmentEditors.values) ref.get()?.redrawPictures()
    }

    /** A new description, or null to take it out. */
    internal fun changePicture(picture: TappedPicture, alt: String?) {
        val editor = segmentEditors[picture.segmentId]?.get() ?: return
        editor.changePicture(picture.at, picture.image.id, alt)
    }

    private var activeEditorRef: WeakReference<NotesEditText>? = null
    private val segmentEditors = LinkedHashMap<String, WeakReference<NotesEditText>>()
    private var pendingDocument: NoteDocument? = null
    private var softKeyboardHidden: Boolean = false

    private val _styleState = MutableStateFlow(SelectionStyleState())
    val styleState: StateFlow<SelectionStyleState> = _styleState.asStateFlow()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    private val _isFocused = MutableStateFlow(false)
    val isFocused: StateFlow<Boolean> = _isFocused.asStateFlow()

    private var boundDocument: NoteDocument? = null

    internal fun bindDocument(document: NoteDocument) {
        if (boundDocument === document) return
        boundDocument = document
        pendingDocument = document
    }

    internal fun attachSegmentEditor(segmentId: String, editText: NotesEditText, makeActive: Boolean) {
        segmentEditors[segmentId] = WeakReference(editText)
        editText.editorSegmentId = segmentId
        editText.showSoftInputOnFocus = !softKeyboardHidden
        editText.onPictureTapped = { onPictureTapped?.invoke(it) }
        editText.onPicturesReceived = { pictures, permission -> onPicturesReceived?.invoke(editText, pictures, permission) }
        editText.onSelectionStyleChanged = { state ->
            if (activeEditorRef?.get() === editText) {
                _styleState.value = state
            }
        }
        editText.onHistoryChanged = { undoAvailable, redoAvailable ->
            if (activeEditorRef?.get() === editText) {
                _canUndo.value = undoAvailable
                _canRedo.value = redoAvailable
            }
        }
        editText.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                setActiveEditor(editText)
            }
            val anyFocused = hasAnyFocusedEditor()
            _isFocused.value = anyFocused
            editText.externalFocusListener?.invoke(anyFocused)
        }
        if (makeActive || activeEditorRef?.get() == null) {
            setActiveEditor(editText)
        }
        _isFocused.value = hasAnyFocusedEditor()
    }

    internal fun detachSegmentEditor(segmentId: String, editText: NotesEditText) {
        if (segmentEditors[segmentId]?.get() === editText) {
            segmentEditors.remove(segmentId)
        }
        if (activeEditorRef?.get() === editText) {
            val fallback = segmentEditors.values.firstNotNullOfOrNull { it.get() }
            activeEditorRef = fallback?.let(::WeakReference)
            _styleState.value = fallback?.currentStyleState() ?: SelectionStyleState()
            _canUndo.value = fallback?.canUndo ?: false
            _canRedo.value = fallback?.canRedo ?: false
        }
        _isFocused.value = hasAnyFocusedEditor()
    }

    private fun hasAnyFocusedEditor(): Boolean =
        segmentEditors.values.any { it.get()?.hasFocus() == true }

    private fun setActiveEditor(editText: NotesEditText) {
        activeEditorRef = WeakReference(editText)
        _styleState.value = editText.currentStyleState()
        _canUndo.value = editText.canUndo
        _canRedo.value = editText.canRedo
    }

    fun toggleBold() {
        activeEditorRef?.get()?.toggleBold()
    }

    fun toggleItalic() {
        activeEditorRef?.get()?.toggleItalic()
    }

    fun toggleUnderline() {
        activeEditorRef?.get()?.toggleUnderline()
    }

    fun toggleStrike() {
        activeEditorRef?.get()?.toggleStrike()
    }

    fun toggleInlineCode() {
        activeEditorRef?.get()?.toggleInlineCode()
    }

    fun toggleHighlight(hue: HighlightHue) {
        activeEditorRef?.get()?.toggleHighlight(hue)
    }

    fun applyHighlight(hue: HighlightHue) {
        activeEditorRef?.get()?.applyHighlight(hue)
    }

    fun setSoftKeyboardHidden(hidden: Boolean) {
        softKeyboardHidden = hidden
        for (ref in segmentEditors.values) {
            ref.get()?.showSoftInputOnFocus = !hidden
        }
        val active = activeEditorRef?.get()
            ?: segmentEditors.values.firstNotNullOfOrNull { it.get() }
        active?.setSoftKeyboardHidden(hidden)
    }

    fun setBlockStyle(kind: String) {
        activeEditorRef?.get()?.setBlockStyle(kind)
    }

    fun toggleList(kind: String) {
        activeEditorRef?.get()?.toggleList(kind)
    }

    fun indentList() {
        activeEditorRef?.get()?.indentList()
    }

    fun outdentList() {
        activeEditorRef?.get()?.outdentList()
    }

    fun undo() {
        activeEditorRef?.get()?.undo()
    }

    fun redo() {
        activeEditorRef?.get()?.redo()
    }

    private fun primaryEditor(): NotesEditText? =
        activeEditorRef?.get() ?: segmentEditors.values.firstNotNullOfOrNull { it.get() }

    internal fun typingIdleFor(ms: Long): Boolean =
        segmentEditors.values.all { it.get()?.isUserTypingIdle(ms) != false }

    private fun mountedEditorsInOrder(): List<NotesEditText> =
        segmentEditors.values.mapNotNull { it.get() }

    fun setFindMatches(matches: List<FindMatch>, activeIndex: Int) {
        val editors = mountedEditorsInOrder()
        if (editors.isEmpty()) return
        if (editors.size == 1) {
            editors[0].setFindMatches(matches, activeIndex)
            return
        }

        var globalOffset = 0
        for (editor in editors) {
            val segLen = editor.plainText().length
            val segStart = globalOffset
            val segEnd = segStart + segLen
            val localMatches = ArrayList<FindMatch>()
            var localActiveIndex = -1
            for (i in matches.indices) {
                val m = matches[i]
                if (m.end > segStart && m.start < segEnd) {
                    val clampedStart = (m.start - segStart).coerceIn(0, segLen)
                    val clampedEnd = (m.end - segStart).coerceIn(clampedStart, segLen)
                    if (clampedEnd > clampedStart) {
                        if (i == activeIndex) {
                            localActiveIndex = localMatches.size
                        }
                        localMatches.add(FindMatch(start = clampedStart, end = clampedEnd))
                    }
                }
            }
            editor.setFindMatches(localMatches, localActiveIndex)
            globalOffset = segEnd + 1 // Joined with '\n' in getPlainText()
        }
    }

    fun clearFindMatches() {
        for (editor in mountedEditorsInOrder()) {
            editor.clearFindMatches()
        }
    }

    fun scrollToFindMatch(match: FindMatch) {
        val editors = mountedEditorsInOrder()
        if (editors.isEmpty()) return
        if (editors.size == 1) {
            editors[0].scrollToFindMatch(match)
            return
        }

        var globalOffset = 0
        for (editor in editors) {
            val segLen = editor.plainText().length
            val segStart = globalOffset
            val segEnd = segStart + segLen
            if (match.start in segStart..segEnd) {
                val localStart = (match.start - segStart).coerceIn(0, segLen)
                val localEnd = (match.end - segStart).coerceIn(localStart, segLen)
                editor.scrollToFindMatch(FindMatch(start = localStart, end = localEnd))
                return
            }
            globalOffset = segEnd + 1
        }
    }

    fun getPlainText(): String {
        val editors = mountedEditorsInOrder()
        if (editors.isEmpty()) {
            return pendingDocument?.let { HtmlCodec.toPlainText(it.toHtml()) }.orEmpty()
        }
        if (editors.size == 1) {
            return editors[0].plainText()
        }
        return editors.joinToString("\n") { it.plainText() }
    }

    fun replaceDocumentHtml(newHtml: String) {
        val newDoc = NoteDocument.fromHtml(newHtml)
        pendingDocument = newDoc
        val editors = mountedEditorsInOrder()
        if (newDoc.segments.size <= 1 && newDoc.segments.all { it is TextBlockSegment }) {
            val editor = primaryEditor()
            editor?.replaceDocumentHtml(newHtml)
            return
        }
        for (segment in newDoc.segments) {
            if (segment is TextBlockSegment) {
                val mounted = segmentEditors[segment.id]?.get() ?: continue
                mounted.replaceDocumentHtml(HtmlCodec.writeLines(segment.lines))
            }
        }
        if (editors.size == 1 && newDoc.segments.none { it is TextBlockSegment && segmentEditors.containsKey(it.id) }) {
            editors[0].replaceDocumentHtml(newHtml)
        }
    }

    internal fun captureUndoHistory(): UndoRedoStack.Export? {
        val doc = pendingDocument ?: return primaryEditor()?.captureUndoHistory()
        if (doc.segments.size <= 1) return primaryEditor()?.captureUndoHistory()
        // A single active stack would restore edits into the wrong side of an image.
        val stacks = doc.segments.filterIsInstance<TextBlockSegment>().associate { block ->
            val editor = segmentEditors[block.id]?.get() ?: return null
            block.id to editor.captureUndoHistory()
        }
        if (stacks.isEmpty()) return null
        return UndoRedoStack.Export(stacks.mapValues { it.value.revision }) {
            val sections = org.json.JSONObject()
            stacks.forEach { (id, stack) -> sections.put(id, stack.encode()) }
            org.json.JSONObject().put("segments", sections).toString()
        }
    }

    fun restoreUndoHistoryJson(json: String) {
        primaryEditor()?.restoreUndoHistoryJson(json)
    }

    fun flushHtmlNow(): String {
        val doc = pendingDocument
        if (doc == null || doc.segments.size <= 1 && doc.segments.all { it is TextBlockSegment }) {
            val singleEditor = activeEditorRef?.get()
                ?: segmentEditors.values.firstNotNullOfOrNull { it.get() }
            if (singleEditor != null) {
                return singleEditor.flushHtmlNow()
            }
            return doc?.toHtml() ?: HtmlCodec.toEnrichedHtml("")
        }

        val flushedSegments = ArrayList<NoteSegment>(doc.segments.size)
        for (segment in doc.segments) {
            when (segment) {
                is TextBlockSegment -> {
                    val mounted = segmentEditors[segment.id]?.get()
                    if (mounted != null) {
                        // Commit any uncommitted undo state on this segment and extract live DocLines.
                        mounted.flushHtmlNow()
                        val liveLines = SpannableHtmlBridge.toDocLines(mounted.editableText)
                        flushedSegments.add(segment.copy(lines = liveLines))
                    } else {
                        flushedSegments.add(segment)
                    }
                }
                is LinkCardSegment -> flushedSegments.add(segment)
                is ImageSegment -> flushedSegments.add(segment)
            }
        }
        val updatedDoc = NoteDocument(flushedSegments)
        pendingDocument = updatedDoc
        return updatedDoc.toHtml()
    }

    fun applyRemoteUpdate(doc: NoteDocument): Boolean {
        if (mountedEditorsInOrder().any { !it.isUserTypingIdle() || it.isComposing() }) return false
        val active = activeEditorRef?.get()
        val previous = pendingDocument
        pendingDocument = doc
        // Compose will remount changed structures. Never apply a whole note to
        // a single active paragraph from the old layout.
        if (previous != null && previous.layoutKey() != doc.layoutKey()) return true
        if (doc.segments.size <= 1 && doc.segments.all { it is TextBlockSegment }) {
            val lines = (doc.segments.firstOrNull() as? TextBlockSegment)?.lines
                ?: listOf(DocLine(kind = "h1"))
            val editor = active ?: segmentEditors.values.firstNotNullOfOrNull { it.get() }
            return editor?.applyRemoteUpdate(lines) ?: true
        }

        for (segment in doc.segments) {
            if (segment is TextBlockSegment) {
                val mounted = segmentEditors[segment.id]?.get() ?: continue
                if (!mounted.applyRemoteUpdate(segment.lines)) {
                    return false
                }
            }
        }
        return true
    }

    internal fun voiceEditor(id: String? = null): NotesEditText? =
        if (id == null) primaryEditor() else segmentEditors[id]?.get()

    internal fun focusNewNote() {
        val editor = activeEditorRef?.get() ?: return
        if (editor.isAttachedToWindow && editor.requestFocus()) {
            editor.setSoftKeyboardHidden(false)
        }
    }

    fun cycleLink(link: TappedLink): TappedLink? =
        segmentEditors[link.segmentId]?.get()?.cycleLink(link, 1)

    fun retryLinkPreview(url: String) {
        for (ref in segmentEditors.values) ref.get()?.retryLinkPreview(url)
    }

    fun updateLink(link: TappedLink, newText: String, newUrl: String): Boolean {
        val segId = link.segmentId ?: return false
        val editor = segmentEditors[segId]?.get() ?: activeEditorRef?.get() ?: return false
        return editor.updateLink(link.start, link.end, newText, newUrl)
    }

    fun removeLink(link: TappedLink): Boolean {
        val segId = link.segmentId ?: return false
        val editor = segmentEditors[segId]?.get() ?: activeEditorRef?.get() ?: return false
        return editor.removeLink(link.start, link.end)
    }

    fun dismissKeyboard() {
        softKeyboardHidden = false
        for (ref in segmentEditors.values) {
            ref.get()?.showSoftInputOnFocus = true
        }
        val editor = activeEditorRef?.get() ?: return
        editor.clearFocus()
        val imm = editor.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(editor.windowToken, 0)
    }
}

fun NotesColors.toEditorStyleColors(density: Float): EditorStyleColors = EditorStyleColors(
    foreground = foreground.toArgb(),
    mutedForeground = mutedForeground.toArgb(),
    limeTint = limeTint.toArgb(),
    background = background.toArgb(),
    codeBackground = muted.toArgb(),
    highlightDefaultBg = if (isDark) 0x55EAB308 else 0x88FEF08A.toInt(),
    linkColor = limeTint.toArgb(),
    density = density,
)

/**
 * Smooth `OverScroller` spline-flinging scroll container for [NotesEditText] with a custom
 * zero-alloc 3dp rounded fading iOS-style overlay scrollbar.
 */
internal class NotesScrollContainer(context: Context) : NestedScrollView(context) {

    private val density: Float = resources.displayMetrics.density
    private val touchSlop: Int = ViewConfiguration.get(context).scaledTouchSlop
    private val barWidthPx: Float = SCROLLBAR_WIDTH_DP * density
    private val rightInsetPx: Float = SCROLLBAR_RIGHT_INSET_DP * density
    private val barRadiusPx: Float = SCROLLBAR_RADIUS_DP * density
    private val minThumbHeightPx: Float = SCROLLBAR_MIN_THUMB_DP * density

    private val scrollbarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val scrollbarRect = RectF()

    var reduceMotion: Boolean = false
    var scrollbarColor: Int = 0x592A2C26
    var topTrackInsetPx: Int = 0
        private set
    var bottomTrackInsetPx: Int = 0
        private set

    internal var scrollbarAlphaFactor: Float = 0f
        private set
    private var targetAlpha: Float = 0f
    private var fadeAnimator: ValueAnimator? = null

    private var interceptDownX: Float = 0f
    private var interceptDownY: Float = 0f

    private val hideScrollbarRunnable = Runnable {
        animateScrollbarTo(toAlpha = 0f, durationMs = SCROLLBAR_FADE_OUT_MS)
    }

    init {
        isFillViewport = true
        isSmoothScrollingEnabled = true
        isVerticalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        clipToPadding = false
        setWillNotDraw(false)
    }

    fun attachEditor(editText: NotesEditText) {
        configureHostedEditor(editText)
        addView(
            editText,
            LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
    }

    override fun onViewAdded(child: View?) {
        super.onViewAdded(child)
        if (child is NotesEditText) {
            configureHostedEditor(child)
        }
    }

    private fun configureHostedEditor(editText: NotesEditText) {
        editText.isVerticalScrollBarEnabled = false
        editText.isNestedScrollingEnabled = false
    }

    fun setTrackInsets(topPx: Int, bottomPx: Int) {
        topTrackInsetPx = topPx.coerceAtLeast(0)
        bottomTrackInsetPx = bottomPx.coerceAtLeast(0)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        (getChildAt(0) as? NotesEditText)?.refreshDrawingWindow(scrollY, h)
        val previousTop = scrollY
        super.onSizeChanged(w, h, oldw, oldh)
        if (h <= 0 || h >= oldh || w != oldw) return
        val editor = getChildAt(0) as? NotesEditText ?: return
        val layout = editor.layout ?: return
        val end = editor.selectionEnd
        if (!editor.hasFocus() || end !in 0..layout.text.length) return

        // The focused child spans the full document. Follow only a visible line
        // the dock would cover, never an old selection the reader scrolled past.
        val line = layout.getLineForOffset(end)
        val origin = editor.top + editor.totalPaddingTop - editor.scrollY
        val top = origin + layout.getLineTop(line)
        val bottom = origin + layout.getLineBottom(line)
        if (bottom <= previousTop || top >= previousTop + oldh) return
        val target = minOf(top, bottom + bottomTrackInsetPx - h)
        if (target > scrollY) scrollTo(scrollX, target)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                interceptDownX = ev.x
                interceptDownY = ev.y
            }
            MotionEvent.ACTION_MOVE -> {
                val absDx = abs(ev.x - interceptDownX)
                val absDy = abs(ev.y - interceptDownY)
                if (absDx > touchSlop && absDx > absDy) {
                    return false
                }
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun computeScrollDeltaToGetChildRectOnScreen(rect: Rect): Int {
        if (childCount == 0) return 0
        val safeHeight = height - topTrackInsetPx - bottomTrackInsetPx
        if (safeHeight <= rect.height()) {
            return super.computeScrollDeltaToGetChildRectOnScreen(rect)
        }

        val child = getChildAt(0)
        val lp = child.layoutParams as LayoutParams
        val childSize = child.height + lp.topMargin + lp.bottomMargin
        val safeTop = scrollY + topTrackInsetPx
        val safeBottom = scrollY + height - bottomTrackInsetPx

        var scrollYDelta = 0
        if (rect.bottom > safeBottom && rect.top > safeTop) {
            scrollYDelta += if (rect.height() > safeHeight) {
                rect.top - safeTop
            } else {
                rect.bottom - safeBottom
            }
            val distanceToBottom = (childSize - (scrollY + height)).coerceAtLeast(0)
            scrollYDelta = minOf(scrollYDelta, distanceToBottom)
        } else if (rect.top < safeTop && rect.bottom < safeBottom) {
            scrollYDelta -= if (rect.height() > safeHeight) {
                safeBottom - rect.bottom
            } else {
                safeTop - rect.top
            }
            scrollYDelta = maxOf(scrollYDelta, -scrollY)
        }
        return scrollYDelta
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        if (t == oldt) return
        (getChildAt(0) as? NotesEditText)?.refreshDrawingWindow(t, height)
        val viewportExtent = computeVerticalScrollExtent().let { if (it > 0) it else height }
        val scrollRange = computeVerticalScrollRange()
        if (scrollRange <= viewportExtent) return

        removeCallbacks(hideScrollbarRunnable)
        if (reduceMotion) {
            fadeAnimator?.cancel()
            targetAlpha = 1f
            if (scrollbarAlphaFactor != 1f) {
                scrollbarAlphaFactor = 1f
                invalidate()
            }
        } else if (scrollbarAlphaFactor < 1f && (targetAlpha != 1f || fadeAnimator?.isRunning != true)) {
            animateScrollbarTo(toAlpha = 1f, durationMs = SCROLLBAR_FADE_IN_MS)
        }
        postDelayed(hideScrollbarRunnable, SCROLLBAR_HOLD_MS)
    }

    override fun onDrawForeground(canvas: Canvas) {
        super.onDrawForeground(canvas)
        drawOverlayScrollbar(canvas)
    }

    private fun drawOverlayScrollbar(canvas: Canvas) {
        if (scrollbarAlphaFactor <= 0f || width <= 0 || height <= 0) return

        val viewportExtent = computeVerticalScrollExtent().let { if (it > 0) it else height }
        val scrollRange = computeVerticalScrollRange()
        val maxScroll = scrollRange - viewportExtent
        if (maxScroll <= 0) return

        val trackTop = topTrackInsetPx.toFloat()
        val trackBottom = (height - bottomTrackInsetPx).toFloat()
        val trackHeight = trackBottom - trackTop
        if (trackHeight <= 0f) return

        val baseAlpha = Color.alpha(scrollbarColor)
        val effectiveAlpha = (baseAlpha * scrollbarAlphaFactor).roundToInt().coerceIn(0, 255)
        if (effectiveAlpha <= 0) return

        val proportionalThumb = trackHeight * (viewportExtent.toFloat() / scrollRange.toFloat())
        val thumbHeight = proportionalThumb.coerceIn(minOf(minThumbHeightPx, trackHeight), trackHeight)
        val availableTravel = (trackHeight - thumbHeight).coerceAtLeast(0f)
        val scrollFraction = (scrollY.toFloat() / maxScroll.toFloat()).coerceIn(0f, 1f)

        // NestedScrollView canvas is offset by (scrollX, scrollY) relative to the visible viewport.
        val thumbTop = scrollY + trackTop + availableTravel * scrollFraction
        val thumbBottom = thumbTop + thumbHeight
        val thumbRight = scrollX + width - rightInsetPx
        val thumbLeft = thumbRight - barWidthPx

        scrollbarRect.set(thumbLeft, thumbTop, thumbRight, thumbBottom)
        scrollbarPaint.color = (scrollbarColor and 0x00FFFFFF) or (effectiveAlpha shl 24)
        canvas.drawRoundRect(scrollbarRect, barRadiusPx, barRadiusPx, scrollbarPaint)
    }

    private fun animateScrollbarTo(toAlpha: Float, durationMs: Long) {
        if (reduceMotion) {
            fadeAnimator?.cancel()
            targetAlpha = toAlpha
            if (scrollbarAlphaFactor != toAlpha) {
                scrollbarAlphaFactor = toAlpha
                invalidate()
            }
            return
        }
        fadeAnimator?.cancel()
        targetAlpha = toAlpha
        if (scrollbarAlphaFactor == toAlpha) return

        val animator = fadeAnimator ?: ValueAnimator().apply {
            addUpdateListener { va ->
                scrollbarAlphaFactor = va.animatedValue as Float
                invalidate()
            }
            fadeAnimator = this
        }
        animator.setFloatValues(scrollbarAlphaFactor, toAlpha)
        animator.duration = durationMs
        animator.start()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(hideScrollbarRunnable)
        fadeAnimator?.cancel()
        scrollbarAlphaFactor = 0f
        targetAlpha = 0f
        super.onDetachedFromWindow()
    }

    companion object {
        internal const val SCROLLBAR_WIDTH_DP: Float = 3.0f
        internal const val SCROLLBAR_RIGHT_INSET_DP: Float = 3.0f
        internal const val SCROLLBAR_RADIUS_DP: Float = 1.5f
        internal const val SCROLLBAR_MIN_THUMB_DP: Float = 36.0f
        internal const val SCROLLBAR_FADE_IN_MS: Long = 120L
        internal const val SCROLLBAR_HOLD_MS: Long = 850L
        internal const val SCROLLBAR_FADE_OUT_MS: Long = 350L
    }
}

@Composable
fun SegmentEditorView(
    document: NoteDocument,
    controller: SegmentEditorController,
    colors: NotesColors,
    reduceMotion: Boolean,
    onContentDirty: () -> Unit,
    modifier: Modifier = Modifier,
    editDate: String = "",
    topInsetDp: Dp = 0.dp,
    bottomInsetDp: Dp = 48.dp,
    blockSpacingEnabled: Boolean = true,
    initialUndoHistoryJson: String? = null,
    onFocusChanged: (Boolean) -> Unit = {},
    onLinkTapped: (TappedLink) -> Unit = {},
) {
    val densityObj = LocalDensity.current
    val density = densityObj.density
    val topInsetPx = with(densityObj) { topInsetDp.roundToPx() }
    val bottomInsetPx = with(densityObj) { bottomInsetDp.roundToPx() }
    val inlineSegmentVerticalPx = with(densityObj) { 6.dp.roundToPx() }
    val editorColors = remember(colors, density) { colors.toEditorStyleColors(density) }
    val scrollbarColor = remember(colors) { colors.foreground.copy(alpha = 0.35f).toArgb() }
    val latestOnDirty by rememberUpdatedState(onContentDirty)
    val latestOnFocusChanged by rememberUpdatedState(onFocusChanged)
    val latestOnLinkTapped by rememberUpdatedState(onLinkTapped)

    controller.bindDocument(document)

    val isSingleTextSegment = document.segments.isEmpty() ||
        (document.segments.size == 1 && document.segments[0] is TextBlockSegment)

    if (isSingleTextSegment) {
        val singleSegment = document.segments.firstOrNull() as? TextBlockSegment
        val segmentId = singleSegment?.id ?: "seg-0"
        val segmentLines = singleSegment?.lines ?: remember { listOf(DocLine(kind = "h1")) }

        // Reserve space in the editor padding so cursor, find and touch coordinates
        // include the date while the editor remains the scroll view's direct child.
        val scroll = remember { mutableIntStateOf(0) }
        val dateHeightPx = if (editDate.isEmpty()) 0 else with(densityObj) { DateLineHeight.roundToPx() }
        Box(modifier.fillMaxSize()) {
            SingleTextBlockEditor(
                segmentId = segmentId,
                lines = segmentLines,
                controller = controller,
                editorColors = editorColors,
                scrollbarColor = scrollbarColor,
                reduceMotion = reduceMotion,
                blockSpacingEnabled = blockSpacingEnabled,
                initialUndoHistoryJson = initialUndoHistoryJson,
                fillViewport = true,
                makeActiveOnAttach = true,
                topInsetPx = topInsetPx,
                bottomInsetPx = bottomInsetPx,
                onContentDirty = { latestOnDirty() },
                onFocusChanged = { latestOnFocusChanged(it) },
                onLinkTapped = { latestOnLinkTapped(it) },
                modifier = Modifier.fillMaxSize(),
                dateHeightPx = dateHeightPx,
                dateScroll = scroll,
            )
            if (editDate.isNotEmpty()) {
                EditDate(editDate, colors, Modifier.offset { IntOffset(0, topInsetPx - scroll.intValue) })
            }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            if (topInsetDp > 0.dp) {
                Spacer(modifier = Modifier.height(topInsetDp))
            }
            if (editDate.isNotEmpty()) EditDate(editDate, colors)
            var firstTextAssigned = false
            for (segment in document.segments) {
                when (segment) {
                    is TextBlockSegment -> {
                        val makeActive = !firstTextAssigned
                        firstTextAssigned = true
                        SingleTextBlockEditor(
                            segmentId = segment.id,
                            lines = segment.lines,
                            controller = controller,
                            editorColors = editorColors,
                            scrollbarColor = scrollbarColor,
                            reduceMotion = reduceMotion,
                            blockSpacingEnabled = blockSpacingEnabled,
                            initialUndoHistoryJson = remember(segment, initialUndoHistoryJson) {
                                segmentHistory(initialUndoHistoryJson, segment)
                            },
                            fillViewport = false,
                            makeActiveOnAttach = makeActive,
                            topInsetPx = inlineSegmentVerticalPx,
                            bottomInsetPx = inlineSegmentVerticalPx,
                            onContentDirty = { latestOnDirty() },
                            onFocusChanged = { latestOnFocusChanged(it) },
                            onLinkTapped = { latestOnLinkTapped(it) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    is LinkCardSegment -> {
                        LinkCardPlaceholder(
                            segment = segment,
                            colors = colors,
                            onClick = {
                                latestOnLinkTapped(
                                    TappedLink(
                                        segmentId = null,
                                        start = -1,
                                        end = -1,
                                        text = segment.url,
                                        url = segment.url,
                                        isExplicitSpan = false,
                                    ),
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 22.dp, vertical = 6.dp),
                        )
                    }
                    is ImageSegment -> {
                        ImagePlaceholder(
                            segment = segment,
                            colors = colors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 22.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            if (bottomInsetDp > 0.dp) {
                Spacer(modifier = Modifier.height(bottomInsetDp))
            }
        }
    }
}

private class LoadedSegmentTag(
    var segmentId: String,
    var sourceLinesRef: List<DocLine>,
    var undoHistoryRestored: Boolean = false,
)

private val DateLineHeight = 20.sp

@Composable
private fun EditDate(date: String, colors: NotesColors, modifier: Modifier = Modifier) {
    Text(date, modifier.fillMaxWidth(), color = colors.mutedForeground, fontSize = 12.sp,
        lineHeight = DateLineHeight, maxLines = 1, overflow = TextOverflow.Ellipsis,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}

@Composable
private fun SingleTextBlockEditor(
    segmentId: String,
    lines: List<DocLine>,
    controller: SegmentEditorController,
    editorColors: EditorStyleColors,
    scrollbarColor: Int,
    reduceMotion: Boolean,
    blockSpacingEnabled: Boolean,
    initialUndoHistoryJson: String?,
    fillViewport: Boolean,
    makeActiveOnAttach: Boolean,
    topInsetPx: Int,
    bottomInsetPx: Int,
    onContentDirty: () -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    onLinkTapped: (TappedLink) -> Unit,
    modifier: Modifier = Modifier,
    dateHeightPx: Int = 0,
    dateScroll: MutableIntState? = null,
) {
    val holder = remember(segmentId, fillViewport) { arrayOfNulls<NotesEditText>(1) }

    DisposableEffect(segmentId, fillViewport, controller) {
        onDispose {
            holder[0]?.let { controller.detachSegmentEditor(segmentId, it) }
        }
    }

    if (fillViewport) {
        AndroidView(
            modifier = modifier,
            factory = { ctx ->
                val editText = NotesEditText(ctx).apply {
                    this.reduceMotion = reduceMotion
                    this.blockSpacingEnabled = blockSpacingEnabled
                    setContentInsets(topPx = topInsetPx + dateHeightPx, bottomPx = bottomInsetPx)
                    updateThemeColors(editorColors)
                    controller.loadInitialBlock(this, lines)
                    val restoredNow = if (!initialUndoHistoryJson.isNullOrBlank()) {
                        restoreUndoHistoryJson(initialUndoHistoryJson)
                        true
                    } else {
                        false
                    }
                    tag = LoadedSegmentTag(
                        segmentId = segmentId,
                        sourceLinesRef = lines,
                        undoHistoryRestored = restoredNow,
                    )
                    this.onContentDirty = onContentDirty
                    this.externalFocusListener = onFocusChanged
                    this.onLinkTapped = onLinkTapped
                    holder[0] = this
                }
                NotesScrollContainer(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    this.reduceMotion = reduceMotion
                    this.scrollbarColor = scrollbarColor
                    setTrackInsets(topPx = topInsetPx, bottomPx = bottomInsetPx)
                    setOnScrollChangeListener(NestedScrollView.OnScrollChangeListener { _, _, y, _, _ ->
                        dateScroll?.intValue = y
                    })
                    attachEditor(editText)
                    controller.attachSegmentEditor(segmentId, editText, makeActive = makeActiveOnAttach)
                }
            },
            update = { scrollContainer ->
                scrollContainer.reduceMotion = reduceMotion
                scrollContainer.scrollbarColor = scrollbarColor
                scrollContainer.setTrackInsets(topPx = topInsetPx, bottomPx = bottomInsetPx)

                val editText = holder[0] ?: (scrollContainer.getChildAt(0) as? NotesEditText) ?: return@AndroidView
                updateMountedNotesEditText(
                    editText = editText,
                    segmentId = segmentId,
                    lines = lines,
                    editorColors = editorColors,
                    reduceMotion = reduceMotion,
                    blockSpacingEnabled = blockSpacingEnabled,
                    initialUndoHistoryJson = initialUndoHistoryJson,
                    topInsetPx = topInsetPx + dateHeightPx,
                    bottomInsetPx = bottomInsetPx,
                    onContentDirty = onContentDirty,
                    onFocusChanged = onFocusChanged,
                    onLinkTapped = onLinkTapped,
                )
            },
        )
    } else {
        AndroidView(
            modifier = modifier,
            factory = { ctx ->
                NotesEditText(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    )
                    isVerticalScrollBarEnabled = false
                    this.reduceMotion = reduceMotion
                    this.blockSpacingEnabled = blockSpacingEnabled
                    setContentInsets(topPx = topInsetPx, bottomPx = bottomInsetPx)
                    updateThemeColors(editorColors)
                    loadLines(lines)
                    tag = LoadedSegmentTag(
                        segmentId = segmentId,
                        sourceLinesRef = lines,
                        undoHistoryRestored = false,
                    )
                    this.onContentDirty = onContentDirty
                    this.externalFocusListener = onFocusChanged
                    this.onLinkTapped = onLinkTapped
                    holder[0] = this
                    controller.attachSegmentEditor(segmentId, this, makeActive = makeActiveOnAttach)
                }
            },
            update = { editText ->
                updateMountedNotesEditText(
                    editText = editText,
                    segmentId = segmentId,
                    lines = lines,
                    editorColors = editorColors,
                    reduceMotion = reduceMotion,
                    blockSpacingEnabled = blockSpacingEnabled,
                    initialUndoHistoryJson = initialUndoHistoryJson,
                    topInsetPx = topInsetPx,
                    bottomInsetPx = bottomInsetPx,
                    onContentDirty = onContentDirty,
                    onFocusChanged = onFocusChanged,
                    onLinkTapped = onLinkTapped,
                )
            },
        )
    }
}

private fun updateMountedNotesEditText(
    editText: NotesEditText,
    segmentId: String,
    lines: List<DocLine>,
    editorColors: EditorStyleColors,
    reduceMotion: Boolean,
    blockSpacingEnabled: Boolean,
    initialUndoHistoryJson: String?,
    topInsetPx: Int,
    bottomInsetPx: Int,
    onContentDirty: () -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    onLinkTapped: (TappedLink) -> Unit,
) {
    editText.reduceMotion = reduceMotion
    editText.blockSpacingEnabled = blockSpacingEnabled
    editText.onContentDirty = onContentDirty
    editText.externalFocusListener = onFocusChanged
    editText.onLinkTapped = onLinkTapped
    editText.setContentInsets(topPx = topInsetPx, bottomPx = bottomInsetPx)
    editText.updateThemeColors(editorColors)

    val loadedTag = editText.tag as? LoadedSegmentTag
    if (loadedTag == null || loadedTag.segmentId != segmentId) {
        editText.loadLines(lines)
        val restoredNow = if (!initialUndoHistoryJson.isNullOrBlank()) {
            editText.restoreUndoHistoryJson(initialUndoHistoryJson)
            true
        } else {
            false
        }
        editText.tag = LoadedSegmentTag(
            segmentId = segmentId,
            sourceLinesRef = lines,
            undoHistoryRestored = restoredNow,
        )
    } else {
        if (loadedTag.sourceLinesRef !== lines) {
            // External document substitution (e.g. switching notes or remote sync)
            editText.applyRemoteUpdate(lines)
            loadedTag.sourceLinesRef = lines
        }
        if (!loadedTag.undoHistoryRestored && !initialUndoHistoryJson.isNullOrBlank()) {
            editText.restoreUndoHistoryJson(initialUndoHistoryJson)
            loadedTag.undoHistoryRestored = true
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun LinkCardPlaceholder(
    segment: LinkCardSegment,
    colors: NotesColors,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Surface(
        modifier = modifier.combinedClickable(
            enabled = onClick != null,
            onClick = { onClick?.invoke() },
            onDoubleClick = { openEditorLink(context, segment.url) },
        ),
        shape = RoundedCornerShape(12.dp),
        color = colors.card,
        border = BorderStroke(1.dp, colors.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = NotesIcons.Link,
                contentDescription = null,
                tint = colors.limeTint,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = segment.url,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Link preview (${segment.style.name.lowercase()})",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.mutedForeground,
                )
            }
        }
    }
}

@Composable
fun ImagePlaceholder(
    segment: ImageSegment,
    colors: NotesColors,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = colors.card,
        border = BorderStroke(1.dp, colors.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = NotesIcons.Image,
                contentDescription = segment.alt.ifEmpty { "Note image" },
                tint = colors.mutedForeground,
                modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = segment.alt.ifEmpty { "Attached image" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.foreground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = segment.attachmentId,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.mutedForeground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
