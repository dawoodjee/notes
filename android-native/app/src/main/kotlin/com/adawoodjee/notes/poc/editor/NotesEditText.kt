package com.adawoodjee.notes.poc.editor

import android.animation.ValueAnimator
import com.adawoodjee.notes.poc.R
import com.adawoodjee.notes.poc.ui.theme.LinkStyle
import com.adawoodjee.notes.poc.ui.theme.UiPreferences
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.TextUtils
import android.text.TextWatcher
import android.text.style.LeadingMarginSpan
import android.util.AttributeSet
import android.util.TypedValue
import android.view.DragEvent
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.InputMethodManager
import androidx.appcompat.widget.AppCompatEditText
import androidx.core.view.ContentInfoCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.core.widget.NestedScrollView
import com.adawoodjee.notes.core.document.DocLine
import com.adawoodjee.notes.core.document.FindMatch
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.document.NoteDocument
import com.adawoodjee.notes.core.document.TextBlockSegment
import com.adawoodjee.notes.core.document.sameLines
import com.adawoodjee.notes.core.images.NoteImage
import com.adawoodjee.notes.core.images.imageTag
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Native rich-text segment editor powered directly by Android's `DynamicLayout` —
 * zero WebView, zero RN bridge, and zero per-keystroke HTML serialization.
 */
class NotesEditText @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.editTextStyle,
) : AppCompatEditText(context, attrs, defStyleAttr) {

    var styleColors: EditorStyleColors = defaultStyleColors(resources.displayMetrics.density)
        private set

    var reduceMotion: Boolean = false

    var blockSpacingEnabled: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            if (!initialized) return
            val ed = editableText ?: return
            withProgrammaticChange {
                SpannableHtmlBridge.refreshBlockSpacingSpans(
                    editable = ed,
                    density = styleColors.density,
                    blockSpacingEnabled = value,
                )
                ed.pulseForceRedraw(0, ed.length)
            }
            requestLayout()
            invalidate()
        }

    var onContentDirty: (() -> Unit)? = null
    var onSelectionStyleChanged: ((SelectionStyleState) -> Unit)? = null
    var onHistoryChanged: ((canUndo: Boolean, canRedo: Boolean) -> Unit)? = null
    internal var externalFocusListener: ((Boolean) -> Unit)? = null

    private val horizontalPaddingPx: Int = (22f * resources.displayMetrics.density).roundToInt()

    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val findMatchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = FIND_MATCH_BG_COLOR
    }
    private val activeFindMatchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ACTIVE_FIND_MATCH_BG_COLOR
    }
    private val highlightRect = RectF()
    private val cachedFontMetrics = Paint.FontMetrics()
    private val visibleClipRect = Rect()

    private var findMatches: List<FindMatch> = emptyList()
    private var activeFindMatchIndex: Int = -1

    private val undoStack = UndoRedoStack()
    private val activeAnimators = HashMap<CheckboxListSpan, ValueAnimator>()

    private var initialized: Boolean = false
    private var isApplyingProgrammaticChange: Boolean = false
    private var suppressBringIntoView: Boolean = false
    private var hasUncommittedTypingSnapshot: Boolean = false
    private var isDirtySinceLastFlush: Boolean = false
    private var lastUserInputUptimeMs: Long = 0L

    private var lastEmittedStyleState: SelectionStyleState? = null
    private var lastEmittedCanUndo: Boolean = false
    private var lastEmittedCanRedo: Boolean = false

    // Pending collapsed-cursor inline toggle overrides (e.g. toggling Bold or Highlight before typing a word)
    private sealed interface PendingHighlightOverride {
        data class Apply(val hue: HighlightHue) : PendingHighlightOverride
        data object Clear : PendingHighlightOverride
    }

    private val pendingInlineToggles = HashMap<String, Boolean>()
    private var pendingHighlightOverride: PendingHighlightOverride? = null
    private var pendingInlineToggleAnchor: Int = -1

    // Touch gesture tracking (checkbox gutter tap, link tap & horizontal swipe-to-indent)
    private val touchSlop: Int = ViewConfiguration.get(context).scaledTouchSlop
    private var downOnCheckboxSpan: CheckboxListSpan? = null
    private var downCheckboxLine: Int = -1
    private val linkPrefs by lazy { UiPreferences(context) }
    private var freshRule: EditorSnapshot? = null
    private var literalRuleStart = -1
    private val previewOwner = java.lang.ref.WeakReference(this)
    private var pendingTap: TappedLink? = null
    private var secondTap = false
    private var tapX = 0f
    private var tapY = 0f
    private val showLinkOptions = Runnable {
        val link = pendingTap
        pendingTap = null
        if (link != null && findLinkAtOffset(editableText, link.start) == link) onLinkTapped?.invoke(link)
    }
    private var swipeLink: TappedLink? = null
    private var downOnLink: TappedLink? = null
    private var downOnLinkConsumedDown: Boolean = false
    private var touchDownX: Float = 0f
    private var touchDownY: Float = 0f
    private var touchDownRawX: Float = 0f
    private var touchDownTime: Long = 0L
    private var touchDownLineStart: Int = -1
    private var wasFocusedOnTouchDown: Boolean = false
    private var wasSelectingOnTouchDown: Boolean = false
    private var horizontalSwipeClaimed: Boolean = false

    internal var editorSegmentId: String? = null
    var onLinkTapped: ((TappedLink) -> Unit)? = null
    internal var onPictureTapped: ((TappedPicture) -> Unit)? = null

    /** Pasted, dropped or sent by the keyboard. Hold on to the second while reading: it carries the permission. */
    internal var onPicturesReceived: ((List<Uri>, Any) -> Unit)? = null
    private var downOnPicture: TappedPicture? = null

    private var pasting = false
    private var replacingSelection = false

    private val trailingDirtyRunnable = Runnable {
        onContentDirty?.invoke()
    }

    private val idleUndoSnapshotRunnable = Runnable {
        commitPendingTypingSnapshotIfNeeded(forceBoundary = false)
    }

    val canUndo: Boolean
        get() = hasUncommittedTypingSnapshot || undoStack.canUndo

    val canRedo: Boolean
        get() = !hasUncommittedTypingSnapshot && undoStack.canRedo

    // Android can ask for a styled copy of the entire note after every
    // keystroke even when importantForAutofill alone is set to NO.
    override fun getAutofillType(): Int = View.AUTOFILL_TYPE_NONE

    init {
        if (android.os.Build.VERSION.SDK_INT >= 26) importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO
        val d = resources.displayMetrics.density
        background = null
        gravity = Gravity.TOP or Gravity.START
        inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        setHorizontallyScrolling(false)
        isVerticalScrollBarEnabled = true
        EditorType.load(context)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, EditorType.BODY_SP)
        setLineSpacing(EditorType.LINE_ADD_DP * d, EditorType.LINE_MULTIPLIER)
        setPadding(
            horizontalPaddingPx,
            (12f * d).roundToInt(),
            horizontalPaddingPx,
            (48f * d).roundToInt(),
        )
        setTextColor(styleColors.foreground)
        setHintTextColor(styleColors.mutedForeground)
        highlightColor = (styleColors.limeTint and 0x00FFFFFF) or 0x38000000

        filters += android.text.InputFilter { src, from, to, _, _, _ ->
            // A picture's place without its picture, from text copied elsewhere.
            if (!pasting || src is Spanned && PictureClip.has(src) ||
                (from until to).none { src[it] == OBJECT_REPLACEMENT_CHAR }) null
            else src.substring(from, to).replace(OBJECT_REPLACEMENT_CHAR.toString(), "")
        }
        ViewCompat.setOnReceiveContentListener(this, arrayOf("image/*")) { _, content -> receive(content) }

        // InputFilter sees the actual incoming text before Android changes
        // selection or expands inclusive list spans across a new paragraph.
        var incomingBreak = false
        filters += android.text.InputFilter { src, from, to, dest, start, end ->
            if (!isApplyingProgrammaticChange && initialized) {
                incomingBreak = (from until to).any { src[it] == '\n' }
                val selected = start != end && selectionStart != selectionEnd &&
                    start == minOf(selectionStart, selectionEnd) && end == maxOf(selectionStart, selectionEnd)
                if (!replacingSelection && !pasting &&
                    (selected || incomingBreak || (start until end).any { dest[it] == '\n' })
                ) rememberSelectionForUndo()
            }
            null
        }

        addTextChangedListener(
            object : TextWatcher {
                private var pendingEnterOffset: Int = -1
                private var insertedStart: Int = -1
                private var insertedCount: Int = 0
                private var replacedCount: Int = 0

                private var removedBreak = false
                private var insertedBreak = false
                private var retainedMarker: ListLineSpan? = null
                private var followingStyles: List<Any>? = null

                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
                    if (isApplyingProgrammaticChange) return
                    freshRule = null
                    if (start <= literalRuleStart && count > 0) literalRuleStart = -1
                    removedBreak = false
                    retainedMarker = null
                    followingStyles = null
                    if (s !is Spanned) return
                    removedBreak = (start until start + count).any { s[it] == '\n' }
                    // Ordinary typing and composing-word replacements never
                    // need paragraph lookups or list marker reconstruction.
                    if (!removedBreak && !incomingBreak) return
                    val right = start + count
                    if (incomingBreak && (right == 0 || s[right - 1] == '\n')) {
                        val until = SpannableHtmlBridge.findParagraphEnd(s, right)
                        followingStyles = s.getSpans(right, until, Any::class.java).filter {
                            it is HeadingSpan || it is ListLineSpan || it is CodeBlockSpan ||
                                it is CodeBlockMonoSpan || it is QuoteSpan || it is ParagraphAlignSpan
                        }
                    }
                    val leftStart = SpannableHtmlBridge.findParagraphStart(s, start)
                    val rightEnd = SpannableHtmlBridge.findParagraphEnd(s, start + count)
                    val left = findListSpanForLine(s, leftStart, SpannableHtmlBridge.findParagraphEnd(s, start))
                    retainedMarker = if (removedBreak && leftStart == start && after == 0) {
                        findListSpanForLine(s, SpannableHtmlBridge.findParagraphStart(s, start + count), rightEnd)
                    } else left
                }

                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    (s as? DocumentEditable)?.textChanged(start, count)
                    if (isApplyingProgrammaticChange || s == null) return
                    insertedBreak = (start until start + count).any { s[it] == '\n' }
                    insertedStart = start
                    insertedCount = count
                    replacedCount = before
                    pendingEnterOffset = if (!pasting && count == 1 && before == 0 && s[start] == '\n') {
                        start
                    } else {
                        -1
                    }
                }

                override fun afterTextChanged(s: Editable?) {
                    if (isApplyingProgrammaticChange || s == null) return

                    suppressBringIntoView = false
                    lastUserInputUptimeMs = SystemClock.uptimeMillis()
                    val enterAt = pendingEnterOffset
                    pendingEnterOffset = -1

                    if (enterAt < 0 && (removedBreak || insertedBreak)) {
                        // A paste can stretch one inclusive marker across several
                        // paragraphs. Give each its own marker before drawing.
                        val start = SpannableHtmlBridge.findParagraphStart(s, insertedStart)
                        val end = SpannableHtmlBridge.findParagraphEnd(s, insertedStart + insertedCount)
                        val marker = retainedMarker
                        val untouched = followingStyles?.takeIf { insertedCount > 0 && s[insertedStart + insertedCount - 1] == '\n' }
                        retainedMarker = null
                        followingStyles = null
                        clearPendingInlineOverrides()
                        withProgrammaticChange {
                            val old = s.getSpans(start, end, ListLineSpan::class.java)
                            val followingStart = insertedStart + insertedCount
                            // An inclusive marker may stretch backwards over a paste.
                            // Anchor the original paragraph to its surviving text.
                            untouched?.forEach { s.removeSpan(it) }
                            if (old.isNotEmpty() || marker != null) {
                                old.forEach { s.removeSpan(it) }
                                var cursor = start
                                while (cursor <= end && (untouched == null || cursor < followingStart)) {
                                    val lineEnd = SpannableHtmlBridge.findParagraphEnd(s, cursor)
                                    if (marker != null) {
                                        clearBlockSpansOnLine(s, cursor, lineEnd)
                                        val item = if (cursor == start && untouched?.contains(marker) != true) marker else
                                            createListSpan(marker.kind, marker.level, checked = false, number = 1)
                                        s.setSpan(item, cursor, lineEnd, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
                                    }
                                    cursor = lineEnd + 1
                                }
                                s.pulseForceRedraw(start, end)
                            }
                            if (untouched != null) {
                                clearBlockSpansOnLine(s, followingStart, end)
                                for (style in untouched) {
                                    s.setSpan(style, followingStart, end, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
                                }
                                s.pulseForceRedraw(followingStart, end)
                            }
                            refreshListRegion(s, start, end)
                        }
                        recordUndoBoundaryNow()
                        markContentDirty()
                        emitSelectionAndHistoryIfChanged()
                        return
                    }

                    if (!pasting && insertedCount > 0 && tryRule(s, insertedStart + insertedCount, enterAt)) return
                    if (!pasting && insertedCount > 0 && autoLink(s, insertedStart + insertedCount - 1)) return
                    if (!pasting && tryStartList(s, insertedStart, insertedCount, replacedCount)) return

                    if (enterAt >= 0 && enterAt < s.length && s[enterAt] == '\n') {
                        commitPendingTypingSnapshotIfNeeded(forceBoundary = false)
                        clearPendingInlineOverrides()
                        withProgrammaticChange {
                            val splitStart = SpannableHtmlBridge.findParagraphStart(s, enterAt)
                            handleSmartEnter(s, enterAt)
                            refreshListRegion(s, splitStart, enterAt + 1)
                        }
                        recordUndoBoundaryNow()
                        markContentDirty()
                        emitSelectionAndHistoryIfChanged()
                        return
                    }

                    if (
                        insertedCount > 0 &&
                        (pendingInlineToggles.isNotEmpty() || pendingHighlightOverride != null) &&
                        insertedStart == pendingInlineToggleAnchor
                    ) {
                        withProgrammaticChange {
                            applyPendingInlineTogglesToInsertedRange(s, insertedStart, insertedStart + insertedCount)
                        }
                        clearPendingInlineOverrides()
                    }

                    // Zero per-keystroke HTML conversion! Defer snapshot serialization to idle/flush/boundary.
                    hasUncommittedTypingSnapshot = true
                    removeCallbacks(idleUndoSnapshotRunnable)
                    postDelayed(idleUndoSnapshotRunnable, UndoRedoStack.DEFAULT_COALESCE_WINDOW_MS)
                    markContentDirty()
                    emitSelectionAndHistoryIfChanged()
                }
            },
        )
        initialized = true
    }

    fun setContentInsets(topPx: Int, bottomPx: Int) {
        val clampedTop = topPx.coerceAtLeast(0)
        val clampedBottom = bottomPx.coerceAtLeast(0)
        (parent as? ViewGroup)?.clipToPadding = false
        if (
            paddingLeft == horizontalPaddingPx &&
            paddingTop == clampedTop &&
            paddingRight == horizontalPaddingPx &&
            paddingBottom == clampedBottom
        ) {
            return
        }
        setPadding(horizontalPaddingPx, clampedTop, horizontalPaddingPx, clampedBottom)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        (parent as? ViewGroup)?.clipToPadding = false
    }

    fun setSoftKeyboardHidden(hidden: Boolean) {
        showSoftInputOnFocus = !hidden
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        if (hidden) {
            imm?.hideSoftInputFromWindow(windowToken, 0)
        } else if (hasFocus()) {
            imm?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private var recordedTop = 0
    private var recordedBottom = 0

    internal fun refreshDrawingWindow(y: Int, extent: Int) {
        if (y < recordedTop || y + extent > recordedBottom) invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val host = parent as? NotesScrollContainer
        val saved = canvas.save()
        try {
            // Hardware display lists otherwise include the full, unbounded child.
            // Keep a screen of overscan in either direction for flings.
            if (host != null && host.height > 0 && height > 4 * host.height) {
                recordedTop = (host.scrollY - host.height).coerceAtLeast(0)
                recordedBottom = host.scrollY + 2 * host.height
                canvas.clipRect(0, recordedTop, width, recordedBottom)
            } else {
                recordedTop = 0
                recordedBottom = height
            }
            repositionCachedText()
            drawCodePanels(canvas)
            drawCenteredHighlights(canvas)
            drawFindMatchHighlights(canvas)
            drawEditorText(canvas)
            drawPictures(canvas)
        } finally {
            canvas.restoreToCount(saved)
        }
    }

    private var drawnLayoutHeight = -1

    /**
     * Android draws text from cached blocks and moves the later ones only when the number of
     * lines changes. A card or heading that only changes height would leave the text below it
     * in its old place, drawn over the card. Setting a shadow, even none, clears that cache.
     */
    private fun repositionCachedText() {
        val height = layout?.height ?: return
        if (height == drawnLayoutHeight) return
        drawnLayoutHeight = height
        setShadowLayer(0f, 0f, 0f, 0)
    }

    private fun drawEditorText(canvas: Canvas) {
        val ed = editableText
        val l = layout
        val end = ed.length
        // Layout ignores paragraph spans on the zero-length line after a final
        // newline. Render that marker and move only the empty line's caret.
        val margin = if (end > 0 && ed[end - 1] == '\n') {
            findListSpanForLine(ed, end, end) as? LeadingMarginSpan
                ?: ed.getSpans(end, end, CodeBlockSpan::class.java).firstOrNull { ed.getSpanStart(it) == end }
        } else null
        if (margin == null || l == null || l.lineCount == 0 ||
            l.getLineStart(l.lineCount - 1) != end || l.getParagraphLeft(l.lineCount - 1) != 0
        ) {
            super.onDraw(canvas)
            return
        }
        val line = l.lineCount - 1
        val y = totalPaddingTop + l.getLineTop(line)
        val upper = canvas.save()
        canvas.clipRect(0, 0, width, y)
        super.onDraw(canvas)
        canvas.restoreToCount(upper)
        if (!canvas.clipRect(0, y, width, height)) return
        margin.drawLeadingMargin(canvas, paint, totalPaddingLeft, 1, y,
            totalPaddingTop + l.getLineBaseline(line), totalPaddingTop + l.getLineBottom(line),
            ed, end, end, true, l)
        canvas.translate(margin.getLeadingMargin(true).toFloat(), 0f)
        super.onDraw(canvas)
    }

    private val drawPicturesAgain: () -> Unit = { if (isAttachedToWindow) invalidate() }
    private val pictureShape = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val pictureFit = Matrix()

    private fun drawPictures(canvas: Canvas) {
        val l = layout ?: return
        val ed = editableText
        val top = l.getLineForVertical((recordedTop - totalPaddingTop).coerceAtLeast(0))
        val bottom = l.getLineForVertical((recordedBottom - totalPaddingTop).coerceAtLeast(0))
        val corner = 16f * styleColors.density
        for (ink in ed.getSpans(l.getLineStart(top), l.getLineEnd(bottom), PictureInk::class.java)) {
            val box = pictureBox(ink) ?: continue
            val id = ink.image.id
            NotePictures.request(id, maxOf(box.width(), box.height()).roundToInt(), drawPicturesAgain)
            val picture = NotePictures.cached(id)
            if (picture != null) {
                pictureShape.color = android.graphics.Color.BLACK // Opaque, or the picture would be faint.
                pictureFit.setRectToRect(RectF(0f, 0f, picture.width.toFloat(), picture.height.toFloat()), box, Matrix.ScaleToFit.FILL)
                pictureShape.shader = BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                    .apply { setLocalMatrix(pictureFit) }
            } else {
                pictureShape.color = PICTURE_ROOM_COLOR
            }
            canvas.drawRoundRect(box, corner, corner, pictureShape)
            pictureShape.shader = null
            // Only when its file isn't here. While it is being read the box stays empty.
            if (picture == null && NotePictures.missing(id)) drawWaiting(canvas, box)
            val at = ed.getSpanStart(ink)
            if (at >= selectionStart && at < selectionEnd) {
                pictureShape.color = highlightColor
                canvas.drawRoundRect(box, corner, corner, pictureShape)
            }
        }
    }

    private fun drawWaiting(canvas: Canvas, box: RectF) {
        val words = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = styleColors.mutedForeground
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14f, resources.displayMetrics)
            textAlign = Paint.Align.CENTER
        }
        if (box.height() < words.fontSpacing) return
        val room = box.width() - 16 * styleColors.density
        val line = TextUtils.ellipsize(context.getString(R.string.picture_waiting), words, room, TextUtils.TruncateAt.END)
        canvas.drawText(line.toString(), box.centerX(), box.centerY() - (words.ascent() + words.descent()) / 2, words)
    }

    /** Where a picture is drawn, in this view. */
    internal fun pictureBox(ink: PictureInk): RectF? {
        val l = layout ?: return null
        val at = editableText.getSpanStart(ink)
        if (at < 0 || at >= l.text.length) return null
        val edge = totalPaddingLeft + l.getPrimaryHorizontal(at)
        val left = if (l.isRtlCharAt(at)) edge - ink.width else edge
        val bottom = (totalPaddingTop + l.getLineBaseline(l.getLineForOffset(at))).toFloat()
        return RectF(left, bottom - ink.height, left + ink.width, bottom)
    }

    private fun pictureAt(x: Float, y: Float): TappedPicture? {
        val l = layout ?: return null
        val line = l.getLineForVertical((y - totalPaddingTop).toInt())
        val ed = editableText
        return ed.getSpans(l.getLineStart(line), l.getLineEnd(line), PictureInk::class.java).firstOrNull {
            // Nothing to open while it waits for the other device, so the touch stays the text's.
            NotePictures.cached(it.image.id) != null && pictureBox(it)?.contains(x, y) == true
        }?.let { TappedPicture(editorSegmentId, ed.getSpanStart(it), it.image) }
    }

    /** A file came. */
    internal fun redrawPictures() = invalidate()

    /** One rounded panel per code block, as wide as the text around it. */
    private fun drawCodePanels(canvas: Canvas) {
        val l = layout ?: return
        val ed = text as? Spanned ?: return
        if (l.lineCount == 0 || !canvas.getClipBounds(visibleClipRect)) return
        val firstLine = l.getLineForVertical((visibleClipRect.top - totalPaddingTop).coerceIn(0, l.height))
        val lastLine = l.getLineForVertical((visibleClipRect.bottom - totalPaddingTop).coerceIn(0, l.height))
        val spans = ed.getSpans(l.getLineStart(firstLine), l.getLineEnd(lastLine), CodeBlockSpan::class.java)
        if (spans.isEmpty()) return
        spans.sortBy { ed.getSpanStart(it) }

        val d = styleColors.density
        val radius = 10f * d
        fun draw() = canvas.drawRoundRect(highlightRect, radius, radius, highlightPaint)
        var open = false
        for (span in spans) {
            val start = ed.getSpanStart(span)
            val end = ed.getSpanEnd(span)
            val (blockFirst, blockLast) = ed.blockEdges(span, start, end, CodeBlockSpan::class.java)
            val top = totalPaddingTop + l.getLineTop(l.getLineForOffset(start)).toFloat()
            val bottom = totalPaddingTop + l.getLineBottom(l.getLineForOffset(end)).toFloat()
            if (!open || blockFirst) {
                if (open) draw()
                highlightPaint.color = span.bgColor
                // A block that began above the window keeps its rounded end out of sight.
                highlightRect.set(totalPaddingLeft.toFloat(), if (blockFirst) top else top - 2 * radius,
                    (width - totalPaddingRight).toFloat(), bottom)
                open = true
            }
            highlightRect.bottom = bottom
            if (!blockLast) highlightRect.bottom += if (span === spans.last()) 2 * radius else 0f
        }
        draw()
    }

    private fun drawFindMatchHighlights(canvas: Canvas) {
        val matches = findMatches
        if (matches.isEmpty()) return
        val l = layout ?: return
        val ed = text ?: return
        val textLen = ed.length
        if (textLen == 0 || l.lineCount <= 0) return

        val d = styleColors.density
        val padY = HIGHLIGHT_PAD_Y_DP * d
        val padX = HIGHLIGHT_PAD_X_DP * d
        val radius = HIGHLIGHT_CORNER_RADIUS_DP * d

        val padLeft = totalPaddingLeft
        val padTop = totalPaddingTop

        val hasClip = canvas.getClipBounds(visibleClipRect) && !visibleClipRect.isEmpty
        val visibleTopLayoutY: Int
        val visibleBottomLayoutY: Int
        if (hasClip) {
            val rawTop = (visibleClipRect.top - padTop - padY).toInt()
            val rawBottom = (visibleClipRect.bottom - padTop + padY).toInt()
            if (rawBottom < 0 || rawTop > l.height) return
            visibleTopLayoutY = rawTop.coerceIn(0, l.height)
            visibleBottomLayoutY = rawBottom.coerceIn(visibleTopLayoutY, l.height)
        } else {
            visibleTopLayoutY = 0
            visibleBottomLayoutY = l.height
        }

        val firstVisibleLine = l.getLineForVertical(visibleTopLayoutY)
        val lastVisibleLine = l.getLineForVertical(visibleBottomLayoutY)
        if (firstVisibleLine > lastVisibleLine) return

        val visibleCharStart = l.getLineStart(firstVisibleLine)
        val visibleCharEnd = l.getLineEnd(lastVisibleLine)

        paint.getFontMetrics(cachedFontMetrics)
        val fontAscent = cachedFontMetrics.ascent
        val fontDescent = cachedFontMetrics.descent
        val activeIdx = activeFindMatchIndex

        val saveCount = canvas.save()
        try {
            if (scrollX != 0 || scrollY != 0) {
                canvas.clipRect(
                    padLeft + scrollX,
                    padTop + scrollY,
                    width - totalPaddingRight + scrollX,
                    height - totalPaddingBottom + scrollY,
                )
            }
            canvas.translate(padLeft.toFloat(), padTop.toFloat())

            for (i in matches.indices) {
                val m = matches[i]
                if (m.end <= visibleCharStart) continue
                if (m.start >= visibleCharEnd) break

                val sStart = m.start.coerceIn(0, textLen)
                val sEnd = m.end.coerceIn(0, textLen)
                if (sEnd <= sStart) continue

                val matchFirstLine = maxOf(firstVisibleLine, l.getLineForOffset(sStart))
                val matchLastLine = minOf(lastVisibleLine, l.getLineForOffset((sEnd - 1).coerceAtLeast(0)))
                if (matchFirstLine > matchLastLine) continue

                val pillPaint = if (i == activeIdx) activeFindMatchPaint else findMatchPaint

                for (line in matchFirstLine..matchLastLine) {
                    if (!populateHighlightHorizontalBounds(l, line, sStart, sEnd, padX, highlightRect)) {
                        continue
                    }
                    val minTop = if (line == 0) l.getLineTop(0).toFloat() else 0f
                    populateCenteredHighlightVerticalBounds(
                        lineTop = minTop,
                        lineBaseline = l.getLineBaseline(line).toFloat(),
                        lineAscent = l.getLineAscent(line).toFloat(),
                        fontAscent = fontAscent,
                        fontDescent = fontDescent,
                        padY = padY,
                        outRect = highlightRect,
                    )
                    canvas.drawRoundRect(highlightRect, radius, radius, pillPaint)
                }
            }
        } finally {
            canvas.restoreToCount(saveCount)
        }
    }

    private fun drawCenteredHighlights(canvas: Canvas) {
        val l = layout ?: return
        val ed = text as? Spanned ?: return
        if (ed.isEmpty() || l.lineCount <= 0) return

        val d = styleColors.density
        val padY = HIGHLIGHT_PAD_Y_DP * d
        val padX = HIGHLIGHT_PAD_X_DP * d
        val radius = HIGHLIGHT_CORNER_RADIUS_DP * d

        val padLeft = totalPaddingLeft
        val padTop = totalPaddingTop

        val hasClip = canvas.getClipBounds(visibleClipRect) && !visibleClipRect.isEmpty
        val visibleTopLayoutY: Int
        val visibleBottomLayoutY: Int
        if (hasClip) {
            val rawTop = (visibleClipRect.top - padTop - padY).toInt()
            val rawBottom = (visibleClipRect.bottom - padTop + padY).toInt()
            if (rawBottom < 0 || rawTop > l.height) return
            visibleTopLayoutY = rawTop.coerceIn(0, l.height)
            visibleBottomLayoutY = rawBottom.coerceIn(visibleTopLayoutY, l.height)
        } else {
            visibleTopLayoutY = 0
            visibleBottomLayoutY = l.height
        }

        val firstVisibleLine = l.getLineForVertical(visibleTopLayoutY)
        val lastVisibleLine = l.getLineForVertical(visibleBottomLayoutY)
        if (firstVisibleLine > lastVisibleLine) return

        val visibleCharStart = l.getLineStart(firstVisibleLine)
        val visibleCharEnd = l.getLineEnd(lastVisibleLine)
        val codeSpans = ed.getSpans(visibleCharStart, visibleCharEnd, InlineCodeSpan::class.java)
        val highlightSpans = ed.getSpans(visibleCharStart, visibleCharEnd, HighlightMarkSpan::class.java)
        if (codeSpans.isEmpty() && highlightSpans.isEmpty()) return

        paint.getFontMetrics(cachedFontMetrics)
        val fontAscent = cachedFontMetrics.ascent
        val fontDescent = cachedFontMetrics.descent

        val saveCount = canvas.save()
        try {
            if (scrollX != 0 || scrollY != 0) {
                canvas.clipRect(
                    padLeft + scrollX,
                    padTop + scrollY,
                    width - totalPaddingRight + scrollX,
                    height - totalPaddingBottom + scrollY,
                )
            }
            canvas.translate(padLeft.toFloat(), padTop.toFloat())

            fun drawPill(sStart: Int, sEnd: Int, bgColor: Int) {
                if (sEnd <= sStart || sEnd <= visibleCharStart || sStart >= visibleCharEnd) return
                val spanFirstLine = maxOf(firstVisibleLine, l.getLineForOffset(sStart.coerceIn(0, ed.length)))
                val spanLastLine = minOf(lastVisibleLine, l.getLineForOffset((sEnd - 1).coerceIn(0, ed.length)))
                if (spanFirstLine > spanLastLine) return

                highlightPaint.color = bgColor
                for (line in spanFirstLine..spanLastLine) {
                    if (!populateHighlightHorizontalBounds(l, line, sStart, sEnd, padX, highlightRect)) {
                        continue
                    }
                    // In Android Layout, getLineAscent(line) == getLineTop(line) - getLineBaseline(line)
                    // because inter-line spacing is placed in the preceding line's descent; floor against
                    // layout top (0f) so top -padY remains symmetric with bottom +padY on every line.
                    val minTop = if (line == 0) l.getLineTop(0).toFloat() else 0f
                    populateCenteredHighlightVerticalBounds(
                        lineTop = minTop,
                        lineBaseline = l.getLineBaseline(line).toFloat(),
                        lineAscent = l.getLineAscent(line).toFloat(),
                        fontAscent = fontAscent,
                        fontDescent = fontDescent,
                        padY = padY,
                        outRect = highlightRect,
                    )
                    canvas.drawRoundRect(highlightRect, radius, radius, highlightPaint)
                }
            }

            for (span in codeSpans) {
                drawPill(ed.getSpanStart(span), ed.getSpanEnd(span), span.bgColor)
            }
            for (span in highlightSpans) {
                drawPill(ed.getSpanStart(span), ed.getSpanEnd(span), span.bgColor)
            }
        } finally {
            canvas.restoreToCount(saveCount)
        }
    }

    override fun onPreDraw(): Boolean {
        return if (suppressBringIntoView) {
            val preservedScrollY = currentVerticalScrollY()
            super.onPreDraw()
            suppressBringIntoView = false
            restoreVerticalScrollY(preservedScrollY, suppressPreDrawJump = false)
            true
        } else {
            super.onPreDraw()
        }
    }

    override fun requestRectangleOnScreen(rectangle: Rect?, immediate: Boolean): Boolean {
        if (suppressBringIntoView) return false
        return super.requestRectangleOnScreen(rectangle, immediate)
    }

    fun updateThemeColors(colors: EditorStyleColors) {
        if (styleColors == colors) return
        styleColors = colors
        setTextColor(colors.foreground)
        setHintTextColor(colors.mutedForeground)
        highlightColor = (colors.limeTint and 0x00FFFFFF) or 0x38000000

        val ed = editableText ?: return
        if (ed.isEmpty() && ed.getSpans(0, 0, Any::class.java).isEmpty()) return
        val savedSelStart = selectionStart.coerceAtLeast(0)
        val savedSelEnd = selectionEnd.coerceAtLeast(0)
        val savedScrollY = currentVerticalScrollY()
        val lines = SpannableHtmlBridge.toDocLines(ed)
        withProgrammaticChange {
            setText(
                SpannableHtmlBridge.buildSpannable(lines, colors, blockSpacingEnabled),
                BufferType.EDITABLE,
            )
            refreshPresentationSpans()
            val len = editableText.length
            setSelection(savedSelStart.coerceIn(0, len), savedSelEnd.coerceIn(0, len))
            restoreVerticalScrollY(savedScrollY, suppressPreDrawJump = true)
        }
    }

    fun loadHtml(html: String) {
        val directLines = HtmlCodec.readLines(html)
        val lines = if (directLines != null) {
            directLines
        } else {
            val doc = NoteDocument.fromHtml(html)
            doc.segments.filterIsInstance<TextBlockSegment>().flatMap { it.lines }
                .ifEmpty { listOf(DocLine(kind = "h1")) }
        }
        loadLines(lines, canonicalInitialHtml = HtmlCodec.writeLines(lines))
    }

    private var usesDocumentEditable = false

    private fun setDocumentText(built: CharSequence) {
        freshRule = null
        literalRuleStart = -1
        // Use platform emoji rendering for large notes. EmojiCompat's batch
        // watcher otherwise requests another full reflow on every key.
        val large = built.length >= DocumentEditable.LARGE_DOCUMENT
        if (large && !usesDocumentEditable) {
            isEmojiCompatEnabled = false
            setEditableFactory(DocumentEditable.factory)
            usesDocumentEditable = true
        }
        setText(built, BufferType.EDITABLE)
        refreshPresentationSpans()
    }

    fun loadLines(
        lines: List<DocLine>,
        canonicalInitialHtml: String? = null,
        preparedText: android.text.SpannableStringBuilder? = null,
    ) {
        cancelCheckboxAnimators()
        removeCallbacks(trailingDirtyRunnable)
        removeCallbacks(idleUndoSnapshotRunnable)
        clearPendingInlineOverrides()

        val normalizedLines = lines.ifEmpty { listOf(DocLine(kind = "h1")) }
        val built = preparedText ?: SpannableHtmlBridge.buildSpannable(normalizedLines, styleColors, blockSpacingEnabled)
        withProgrammaticChange {
            setDocumentText(built)
            setSelection(0)
        }

        val initialHtml = canonicalInitialHtml ?: HtmlCodec.writeLines(normalizedLines)
        if (preparedText == null) {
            (editableText as? DocumentEditable)?.let { text ->
                text.snapshot = ParagraphSnapshot().also { it.refresh(text) }
            }
        }
        undoStack.reset(EditorSnapshot(html = initialHtml, selectionStart = 0, selectionEnd = 0))
        hasUncommittedTypingSnapshot = false
        isDirtySinceLastFlush = false
        lastUserInputUptimeMs = 0L
        emitSelectionAndHistoryIfChanged(force = true)
    }

    fun currentStyleState(): SelectionStyleState {
        val ed = editableText ?: return SelectionStyleState()
        val base = SpannableHtmlBridge.activeStyleMask(
            spanned = ed,
            start = selectionStart.coerceAtLeast(0),
            end = selectionEnd.coerceAtLeast(0),
        )
        if (
            (pendingInlineToggles.isEmpty() && pendingHighlightOverride == null) ||
            selectionStart != selectionEnd ||
            selectionStart != pendingInlineToggleAnchor
        ) {
            return base
        }
        val resolvedHighlightHue = when (val override = pendingHighlightOverride) {
            is PendingHighlightOverride.Apply -> override.hue
            PendingHighlightOverride.Clear -> null
            null -> base.activeHighlightHue
        }
        return base.copy(
            bold = pendingInlineToggles["b"] ?: base.bold,
            italic = pendingInlineToggles["i"] ?: base.italic,
            underline = pendingInlineToggles["u"] ?: base.underline,
            strike = pendingInlineToggles["s"] ?: base.strike,
            inlineCode = pendingInlineToggles["code"] ?: base.inlineCode,
            activeHighlightHue = resolvedHighlightHue,
        )
    }

    fun isComposing(): Boolean {
        val ed = text ?: return false
        if (BaseInputConnection.getComposingSpanStart(ed) != -1 &&
            BaseInputConnection.getComposingSpanEnd(ed) != -1
        ) {
            return true
        }
        return ed.getSpans(0, ed.length, Any::class.java).any { span ->
            (ed.getSpanFlags(span) and Spanned.SPAN_COMPOSING) != 0
        }
    }

    fun isUserTypingIdle(idleMs: Long = 1_500L): Boolean {
        if (lastUserInputUptimeMs == 0L) return true
        return (SystemClock.uptimeMillis() - lastUserInputUptimeMs) >= idleMs
    }

    /**
     * Serializes the live `Spanned` buffer to wire HTML ONLY on demand (idle debounce, Back, `ON_PAUSE`).
     */
    fun flushHtmlNow(): String {
        removeCallbacks(trailingDirtyRunnable)
        removeCallbacks(idleUndoSnapshotRunnable)
        isDirtySinceLastFlush = false
        // Every formatting operation records a boundary, and typing records its
        // snapshot on idle or here. Reuse it when autosave also exports history.
        val pending = hasUncommittedTypingSnapshot
        commitPendingTypingSnapshotIfNeeded(forceBoundary = false)
        if (pending) emitSelectionAndHistoryIfChanged()
        return undoStack.current()?.html ?: SpannableHtmlBridge.toHtml(editableText)
    }

    /**
     * Applies an incoming remote sync update ONLY when not mid-IME-composition and user typing is idle.
     * Preserves `scrollY` and clamps cursor selection safely.
     */
    fun applyRemoteUpdate(lines: List<DocLine>): Boolean {
        if (!isUserTypingIdle() || isComposing()) return false

        val ed = editableText
        if (ed != null && sameLines(SpannableHtmlBridge.toDocLines(ed), lines)) {
            return true
        }

        cancelCheckboxAnimators()
        removeCallbacks(idleUndoSnapshotRunnable)
        clearPendingInlineOverrides()

        val savedScrollY = currentVerticalScrollY()
        val savedSelStart = selectionStart.coerceAtLeast(0)
        val savedSelEnd = selectionEnd.coerceAtLeast(0)

        val normalizedLines = lines.ifEmpty { listOf(DocLine(kind = "h1")) }
        val built = SpannableHtmlBridge.buildSpannable(normalizedLines, styleColors, blockSpacingEnabled)
        var clampedStart = 0
        var clampedEnd = 0

        withProgrammaticChange {
            setDocumentText(built)
            val newLen = editableText.length
            clampedStart = savedSelStart.coerceIn(0, newLen)
            clampedEnd = savedSelEnd.coerceIn(0, newLen)
            setSelection(clampedStart, clampedEnd)
            restoreVerticalScrollY(savedScrollY, suppressPreDrawJump = true)
        }

        val remoteHtml = HtmlCodec.writeLines(normalizedLines)
        undoStack.record(
            EditorSnapshot(html = remoteHtml, selectionStart = clampedStart, selectionEnd = clampedEnd),
            forceBoundary = true,
        )
        hasUncommittedTypingSnapshot = false
        emitSelectionAndHistoryIfChanged()
        return true
    }

    fun toggleBold() {
        toggleInlineStyle(tag = "b", spanClass = BoldMarkSpan::class.java) { BoldMarkSpan() }
    }

    fun toggleItalic() {
        toggleInlineStyle(tag = "i", spanClass = ItalicMarkSpan::class.java) { ItalicMarkSpan() }
    }

    fun toggleUnderline() {
        toggleInlineStyle(tag = "u", spanClass = UnderlineMarkSpan::class.java) { UnderlineMarkSpan() }
    }

    fun toggleStrike() {
        toggleInlineStyle(tag = "s", spanClass = StrikethroughInkSpan::class.java) {
            StrikethroughInkSpan(StrikethroughInkSpan.withStrikeAlpha(styleColors.foreground))
        }
    }

    fun toggleInlineCode() {
        toggleInlineStyle(tag = "code", spanClass = InlineCodeSpan::class.java) {
            InlineCodeSpan(bgColor = styleColors.codeBackground)
        }
    }

    fun toggleHighlight(hue: HighlightHue) {
        val currentHue = currentStyleState().activeHighlightHue
        if (currentHue == hue) {
            clearHighlightAtSelection()
        } else {
            applyHighlight(hue)
        }
    }

    fun applyHighlight(hue: HighlightHue) {
        setHighlightAtSelection(hue)
    }

    fun setBlockStyle(kind: String) {
        val ed = editableText ?: return
        commitPendingTypingSnapshotIfNeeded(forceBoundary = false)

        val selStart = minOf(selectionStart, selectionEnd).coerceIn(0, ed.length)
        val selEnd = maxOf(selectionStart, selectionEnd).coerceIn(0, ed.length)
        val ranges = collectLineRanges(ed, selStart, selEnd)

        withProgrammaticChange {
            for ((lStart, lEnd) in ranges) {
                clearBlockSpansOnLine(ed, lStart, lEnd)
                when (kind) {
                    "h1", "h2", "h3", "h4", "h5", "h6" -> {
                        val level = kind[1] - '0'
                        ed.setSpan(HeadingSpan(level), lStart, lEnd, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
                    }
                    "blockquote" -> {
                        ed.setSpan(
                            QuoteSpan(
                                barColor = styleColors.limeTint,
                                textColor = styleColors.mutedForeground,
                                density = styleColors.density,
                            ),
                            lStart,
                            lEnd,
                            Spanned.SPAN_INCLUSIVE_INCLUSIVE,
                        )
                        ed.pulseForceRedraw(lStart, lEnd)
                    }
                    "codeblock" -> {
                        ed.setSpan(
                            CodeBlockSpan(bgColor = styleColors.codeBackground, density = styleColors.density),
                            lStart,
                            lEnd,
                            Spanned.SPAN_INCLUSIVE_INCLUSIVE,
                        )
                        ed.setSpan(CodeBlockMonoSpan(), lStart, lEnd, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
                    }
                    "p" -> {
                        ed.pulseForceRedraw(lStart, lEnd)
                    }
                }
            }
            refreshListRegion(ed, selStart, selEnd)
            refreshPresentationSpans()
        }

        recordUndoBoundaryNow()
        markContentDirty()
        emitSelectionAndHistoryIfChanged()
    }

    fun toggleList(kind: String) {
        val normalizedKind = when (kind) {
            "bullet", "ul" -> "ul"
            "numbered", "ol" -> "ol"
            "dash" -> "dash"
            "checkbox" -> "checkbox"
            else -> return
        }

        val ed = editableText ?: return
        commitPendingTypingSnapshotIfNeeded(forceBoundary = false)

        val selStart = minOf(selectionStart, selectionEnd).coerceIn(0, ed.length)
        val selEnd = maxOf(selectionStart, selectionEnd).coerceIn(0, ed.length)
        val ranges = collectLineRanges(ed, selStart, selEnd)

        val allAlreadyTargetKind = ranges.all { (lStart, lEnd) ->
            findListSpanForLine(ed, lStart, lEnd)?.kind == normalizedKind
        }

        withProgrammaticChange {
            for ((lStart, lEnd) in ranges) {
                val existingList = findListSpanForLine(ed, lStart, lEnd)
                val preservedLevel = existingList?.level ?: 0
                clearBlockSpansOnLine(ed, lStart, lEnd)

                if (!allAlreadyTargetKind) {
                    val newSpan = createListSpan(
                        kind = normalizedKind,
                        level = preservedLevel,
                        checked = false,
                        number = 1,
                    )
                    ed.setSpan(newSpan, lStart, lEnd, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
                }
                ed.pulseForceRedraw(lStart, lEnd)
            }
            refreshListRegion(ed, selStart, selEnd)
            refreshPresentationSpans()
        }

        recordUndoBoundaryNow()
        markContentDirty()
        emitSelectionAndHistoryIfChanged()
    }

    fun indentList() {
        indentOrOutdentSelection(delta = 1)
    }

    fun outdentList() {
        indentOrOutdentSelection(delta = -1)
    }

    fun indentOrOutdentLineAt(lineStart: Int, delta: Int): Boolean {
        val ed = editableText ?: return false
        val lStart = SpannableHtmlBridge.findParagraphStart(ed, lineStart.coerceIn(0, ed.length))
        val lEnd = SpannableHtmlBridge.findParagraphEnd(ed, lStart)
        val existing = findListSpanForLine(ed, lStart, lEnd) ?: return false
        val nextLevel = (existing.level + delta).coerceIn(0, MAX_LIST_INDENT_LEVEL)
        if (nextLevel == existing.level) return false

        commitPendingTypingSnapshotIfNeeded(forceBoundary = false)
        lastUserInputUptimeMs = SystemClock.uptimeMillis()
        withProgrammaticChange {
            ed.removeSpan(existing)
            val replacement = createListSpan(
                kind = existing.kind,
                level = nextLevel,
                checked = (existing as? CheckboxListSpan)?.checked == true,
                number = (existing as? NumberedListSpan)?.number ?: 1,
            )
            ed.setSpan(replacement, lStart, lEnd, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            refreshListRegion(ed, lStart, lEnd)
            ed.pulseForceRedraw(lStart, lEnd)
            refreshPresentationSpans()
        }
        recordUndoBoundaryNow()
        markContentDirty()
        emitSelectionAndHistoryIfChanged()
        return true
    }

    /**
     * Switches block layout on a non-list line along [BLOCK_LAYOUT_SWIPE_LADDER]
     * (`h1` -> `h2` -> `h3` -> `p` -> `blockquote` on swipe right; reverse on swipe left).
     * Leaves list items and code blocks untouched.
     */
    fun switchBlockLayoutAt(lineStart: Int, delta: Int): Boolean {
        val ed = editableText ?: return false
        val lStart = SpannableHtmlBridge.findParagraphStart(ed, lineStart.coerceIn(0, ed.length))
        val lEnd = SpannableHtmlBridge.findParagraphEnd(ed, lStart)
        if (findListSpanForLine(ed, lStart, lEnd) != null) return false

        val currentKind = detectBlockKindForLine(ed, lStart, lEnd)
        if (currentKind == "codeblock") return false
        val normalizedKind = when (currentKind) {
            "h4", "h5", "h6" -> "h3"
            else -> currentKind
        }
        val currentIdx = BLOCK_LAYOUT_SWIPE_LADDER.indexOf(normalizedKind)
        if (currentIdx < 0) return false
        val nextIdx = (currentIdx + delta).coerceIn(0, BLOCK_LAYOUT_SWIPE_LADDER.lastIndex)
        if (nextIdx == currentIdx) return false
        val targetKind = BLOCK_LAYOUT_SWIPE_LADDER[nextIdx]

        commitPendingTypingSnapshotIfNeeded(forceBoundary = false)
        lastUserInputUptimeMs = SystemClock.uptimeMillis()
        withProgrammaticChange {
            clearBlockSpansOnLine(ed, lStart, lEnd)
            when (targetKind) {
                "h1", "h2", "h3" -> {
                    val level = targetKind[1] - '0'
                    ed.setSpan(HeadingSpan(level), lStart, lEnd, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
                }
                "blockquote" -> {
                    ed.setSpan(
                        QuoteSpan(
                            barColor = styleColors.limeTint,
                            textColor = styleColors.mutedForeground,
                            density = styleColors.density,
                        ),
                        lStart,
                        lEnd,
                        Spanned.SPAN_INCLUSIVE_INCLUSIVE,
                    )
                    ed.pulseForceRedraw(lStart, lEnd)
                }
                "p" -> {
                    ed.pulseForceRedraw(lStart, lEnd)
                }
            }
            refreshListRegion(ed, lStart, lEnd)
            refreshPresentationSpans()
        }
        recordUndoBoundaryNow()
        markContentDirty()
        emitSelectionAndHistoryIfChanged()
        return true
    }

    /**
     * Handles a horizontal swipe (`delta = +1` right, `-1` left) on the paragraph at [lineStart]:
     * indents/outdents list items, or cycles block layout on non-bullet lines.
     */
    fun swipeLineAt(lineStart: Int, delta: Int): Boolean {
        val ed = editableText ?: return false
        val lStart = SpannableHtmlBridge.findParagraphStart(ed, lineStart.coerceIn(0, ed.length))
        val lEnd = SpannableHtmlBridge.findParagraphEnd(ed, lStart)
        return if (findListSpanForLine(ed, lStart, lEnd) != null) {
            indentOrOutdentLineAt(lStart, delta)
        } else {
            switchBlockLayoutAt(lStart, delta)
        }
    }

    internal fun detectBlockKindForLine(spanned: Spanned, lStart: Int, lEnd: Int): String {
        val candidates = spanned.getSpans(lStart, lEnd, Any::class.java)
        for (span in candidates) {
            val sStart = spanned.getSpanStart(span)
            val sEnd = spanned.getSpanEnd(span)
            if (!SpannableHtmlBridge.paragraphSpanCoversLine(sStart, sEnd, lStart, lEnd)) continue
            when (span) {
                is HeadingSpan -> return "h${span.level}"
                is QuoteSpan -> return "blockquote"
                is CodeBlockSpan -> return "codeblock"
            }
        }
        return "p"
    }

    fun undo() {
        commitPendingTypingSnapshotIfNeeded(forceBoundary = false)
        val revertRule = freshRule != null && undoStack.current() === freshRule
        val target = undoStack.undo() ?: return
        val literalStart = if (revertRule) freshRule!!.selectionEnd - 2 else -1
        freshRule = null
        applySnapshot(target)
        literalRuleStart = literalStart
    }

    fun redo() {
        if (hasUncommittedTypingSnapshot) return
        val target = undoStack.redo() ?: return
        applySnapshot(target)
    }

    fun setFindMatches(matches: List<FindMatch>, activeIndex: Int) {
        if (findMatches == matches && activeFindMatchIndex == activeIndex) return
        findMatches = matches
        activeFindMatchIndex = activeIndex
        invalidate()
    }

    fun clearFindMatches() {
        if (findMatches.isEmpty() && activeFindMatchIndex == -1) return
        findMatches = emptyList()
        activeFindMatchIndex = -1
        invalidate()
    }

    /**
     * Smooth-scrolls the hosting [NotesScrollContainer] / [NestedScrollView] (or self)
     * to vertically center [match] inside the safe viewport inset height WITHOUT stealing focus.
     */
    fun scrollToFindMatch(match: FindMatch, onlyIfHidden: Boolean = false) {
        val l = layout ?: return
        val ed = text ?: return
        if (ed.isEmpty() || l.lineCount <= 0) return

        val offset = match.start.coerceIn(0, ed.length)
        val line = l.getLineForOffset(offset)
        val matchCenterInEditText = totalPaddingTop + (l.getLineTop(line) + l.getLineBottom(line)) / 2

        val parentScroll = findParentScrollView()
        if (parentScroll != null) {
            val viewportHeight = parentScroll.height
            if (viewportHeight <= 0) return

            var offsetInScroll = 0
            var cursorView: View? = this
            while (cursorView != null && cursorView !== parentScroll) {
                offsetInScroll += cursorView.top
                cursorView = cursorView.parent as? View
            }

            val topInset: Int
            val bottomInset: Int
            if (parentScroll is NotesScrollContainer) {
                topInset = parentScroll.topTrackInsetPx
                bottomInset = parentScroll.bottomTrackInsetPx
            } else {
                topInset = parentScroll.paddingTop
                bottomInset = parentScroll.paddingBottom
            }
            if (onlyIfHidden) {
                val y = offsetInScroll + totalPaddingTop - parentScroll.scrollY
                if (y + l.getLineTop(line) >= topInset && y + l.getLineBottom(line) <= viewportHeight - bottomInset) return
            }
            val safeHeight = (viewportHeight - topInset - bottomInset).coerceAtLeast(1)
            val safeCenterOffset = topInset + safeHeight / 2
            val childHeight = parentScroll.getChildAt(0)?.height ?: height
            val maxScrollY = (childHeight - viewportHeight).coerceAtLeast(0)
            val targetScrollY = (offsetInScroll + matchCenterInEditText - safeCenterOffset)
                .coerceIn(0, maxScrollY)

            if (reduceMotion) {
                parentScroll.scrollTo(parentScroll.scrollX, targetScrollY)
            } else {
                parentScroll.smoothScrollTo(parentScroll.scrollX, targetScrollY)
            }
        } else {
            val viewportHeight = height
            if (viewportHeight <= 0) return
            val safeHeight = (viewportHeight - paddingTop - paddingBottom).coerceAtLeast(1)
            val safeCenterOffset = paddingTop + safeHeight / 2
            val contentHeight = totalPaddingTop + l.height + totalPaddingBottom
            val maxScrollY = (contentHeight - viewportHeight).coerceAtLeast(0)
            val targetScrollY = (matchCenterInEditText - safeCenterOffset).coerceIn(0, maxScrollY)
            scrollTo(scrollX, targetScrollY)
        }
    }

    fun plainText(): String = text?.toString().orEmpty()

    /**
     * Replaces the document body with [newHtml] (e.g. from Find & Replace), preserving vertical
     * scroll and recording a single forced undo boundary so Replace / Replace All is cleanly
     * undoable in one step.
     */
    fun replaceDocumentHtml(newHtml: String) {
        commitPendingTypingSnapshotIfNeeded(forceBoundary = false)

        val directLines = HtmlCodec.readLines(newHtml)
        val lines = (
            directLines
                ?: NoteDocument.fromHtml(newHtml).segments
                    .filterIsInstance<TextBlockSegment>()
                    .flatMap { it.lines }
            ).ifEmpty { listOf(DocLine(kind = "h1")) }

        val ed = editableText
        if (ed != null && sameLines(SpannableHtmlBridge.toDocLines(ed), lines)) {
            return
        }

        cancelCheckboxAnimators()
        removeCallbacks(idleUndoSnapshotRunnable)
        clearPendingInlineOverrides()

        val savedScrollY = currentVerticalScrollY()
        val savedSelStart = selectionStart.coerceAtLeast(0)
        val savedSelEnd = selectionEnd.coerceAtLeast(0)
        val built = SpannableHtmlBridge.buildSpannable(lines, styleColors, blockSpacingEnabled)
        var clampedStart = 0
        var clampedEnd = 0

        withProgrammaticChange {
            setDocumentText(built)
            val newLen = editableText.length
            clampedStart = savedSelStart.coerceIn(0, newLen)
            clampedEnd = savedSelEnd.coerceIn(0, newLen)
            setSelection(clampedStart, clampedEnd)
            restoreVerticalScrollY(savedScrollY, suppressPreDrawJump = true)
        }

        val canonicalNewHtml = HtmlCodec.writeLines(lines)
        undoStack.record(
            EditorSnapshot(
                html = canonicalNewHtml,
                selectionStart = clampedStart,
                selectionEnd = clampedEnd,
            ),
            forceBoundary = true,
        )
        hasUncommittedTypingSnapshot = false
        markContentDirty()
        emitSelectionAndHistoryIfChanged()
    }

    fun exportUndoHistoryJson(): String = captureUndoHistory().encode()

    internal fun captureUndoHistory(): UndoRedoStack.Export {
        commitPendingTypingSnapshotIfNeeded(forceBoundary = false)
        emitSelectionAndHistoryIfChanged()
        return undoStack.capture()
    }

    fun restoreUndoHistoryJson(json: String) {
        commitPendingTypingSnapshotIfNeeded(forceBoundary = false)
        val ed = editableText
        val currentHtml = if (ed != null) {
            SpannableHtmlBridge.toHtml(ed)
        } else {
            undoStack.current()?.html ?: HtmlCodec.toEnrichedHtml("")
        }
        if (undoStack.restoreFrom(json, currentHtml)) {
            emitSelectionAndHistoryIfChanged(force = true)
        }
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        if (!initialized || isApplyingProgrammaticChange) return
        suppressBringIntoView = false
        if (selStart != pendingInlineToggleAnchor || selStart != selEnd) {
            clearPendingInlineOverrides()
        }
        emitSelectionAndHistoryIfChanged()
    }

    private fun tryDeleteAtKey(key: Int): Boolean = when (key) {
        KeyEvent.KEYCODE_DEL -> tryDeleteAtCursor(1, 0)
        KeyEvent.KEYCODE_FORWARD_DEL -> tryDeleteAtCursor(0, 1)
        else -> false
    }

    private fun tryDeleteAtCursor(before: Int, after: Int): Boolean {
        val backspace = before == 1 && after == 0
        if (!backspace && !(before == 0 && after == 1)) return false
        val pos = selectionStart
        if (pos < 0 || pos != selectionEnd) return false
        val ed = editableText
        val offset = pos - before
        if (offset in 0 until ed.length && android.view.inputmethod.BaseInputConnection.getComposingSpanStart(ed) < 0) {
            for (ink in ed.getSpans(offset, offset + 1, LinkInk::class.java)) {
                val start = ed.getSpanStart(ink)
                val end = ed.getSpanEnd(ink)
                if (pos != (if (backspace) end else start)) continue
                // The visible preview is one object, even when its label is a long URL.
                recordUndoBoundaryNow()
                ed.delete(start, end)
                recordUndoBoundaryNow()
                emitSelectionAndHistoryIfChanged()
                return true
            }
        }
        return backspace && tryRemoveListMarker()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (tryDeleteAtKey(keyCode)) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun rememberSelectionForUndo() {
        commitPendingTypingSnapshotIfNeeded(forceBoundary = false)
        undoStack.current()?.let {
            undoStack.record(it.copy(
                selectionStart = selectionStart.coerceAtLeast(0),
                selectionEnd = selectionEnd.coerceAtLeast(0),
            ), forceBoundary = true)
        }
    }

    /** Prepare dictated plain text using the same paragraph rules as paste, without the clipboard. */
    internal fun insertDictation(start: Int, end: Int, words: String) {
        require(start in 0..end && end <= length() && words.isNotBlank())
        setSelection(start, end)
        rememberSelectionForUndo()
        val text = editableText
        val prefix = if (start > 0 && text[start - 1].isLetterOrDigit() && words.first().isLetterOrDigit()) " " else ""
        val suffix = if (end < text.length && text[end].isLetterOrDigit() && words.last().isLetterOrDigit()) " " else ""
        val insert = prefix + words + suffix
        pasting = true
        try {
            text.replace(start, end, insert)
            setSelection((start + insert.length).coerceAtMost(text.length))
        } finally {
            pasting = false
            commitPendingTypingSnapshotIfNeeded(forceBoundary = true)
        }
    }

    override fun onTextContextMenuItem(id: Int): Boolean {
        if (id == android.R.id.copy || id == android.R.id.cut) {
            val from = minOf(selectionStart, selectionEnd).coerceAtLeast(0)
            val to = maxOf(selectionStart, selectionEnd)
            if (from < to && PictureClip.has(editableText, from, to)) {
                copyWithPictures(from, to, cut = id == android.R.id.cut)
                return true
            }
        }
        if (id != android.R.id.paste && id != android.R.id.pasteAsPlainText) {
            return super.onTextContextMenuItem(id)
        }
        rememberSelectionForUndo()
        pasting = true
        return try {
            super.onTextContextMenuItem(id)
        } finally {
            pasting = false
            commitPendingTypingSnapshotIfNeeded(forceBoundary = true)
        }
    }

    private fun copyWithPictures(from: Int, to: Int, cut: Boolean) {
        val clip = PictureClip.write(SpannableString(editableText.subSequence(from, to)), context.getString(R.string.picture))
        // Android refuses a copy that is too large, and then nothing may be cut.
        if (runCatching { context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip) }.isFailure) return
        if (!cut) return setSelection(to)
        rememberSelectionForUndo()
        editableText.delete(from, to)
        commitPendingTypingSnapshotIfNeeded(forceBoundary = true)
    }

    private var dragged: CharSequence? = null

    override fun onDragEvent(event: DragEvent): Boolean {
        // Android carries dragged text without its pictures, and then deletes where it came from.
        if (event.action == DragEvent.ACTION_DRAG_STARTED) {
            dragged = if (hasSelection()) SpannableString(editableText.subSequence(selectionStart, selectionEnd)) else null
        }
        return super.onDragEvent(event).also { if (event.action == DragEvent.ACTION_DRAG_ENDED) dragged = null }
    }

    /** What is left is put in by Android as always. */
    private fun receive(content: ContentInfoCompat): ContentInfoCompat? {
        val clip = content.clip
        val words = (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).text }
        val ours = dragged?.takeIf { text ->
            content.source == ContentInfoCompat.SOURCE_DRAG_AND_DROP && text is Spanned && PictureClip.has(text) &&
                words.singleOrNull()?.toString() == text.toString()
        } ?: PictureClip.read(clip)
        if (ours != null) {
            insertWithPictures(ours)
            return null
        }
        // Copied text often brings a picture of itself along.
        if (words.any { it.isNotBlank() } || (0 until clip.itemCount).any { clip.getItemAt(it).htmlText != null }) return content
        val pictures = (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
        val take = onPicturesReceived ?: return content
        if (pictures.isEmpty() || !clip.description.hasMimeType("image/*")) return content
        take(pictures, content)
        return null
    }

    private fun insertWithPictures(text: CharSequence) {
        val from = minOf(selectionStart, selectionEnd).coerceAtLeast(0)
        val to = maxOf(selectionStart, selectionEnd).coerceAtLeast(0)
        val already = pasting
        if (!already) rememberSelectionForUndo()
        pasting = true
        try {
            editableText.replace(from, to, text)
            withProgrammaticChange { refreshPresentationSpans() }
            setSelection((from + text.length).coerceAtMost(length()))
        } finally {
            pasting = already
        }
        if (!already) commitPendingTypingSnapshotIfNeeded(forceBoundary = true)
    }

    private inline fun replaceSelectionFromKeyboard(action: () -> Boolean): Boolean {
        if (selectionStart == selectionEnd || replacingSelection) return action()
        // BaseInputConnection moves the caret before it replaces the range.
        rememberSelectionForUndo()
        replacingSelection = true
        return try {
            action()
        } finally {
            replacingSelection = false
        }
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        val base = super.onCreateInputConnection(outAttrs) ?: return null
        return object : InputConnectionWrapper(base, true) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean =
                replaceSelectionFromKeyboard { super.commitText(text, newCursorPosition) }

            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean =
                replaceSelectionFromKeyboard { super.setComposingText(text, newCursorPosition) }

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                if (tryDeleteAtCursor(beforeLength, afterLength)) {
                    return true
                }
                return super.deleteSurroundingText(beforeLength, afterLength)
            }

            override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean {
                if (tryDeleteAtCursor(beforeLength, afterLength)) return true
                return super.deleteSurroundingTextInCodePoints(beforeLength, afterLength)
            }

            override fun sendKeyEvent(event: KeyEvent): Boolean {
                if (
                    event.action == KeyEvent.ACTION_DOWN &&
                    tryDeleteAtKey(event.keyCode)
                ) {
                    return true
                }
                return super.sendKeyEvent(event)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                removeCallbacks(showLinkOptions)
                secondTap = pendingTap != null &&
                    hypot(event.x - tapX, event.y - tapY) <= ViewConfiguration.get(context).scaledDoubleTapSlop
                val previous = pendingTap
                pendingTap = null
                swipeLink = null
                suppressBringIntoView = false
                touchDownX = event.x
                touchDownY = event.y
                touchDownRawX = event.rawX
                touchDownTime = event.eventTime
                wasFocusedOnTouchDown = isFocused
                wasSelectingOnTouchDown = hasSelection()
                horizontalSwipeClaimed = false
                touchDownLineStart = resolveLineStartAtTouch(event.x, event.y)

                val hitCheckbox = findCheckboxAtTouch(event.x, event.y)
                if (hitCheckbox != null) {
                    downOnCheckboxSpan = hitCheckbox.first
                    downCheckboxLine = hitCheckbox.second
                    downOnLink = null
                    downOnLinkConsumedDown = false
                    // Consume ACTION_DOWN without calling super so an unfocused tap never opens the IME!
                    return true
                }
                downOnCheckboxSpan = null
                downCheckboxLine = -1
                downOnPicture = null

                val primary = !event.isFromSource(InputDevice.SOURCE_MOUSE) ||
                    event.buttonState and MotionEvent.BUTTON_PRIMARY.inv() == 0
                val hitLink = if (primary && !hasSelection() && onLinkTapped != null) {
                    findLinkAtTouch(event.x, event.y)
                } else {
                    null
                }
                if (primary && hitLink == null && !hasSelection() && onPictureTapped != null) {
                    downOnPicture = pictureAt(event.x, event.y)
                }
                // A swipe over a picture shouldn't make it a heading.
                if (downOnPicture != null) touchDownLineStart = -1
                secondTap = secondTap && previous == hitLink
                swipeLink = hitLink
                downOnLink = hitLink
                if ((hitLink != null || downOnPicture != null) && !wasFocusedOnTouchDown) {
                    // Consume ACTION_DOWN in reading mode so tapping a link or picture doesn't pop up the keyboard.
                    downOnLinkConsumedDown = true
                    return true
                }
                downOnLinkConsumedDown = false
            }

            MotionEvent.ACTION_MOVE -> {
                val activeCheckbox = downOnCheckboxSpan
                if (activeCheckbox != null) {
                    val dist = hypot(event.x - touchDownX, event.y - touchDownY)
                    if (dist > touchSlop) {
                        downOnCheckboxSpan = null
                        downCheckboxLine = -1
                        // Hand off gesture to super (e.g. vertical scroll) if user dragged away.
                        val synthDown = MotionEvent.obtain(
                            touchDownTime,
                            touchDownTime,
                            MotionEvent.ACTION_DOWN,
                            touchDownX,
                            touchDownY,
                            0,
                        )
                        super.onTouchEvent(synthDown)
                        synthDown.recycle()
                    } else {
                        return true
                    }
                }
                if (downOnLink != null || downOnPicture != null) {
                    val dist = hypot(event.x - touchDownX, event.y - touchDownY)
                    if (dist > touchSlop) {
                        val handOff = downOnLinkConsumedDown
                        downOnLink = null
                        downOnPicture = null
                        downOnLinkConsumedDown = false
                        if (handOff) {
                            val synthDown = MotionEvent.obtain(
                                touchDownTime,
                                touchDownTime,
                                MotionEvent.ACTION_DOWN,
                                touchDownX,
                                touchDownY,
                                0,
                            )
                            super.onTouchEvent(synthDown)
                            synthDown.recycle()
                        }
                    } else if (downOnLinkConsumedDown) {
                        return true
                    }
                }
                if (!horizontalSwipeClaimed && !wasSelectingOnTouchDown && touchDownLineStart >= 0) {
                    val absDx = abs(event.x - touchDownX)
                    val absDy = abs(event.y - touchDownY)
                    val backEdgeMarginPx = 24f * styleColors.density
                    val screenWidth = resources.displayMetrics.widthPixels
                    val awayFromBackEdge = touchDownRawX >= backEdgeMarginPx &&
                        (screenWidth <= 0 || touchDownRawX <= screenWidth - backEdgeMarginPx)
                    if (awayFromBackEdge && absDx > touchSlop && absDx >= 2f * absDy) {
                        horizontalSwipeClaimed = true
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
            }

            MotionEvent.ACTION_UP -> {
                val activeCheckbox = downOnCheckboxSpan
                if (activeCheckbox != null) {
                    val dist = hypot(event.x - touchDownX, event.y - touchDownY)
                    val duration = event.eventTime - touchDownTime
                    downOnCheckboxSpan = null
                    val targetLine = downCheckboxLine
                    downCheckboxLine = -1

                    if (dist <= touchSlop && duration <= ViewConfiguration.getLongPressTimeout()) {
                        toggleCheckboxWithAnimation(activeCheckbox, targetLine)
                        return true
                    }
                }

                val activeLink = downOnLink
                val activePicture = downOnPicture
                downOnPicture = null
                val consumedLinkDown = downOnLinkConsumedDown
                downOnLink = null
                downOnLinkConsumedDown = false
                if (activeLink != null || activePicture != null) {
                    val dist = hypot(event.x - touchDownX, event.y - touchDownY)
                    val duration = event.eventTime - touchDownTime
                    if (dist <= touchSlop && duration <= ViewConfiguration.getLongPressTimeout()) {
                        if (!consumedLinkDown) {
                            val cancelEvent = MotionEvent.obtain(event).apply {
                                action = MotionEvent.ACTION_CANCEL
                            }
                            super.onTouchEvent(cancelEvent)
                            cancelEvent.recycle()
                        }
                        if (activeLink == null) {
                            activePicture?.let { onPictureTapped?.invoke(it) }
                        } else if (secondTap) {
                            openEditorLink(context, activeLink.url)
                        } else {
                            pendingTap = activeLink
                            tapX = touchDownX
                            tapY = touchDownY
                            postDelayed(showLinkOptions, ViewConfiguration.getDoubleTapTimeout().toLong())
                        }
                        return true
                    }
                }

                // Horizontal line swipe: indent/outdent list items or switch block layout on non-bullets
                val dx = event.x - touchDownX
                val dy = event.y - touchDownY
                val absDx = abs(dx)
                val absDy = abs(dy)
                val duration = event.eventTime - touchDownTime
                val density = styleColors.density
                val minSwipePx = 48f * density
                val backEdgeMarginPx = 24f * density
                val screenWidth = resources.displayMetrics.widthPixels
                val awayFromSystemBackEdge = touchDownRawX >= backEdgeMarginPx &&
                    (screenWidth <= 0 || touchDownRawX <= screenWidth - backEdgeMarginPx)
                val hadSelectionAtDown = wasSelectingOnTouchDown
                horizontalSwipeClaimed = false

                if (
                    !hadSelectionAtDown &&
                    touchDownLineStart >= 0 &&
                    awayFromSystemBackEdge &&
                    duration in 0..500 &&
                    absDx >= minSwipePx &&
                    absDx >= 2f * absDy
                ) {
                    val cancelEvent = MotionEvent.obtain(event).apply {
                        action = MotionEvent.ACTION_CANCEL
                    }
                    super.onTouchEvent(cancelEvent)
                    cancelEvent.recycle()
                    if (!wasFocusedOnTouchDown && isFocused) {
                        clearFocus()
                    }

                    val delta = if (dx > 0f) 1 else -1
                    val link = swipeLink
                    val end = SpannableHtmlBridge.findParagraphEnd(editableText, touchDownLineStart)
                    val useLink = link != null && findListSpanForLine(editableText, touchDownLineStart, end) == null
                    val changed = if (useLink) cycleLink(checkNotNull(link), -delta) != null
                        else swipeLineAt(touchDownLineStart, delta)
                    if (changed) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                    return true
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                downOnCheckboxSpan = null
                downCheckboxLine = -1
                downOnLink = null
                downOnPicture = null
                downOnLinkConsumedDown = false
                horizontalSwipeClaimed = false
            }
        }

        return super.onTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(showLinkOptions)
        pendingTap = null
        removeCallbacks(trailingDirtyRunnable)
        removeCallbacks(idleUndoSnapshotRunnable)
        cancelCheckboxAnimators()
        super.onDetachedFromWindow()
    }

    private fun toggleCheckboxWithAnimation(span: CheckboxListSpan, layoutLine: Int) {
        commitPendingTypingSnapshotIfNeeded(forceBoundary = false)
        lastUserInputUptimeMs = SystemClock.uptimeMillis()

        val nextChecked = !span.checked
        span.checked = nextChecked
        (editableText as? DocumentEditable)?.spanChanged(span)
        // DynamicLayout caches rendered paragraphs. Invalidating the view alone leaves
        // the old display list in place until the next keystroke.
        fun repaint() {
            val start = editableText.getSpanStart(span)
            if (start >= 0) editableText.pulseForceRedraw(start, editableText.getSpanEnd(span))
            invalidateLayoutLine(layoutLine)
        }
        val targetProgress = if (nextChecked) 1f else 0f

        activeAnimators.remove(span)?.cancel()
        if (reduceMotion) {
            span.animProgress = targetProgress
            repaint()
        } else {
            val animator = ValueAnimator.ofFloat(span.animProgress, targetProgress).apply {
                duration = 180L
                addUpdateListener { anim ->
                    span.animProgress = anim.animatedValue as Float
                    repaint()
                }
            }
            activeAnimators[span] = animator
            animator.start()
        }

        recordUndoBoundaryNow()
        markContentDirty()
        emitSelectionAndHistoryIfChanged()
    }

    private fun invalidateLayoutLine(@Suppress("UNUSED_PARAMETER") line: Int) {
        invalidate()
    }

    private fun findCheckboxAtTouch(touchX: Float, touchY: Float): Pair<CheckboxListSpan, Int>? {
        val l = layout ?: return null
        val ed = editableText ?: return null
        val lx = touchX - totalPaddingLeft + scrollX
        val ly = (touchY - totalPaddingTop + scrollY).toInt()
        if (ly < 0 || ly > l.height) return null

        val line = l.getLineForVertical(ly)
        val lineTop = l.getLineTop(line)
        val lineBottom = l.getLineBottom(line)
        val lineStartOffset = l.getLineStart(line)
        val paraStart = SpannableHtmlBridge.findParagraphStart(ed, lineStartOffset)
        if (l.getLineForOffset(paraStart) != line) return null
        val paraEnd = SpannableHtmlBridge.findParagraphEnd(ed, paraStart)

        val checkbox = findListSpanForLine(ed, paraStart, paraEnd) as? CheckboxListSpan ?: return null
        return if (checkbox.hitTestCheckbox(if (l.getParagraphDirection(line) < 0) l.width - lx else lx, lineTop, lineBottom, styleColors.density)) {
            checkbox to line
        } else {
            null
        }
    }

    private fun findLinkAtTouch(touchX: Float, touchY: Float): TappedLink? {
        val l = layout ?: return null
        val ed = editableText ?: return null
        val lx = touchX - totalPaddingLeft + scrollX
        val ly = (touchY - totalPaddingTop + scrollY).toInt()
        if (ly < 0 || ly > l.height) return null

        val line = l.getLineForVertical(ly)
        // Guard against tapping empty whitespace past the end of a line that ends with a link.
        if (lx < l.getLineLeft(line) || lx > l.getLineRight(line)) return null

        val lineStart = l.getLineStart(line)
        val lineEnd = l.getLineVisibleEnd(line)
        if (lineStart >= lineEnd) return null

        val rawOffset = l.getOffsetForHorizontal(line, lx)
        val candidates = intArrayOf(rawOffset, rawOffset - 1)
        for (idx in candidates) {
            if (idx < lineStart || idx >= lineEnd || idx >= ed.length) continue
            val hit = findLinkAtOffset(ed, idx)
            if (hit != null) return hit
        }
        return null
    }

    internal fun findLinkAtOffset(ed: Editable, offset: Int): TappedLink? {
        if (offset < 0 || offset >= ed.length) return null
        val spans = ed.getSpans(offset, offset + 1, LinkMarkSpan::class.java)
        for (span in spans) {
            val s = ed.getSpanStart(span)
            val e = ed.getSpanEnd(span)
            if (s in 0..offset && offset < e) {
                return TappedLink(
                    segmentId = editorSegmentId,
                    start = s,
                    end = e,
                    text = ed.subSequence(s, e).toString(),
                    url = span.url,
                    isExplicitSpan = true,
                    layout = span.layout,
                )
            }
        }

        val paraStart = SpannableHtmlBridge.findParagraphStart(ed, offset)
        val paraEnd = SpannableHtmlBridge.findParagraphEnd(ed, paraStart)
        if (paraStart >= paraEnd) return null
        val plain = EditorLinkUtils.findPlainUrlAtOffset(
            ed.subSequence(paraStart, paraEnd),
            offset - paraStart,
        ) ?: return null
        val absStart = paraStart + plain.first.first
        val absEnd = paraStart + plain.first.last + 1
        return TappedLink(
            segmentId = editorSegmentId,
            start = absStart,
            end = absEnd,
            text = ed.subSequence(absStart, absEnd).toString(),
            url = plain.second,
            isExplicitSpan = false,
        )
    }

    /** The width cards, rules and code panels were last fitted to. */
    private var presentationWidth = 0

    // Fit cards before measuring. Doing it once the size is known adds their height too
    // late: Android drops a layout request made during layout, leaving the editor short.
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY) {
            fitPresentation(MeasureSpec.getSize(widthMeasureSpec))
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fitPresentation(w)
    }

    private fun fitPresentation(w: Int) {
        if (!initialized || w <= 0 || w == presentationWidth) return
        presentationWidth = w
        refreshPresentationSpans()
    }

    private fun refreshPresentationSpans() {
        val ed = editableText
        val contentWidth = presentationWidth - totalPaddingLeft - totalPaddingRight
        for (rule in ed.getSpans(0, ed.length, RuleInk::class.java)) {
            rule.textWidth = contentWidth
        }
        for (span in ed.getSpans(0, ed.length, LinkMarkSpan::class.java)) renderLink(span)
        for (span in ed.getSpans(0, ed.length, AtomUnitSpan::class.java)) renderPicture(span)
        offerPictures()
    }

    private fun renderPicture(span: AtomUnitSpan) {
        val image = span.image ?: return
        val ed = editableText
        val at = ed.getSpanStart(span)
        if (at < 0 || presentationWidth <= 0) return
        ed.getSpans(at, at + 1, PictureInk::class.java).forEach(ed::removeSpan)
        val available = presentationWidth - totalPaddingLeft - totalPaddingRight -
            ed.getSpans(at, at + 1, LeadingMarginSpan::class.java).sumOf { it.getLeadingMargin(true) }
        ed.setSpan(PictureInk(image, styleColors.density, available, context.getString(R.string.picture)),
            at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        ed.pulseForceRedraw(SpannableHtmlBridge.findParagraphStart(ed, at), SpannableHtmlBridge.findParagraphEnd(ed, at))
    }

    private var openPictureAction = View.NO_ID

    /** A screen reader taps the note, not a place in it, so it gets an action for the picture at the cursor. */
    private fun offerPictures() {
        val any = PictureClip.has(editableText)
        if (any == (openPictureAction != View.NO_ID)) return
        openPictureAction = if (any) {
            ViewCompat.addAccessibilityAction(this, context.getString(R.string.picture_open)) { _, _ -> openPictureAtCursor() }
        } else {
            ViewCompat.removeAccessibilityAction(this, openPictureAction)
            View.NO_ID
        }
    }

    private fun openPictureAtCursor(): Boolean {
        val ed = editableText
        val spot = selectionEnd.coerceAtLeast(0)
        val ink = ed.getSpans(0, ed.length, PictureInk::class.java)
            .filter { NotePictures.cached(it.image.id) != null }
            .minByOrNull { abs(ed.getSpanStart(it) - spot) } ?: return false
        onPictureTapped?.invoke(TappedPicture(editorSegmentId, ed.getSpanStart(ink), ink.image))
        return true
    }

    /** Remembers a place while slow work goes on and the text is edited. */
    private class Place(var last: Int)

    internal fun markPlace(): Any {
        // Opened but never touched: the end is likelier than the title.
        val at = if (!hasFocus() && selectionStart <= 0 && selectionEnd <= 0) length() else selectionEnd
        return Place(at).also { editableText.setSpan(it, at, at, Spanned.SPAN_POINT_POINT) }
    }

    internal fun takePlace(place: Any): Int {
        val at = editableText.getSpanStart(place)
        editableText.removeSpan(place)
        // Undo and changes from another device put in new text, without the mark.
        return if (at >= 0) at else (place as Place).last.coerceAtMost(length())
    }

    /** The end of the list, quote, heading or code around a place. Null in plain text. */
    private fun endOfBlock(ed: Editable, at: Int): Int? {
        fun kind(start: Int): String {
            val end = SpannableHtmlBridge.findParagraphEnd(ed, start)
            return if (findListSpanForLine(ed, start, end) != null) "list" else detectBlockKindForLine(ed, start, end)
        }
        val start = SpannableHtmlBridge.findParagraphStart(ed, at)
        val kind = kind(start)
        if (kind == "p") return null
        var end = SpannableHtmlBridge.findParagraphEnd(ed, start)
        if (kind[0] != 'h') while (end < ed.length && kind(end + 1) == kind) {
            end = SpannableHtmlBridge.findParagraphEnd(ed, end + 1)
        }
        return end
    }

    /** Each on a line of its own, as `ImageData linesIn` on iPad. */
    internal fun insertPictures(images: List<NoteImage>, place: Int) {
        if (images.isEmpty()) return
        val ed = editableText
        BaseInputConnection.removeComposingSpans(ed)
        rememberSelectionForUndo()
        clearPendingInlineOverrides()
        lastUserInputUptimeMs = SystemClock.uptimeMillis()
        var at = place.coerceIn(0, ed.length)
        val block = endOfBlock(ed, at)
        if (block != null) at = block
        var breakBefore = block != null || at > 0 && ed[at - 1] != '\n'
        var breakAfter = true
        if (at < ed.length && ed[at] == '\n') {
            // Go past a break that is there already. On an empty line, its own break is the one after.
            if (breakBefore) { at++; breakBefore = false } else breakAfter = false
        }
        val text = (if (breakBefore) "\n" else "") +
            images.joinToString("\n") { OBJECT_REPLACEMENT_CHAR.toString() } + (if (breakAfter) "\n" else "")
        val until = at + text.length

        // Styles grow over what is put in at their edge. The line before keeps its own, and so does the line after.
        class Kept(val span: Any, val start: Int, val end: Int, val flags: Int)
        val kept = ed.getSpans(at, at, Any::class.java).mapNotNull { span ->
            if (span !is DocumentStyle && span !is CodeBlockMonoSpan && span !is BlockSpacingSpan) return@mapNotNull null
            val from = ed.getSpanStart(span)
            val to = ed.getSpanEnd(span)
            when {
                from < at && to > at -> if (span is InlineMarkSpan) Kept(span, from, at, ed.getSpanFlags(span)) else null
                to == at && (from < at || breakBefore) -> Kept(span, from, at, ed.getSpanFlags(span))
                !breakAfter -> null
                else -> Kept(span, until, to + text.length, ed.getSpanFlags(span))
            }
        }
        val split = kept.filter { it.end == at && ed.getSpanEnd(it.span) > at }.mapNotNull { part ->
            cloneInlineSpan(part.span as InlineMarkSpan)?.let { Kept(it, until, ed.getSpanEnd(part.span) + text.length, part.flags) }
        }
        withProgrammaticChange {
            ed.insert(at, text)
            for (part in kept + split) ed.setSpan(part.span, part.start, part.end, part.flags)
            var spot = at + if (breakBefore) 1 else 0
            for (image in images) {
                ed.setSpan(AtomUnitSpan(imageTag(image)), spot, spot + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                spot += 2
            }
            refreshListRegion(ed, at, until)
            refreshPresentationSpans()
            if (!isFocused) requestFocus()
            setSelection((if (breakAfter) until else until + 1).coerceAtMost(ed.length))
        }
        picturesEdited()
        post { if (isAttachedToWindow) bringPointIntoView(selectionEnd) }
    }

    /** Gives the picture that was at or near [near] a description, or takes it out. */
    internal fun changePicture(near: Int, id: String, alt: String?) {
        val ed = editableText
        val atom = ed.getSpans(0, ed.length, AtomUnitSpan::class.java).filter { it.image?.id == id }
            .minByOrNull { abs(ed.getSpanStart(it) - near) } ?: return
        val at = ed.getSpanStart(atom)
        rememberSelectionForUndo()
        withProgrammaticChange {
            if (alt != null) {
                ed.removeSpan(atom)
                val next = AtomUnitSpan(imageTag(checkNotNull(atom.image).copy(alt = alt)))
                ed.setSpan(next, at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                renderPicture(next)
            } else {
                // Alone on its line, the line goes too.
                val alone = (at == 0 || ed[at - 1] == '\n') && at + 1 < ed.length && ed[at + 1] == '\n'
                ed.getSpans(at, at + 1, PictureInk::class.java).forEach(ed::removeSpan)
                ed.delete(at, at + if (alone) 2 else 1)
                refreshListRegion(ed, at, at)
                refreshPresentationSpans()
                setSelection(at.coerceAtMost(ed.length))
            }
        }
        picturesEdited()
    }

    private fun picturesEdited() {
        recordUndoBoundaryNow()
        markContentDirty()
        emitSelectionAndHistoryIfChanged()
    }

    /** Redraw every card for [url] after its preview or status changed. */
    internal fun refreshLinks(url: String) {
        val ed = editableText
        ed.getSpans(0, ed.length, LinkMarkSpan::class.java).filter { it.url == url }.forEach { renderLink(it) }
    }

    private fun renderLink(span: LinkMarkSpan, request: Boolean = false) {
        val ed = editableText
        val start = ed.getSpanStart(span)
        val end = ed.getSpanEnd(span)
        if (start < 0 || end <= start) return
        val paraStart = SpannableHtmlBridge.findParagraphStart(ed, start)
        val paraEnd = SpannableHtmlBridge.findParagraphEnd(ed, paraStart)
        ed.getSpans(start, end, LinkInk::class.java).forEach(ed::removeSpan)
        val label = ed.subSequence(start, end).toString()
        val preview = LinkPreviews.cached(span.url)
        val useLabel = label != span.url && label != span.url.removePrefix("https://") &&
            label != span.url.removePrefix("http://")
        val title = if (useLabel) label else preview?.title ?: span.url
        val style = span.layout
        if ((request || presentationWidth > 0) && (request || !LinkPreviews.broken(span.url)) && preview == null && style != LinkStyle.URL &&
            (!useLabel || style != LinkStyle.TITLE)) {
            val ref = previewOwner
            val url = span.url
            LinkPreviews.request(context, url, request && isAttachedToWindow, ref) { ref.get()?.refreshLinks(url) }
        }
        val display = if (style == LinkStyle.URL) span.url else title
        if ((style == LinkStyle.URL || style == LinkStyle.TITLE) && display == label) {
            ed.pulseForceRedraw(paraStart, paraEnd)
            return
        }
        val available = presentationWidth - totalPaddingLeft - totalPaddingRight -
            (ed.getSpans(start, end, LeadingMarginSpan::class.java).sumOf { it.getLeadingMargin(true) })
        if (available < 96 * styleColors.density) return
        // A wide card without a thumbnail would be an empty box; show the pill until
        // a real image is cached. The stored layout still round-trips and returns.
        val effective = if (style == LinkStyle.SQUARE && preview?.image == null) LinkStyle.PILL else style
        val broken = LinkPreviews.broken(span.url)
        val subtitle = when {
            effective != LinkStyle.PILL -> ""
            broken -> context.getString(R.string.link_preview_unavailable)
            !useLabel && preview != null && preview.title == null -> context.getString(R.string.link_no_title)
            else -> EditorLinkUtils.host(span.url)
        }
        val picture = when (effective) {
            LinkStyle.SQUARE -> preview?.image
            LinkStyle.PILL -> preview?.thumbnail ?: preview?.image
            else -> null
        }
        ed.setSpan(LinkInk(effective, display, EditorLinkUtils.host(span.url), picture,
            styleColors, available, subtitle, warn = broken && effective == LinkStyle.PILL),
            start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        // LineHeightSpan swaps alone can leave stale line metrics in DynamicLayout.
        ed.pulseForceRedraw(paraStart, paraEnd)
    }

    internal fun retryLinkPreview(url: String) {
        val ed = editableText ?: return
        if (ed.getSpans(0, ed.length, LinkMarkSpan::class.java).none { it.url == url }) return
        val ref = previewOwner
        LinkPreviews.retry(context, url, ref) { ref.get()?.refreshLinks(url) }
    }

    // Only callers that created a local undo boundary may change saved attributes.
    private fun completePreview(span: LinkMarkSpan) {
        val action = undoStack.current() ?: return
        val before = span.toMark().open
        val ed = editableText
        val start = ed.getSpanStart(span)
        if (start < 0) return
        val occurrence = ed.getSpans(0, start, LinkMarkSpan::class.java)
            .count { ed.getSpanStart(it) < start && it.toMark().open == before }
        val owner = java.lang.ref.WeakReference(this)
        val wasOpen = isAttachedToWindow
        LinkPreviews.request(context, span.url, wasOpen, owner) {
            val view = owner.get() ?: return@request
            // Left before the page answered: a closed note isn't written to.
            if (wasOpen && !view.isAttachedToWindow) return@request
            val text = view.editableText
            val from = text.getSpanStart(span)
            val to = text.getSpanEnd(span)
            if (from < 0 || to <= from) return@request
            val preview = LinkPreviews.cached(span.url) ?: return@request
            if (preview.upgrade) return@request
            val enriched = span.edited(preview = preview)
            val after = enriched.toMark().open
            if (before == after) return@request
            text.removeSpan(span)
            text.setSpan(enriched, from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            view.renderLink(enriched)
            view.undoStack.completeLink(action, before, after, occurrence)
            view.markContentDirty()
        }
    }

    internal fun cycleLink(target: TappedLink, delta: Int): TappedLink? {
        val ed = editableText
        if (target.start !in 0 until ed.length || target.end > ed.length) return null
        val hit = findLinkAtOffset(ed, target.start) ?: return null
        if (hit.url != target.url || hit.end != target.end || hit.start != target.start) return null
        commitPendingTypingSnapshotIfNeeded(forceBoundary = false)
        val existing = ed.getSpans(hit.start, hit.end, LinkMarkSpan::class.java).firstOrNull()
        val layout = hit.layout.cycle(delta)
        val span = (existing ?: LinkMarkSpan(hit.url, styleColors.linkColor)).styled(layout)
        if (existing != null) ed.removeSpan(existing)
        ed.setSpan(span, hit.start, hit.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        renderLink(span, request = true)
        linkPrefs.linkStyle = layout
        recordUndoBoundaryNow()
        completePreview(span)
        markContentDirty()
        emitSelectionAndHistoryIfChanged()
        return hit.copy(isExplicitSpan = true, layout = layout)
    }

    private fun autoLink(ed: Editable, space: Int): Boolean {
        if (space <= 0 || ed[space] != ' ') return false
        var start = space
        while (start > 0 && !ed[start-1].isWhitespace() && space - start < 2048) start--
        if (space - start !in 4..2047) return false
        if ((start until space).none { ed[it] == '.' || ed[it] == ':' }) return false
        if (ed.getSpans(start, space, Any::class.java).any {
                it is LinkMarkSpan || it is CodeBlockSpan || it is InlineCodeSpan
            }) return false
        val (raw, url) = EditorLinkUtils.typedUrl(ed.subSequence(start, space).toString()) ?: return false
        recordUndoBoundaryNow()
        val span = LinkMarkSpan(url, styleColors.linkColor).styled(linkPrefs.linkStyle)
        ed.setSpan(span, start, start + raw.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        renderLink(span, request = true)
        recordUndoBoundaryNow()
        completePreview(span)
        markContentDirty()
        emitSelectionAndHistoryIfChanged()
        return true
    }

    fun updateLink(start: Int, end: Int, newText: String, newUrl: String): Boolean {
        val ed = editableText ?: return false
        if (start < 0 || end < start || end > ed.length) return false
        val normalized = EditorLinkUtils.normalizeUrl(newUrl) ?: return false
        val display = newText.trim().ifEmpty { normalized }

        commitPendingTypingSnapshotIfNeeded(forceBoundary = false)
        lastUserInputUptimeMs = SystemClock.uptimeMillis()

        var added: LinkMarkSpan? = null
        withProgrammaticChange {
            val existing = ed.getSpans(start, end, LinkMarkSpan::class.java)
            for (span in existing) {
                ed.removeSpan(span)
            }
            ed.getSpans(start, end, LinkInk::class.java).forEach(ed::removeSpan)
            ed.replace(start, end, display)
            val old = existing.firstOrNull()
            val updated = old?.edited(normalized) ?: LinkMarkSpan(normalized, styleColors.linkColor)
            val layout = existing.firstOrNull()?.layout ?: linkPrefs.linkStyle
            val replacement = if (old != null || layout == LinkStyle.TITLE) updated else updated.styled(layout)
            if (old == null) added = replacement
            ed.setSpan(
                replacement,
                start,
                start + display.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
            renderLink(replacement, request = true)
            setSelection((start + display.length).coerceIn(0, ed.length))
        }

        recordUndoBoundaryNow()
        added?.let(::completePreview)
        markContentDirty()
        emitSelectionAndHistoryIfChanged()
        return true
    }

    fun removeLink(start: Int, end: Int): Boolean {
        val ed = editableText ?: return false
        if (start < 0 || end < start || end > ed.length) return false
        val existing = ed.getSpans(start, end, LinkMarkSpan::class.java)
        if (existing.isEmpty()) return false
        ed.getSpans(start, end, LinkInk::class.java).forEach(ed::removeSpan)

        commitPendingTypingSnapshotIfNeeded(forceBoundary = false)
        lastUserInputUptimeMs = SystemClock.uptimeMillis()

        withProgrammaticChange {
            for (span in existing) {
                ed.removeSpan(span)
            }
        }

        invalidate()
        recordUndoBoundaryNow()
        markContentDirty()
        emitSelectionAndHistoryIfChanged()
        return true
    }

    private fun resolveLineStartAtTouch(touchX: Float, touchY: Float): Int {
        val l = layout ?: return -1
        val ed = editableText ?: return -1
        val ly = (touchY - totalPaddingTop + scrollY).toInt().coerceIn(0, l.height.coerceAtLeast(0))
        val line = l.getLineForVertical(ly)
        return SpannableHtmlBridge.findParagraphStart(ed, l.getLineStart(line))
    }

    private fun tryRule(ed: Editable, after: Int, enterAt: Int): Boolean {
        if (after !in 1..ed.length) return false
        val last = ed[after - 1]
        if (last == '\n') {
            if (enterAt != after - 1) return false
        } else if (last !in "-_ " || (after < ed.length && ed[after] != '\n')) {
            literalRuleStart = -1
            return false
        }
        val immediate = last in "-_"
        val enter = if (immediate) after else after - 1
        if (immediate && (enter < 4 || enter > 4 && ed[enter - 5] != '\n')) return false
        if (enter < 3 || ed[enter - 1] !in "-_" || ed[enter - 2] != ed[enter - 1]) return false
        val from = SpannableHtmlBridge.findParagraphStart(ed, enter)
        if (from == literalRuleStart) {
            if (last == '\n') literalRuleStart = -1
            return false
        }
        if (immediate && enter - from != 4) return false
        if (enter - from < 3 || (from until enter).any { ed[it] != ed[from] }) return false
        if (ed.getSpans(from, enter, Any::class.java).any {
                it is ListLineSpan || it is CodeBlockSpan || it is QuoteSpan
            }) return false
        recordUndoBoundaryNow()
        clearPendingInlineOverrides()
        withProgrammaticChange {
            clearBlockSpansOnLine(ed, from, enter)
            ed.replace(from, after, OBJECT_REPLACEMENT_CHAR.toString() + "\n")
            ed.setSpan(AtomUnitSpan("<hr>"), from, from + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            ed.setSpan(RuleInk(styleColors.density, styleColors.mutedForeground, width - totalPaddingLeft - totalPaddingRight),
                from, from + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSelection(from + 2)
            refreshListRegion(ed, from, from + 2)
        }
        recordUndoBoundaryNow()
        freshRule = undoStack.current()
        markContentDirty()
        emitSelectionAndHistoryIfChanged()
        return true
    }

    private fun tryStartList(ed: Editable, start: Int, count: Int, replaced: Int): Boolean {
        val after = start + count
        if (count !in 1..6 || replaced >= count || after < 2 || ed[after - 1] != ' ') return false
        // Only inspect a short prefix. A space in a long paragraph stays constant time.
        var lineStart = after - 2
        while (lineStart > 0 && ed[lineStart - 1] != '\n') {
            if (after - lineStart >= 6) return false
            lineStart--
        }
        val prefix = ed.subSequence(lineStart, after - 1).toString()
        val kind = when (prefix) {
            "-" -> "dash"
            "*" -> "ul"
            else -> {
                val cp = prefix.codePointAt(0)
                if (cp !in 0x1F446..0x1F449 && cp != 0x261D && cp != 0x1FAF5) return false
                val suffix = prefix.substring(Character.charCount(cp)).removePrefix("\uFE0F")
                if (suffix.isNotEmpty() && (suffix.length != 2 || suffix.codePointAt(0) !in 0x1F3FB..0x1F3FF)) return false
                "ul"
            }
        }
        val width = after - lineStart
        val end = SpannableHtmlBridge.findParagraphEnd(ed, lineStart)
        if (ed.getSpans(lineStart, end, Any::class.java).any {
                it is ListLineSpan || it is CodeBlockSpan || it is QuoteSpan
            }) return false

        // Undo should restore the literal prefix, including its space.
        recordUndoBoundaryNow()
        clearPendingInlineOverrides()
        withProgrammaticChange {
            clearBlockSpansOnLine(ed, lineStart, end)
            ed.delete(lineStart, after)
            ed.setSpan(createListSpan(kind, 0, false, 1), lineStart, end - width, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            setSelection(lineStart)
            refreshListRegion(ed, lineStart, end - width)
            ed.pulseForceRedraw(lineStart, end - width)
        }
        recordUndoBoundaryNow()
        markContentDirty()
        emitSelectionAndHistoryIfChanged()
        return true
    }

    private fun handleSmartEnter(editable: Editable, nlPos: Int) {
        val prevLineStart = SpannableHtmlBridge.findParagraphStart(editable, nlPos)
        val nextLineStart = nlPos + 1
        val nextLineEnd = SpannableHtmlBridge.findParagraphEnd(editable, nextLineStart)

        // Split any inline mark spans so no inline mark crosses '\n'.
        val crossingInlines = editable.getSpans(prevLineStart, nextLineEnd, InlineMarkSpan::class.java)
        for (inlineSpan in crossingInlines) {
            val iStart = editable.getSpanStart(inlineSpan)
            val iEnd = editable.getSpanEnd(inlineSpan)
            if (iStart <= nlPos && iEnd > nlPos) {
                editable.removeSpan(inlineSpan)
                if (nlPos > iStart) {
                    editable.setSpan(inlineSpan, iStart, nlPos, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
                }
                if (iEnd > nextLineStart) {
                    cloneInlineSpan(inlineSpan)?.let { cloned ->
                        editable.setSpan(cloned, nextLineStart, iEnd, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
                    }
                }
            }
        }

        // Identify paragraph spans that belonged to the split line (expanded across nlPos..nextLineEnd).
        var splitListSpan: ListLineSpan? = null
        var splitHeadingSpan: HeadingSpan? = null
        var splitQuoteSpan: QuoteSpan? = null
        var splitCodeBlockSpan: CodeBlockSpan? = null
        var splitCodeMonoSpan: CodeBlockMonoSpan? = null
        var splitAlignSpan: ParagraphAlignSpan? = null

        val paraSpans = editable.getSpans(prevLineStart, nextLineEnd, Any::class.java)
        for (span in paraSpans) {
            val sStart = editable.getSpanStart(span)
            val sEnd = editable.getSpanEnd(span)
            if (sStart <= nlPos && sEnd >= nextLineEnd) {
                when (span) {
                    is ListLineSpan -> splitListSpan = span
                    is HeadingSpan -> splitHeadingSpan = span
                    is QuoteSpan -> splitQuoteSpan = span
                    is CodeBlockSpan -> splitCodeBlockSpan = span
                    is CodeBlockMonoSpan -> splitCodeMonoSpan = span
                    is ParagraphAlignSpan -> splitAlignSpan = span
                }
            }
        }

        val wasEmptyLineBeforeEnter = (prevLineStart == nlPos && nextLineEnd == nextLineStart)

        if (splitListSpan != null) {
            if ((prevLineStart until nextLineEnd).all { editable[it].isWhitespace() }) {
                // Consume the inserted newline and either outdent (if level > 0) or exit list to plain <p>.
                editable.delete(prevLineStart, nextLineEnd)
                editable.removeSpan(splitListSpan)
                if (splitListSpan.level > 0) {
                    val outdented = createListSpan(
                        kind = splitListSpan.kind,
                        level = splitListSpan.level - 1,
                        checked = false,
                        number = 1,
                    )
                    editable.setSpan(outdented, prevLineStart, prevLineStart, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
                }
                editable.pulseForceRedraw(prevLineStart, prevLineStart)
                setSelection(prevLineStart)
                return
            }

            // Non-empty list item: clamp previous item to [prevLineStart, nlPos] and continue list on next line.
            val insertAbove = prevLineStart == nlPos
            val continued = createListSpan(
                kind = splitListSpan.kind,
                level = splitListSpan.level,
                checked = false,
                number = 1,
            )
            // At column zero the original task moves down intact, including its checkmark.
            editable.setSpan(if (insertAbove) continued else splitListSpan,
                prevLineStart, nlPos, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            editable.setSpan(if (insertAbove) splitListSpan else continued,
                nextLineStart, nextLineEnd, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            editable.pulseForceRedraw(nextLineStart, nextLineEnd)
            setSelection(nextLineStart)
            return
        }

        if (splitHeadingSpan != null) {
            // Clamp heading strictly to the upper line so the new line starts as plain <p>.
            editable.setSpan(splitHeadingSpan, prevLineStart, nlPos, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            setSelection(nextLineStart)
            return
        }

        if (splitQuoteSpan != null) {
            if (wasEmptyLineBeforeEnter) {
                editable.delete(nlPos, nextLineStart)
                editable.removeSpan(splitQuoteSpan)
                editable.pulseForceRedraw(prevLineStart, prevLineStart)
                setSelection(prevLineStart)
                return
            }
            editable.setSpan(splitQuoteSpan, prevLineStart, nlPos, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            val nextQuote = QuoteSpan(
                barColor = styleColors.limeTint,
                textColor = styleColors.mutedForeground,
                density = styleColors.density,
            )
            editable.setSpan(nextQuote, nextLineStart, nextLineEnd, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            editable.pulseForceRedraw(nextLineStart, nextLineEnd)
            setSelection(nextLineStart)
            return
        }

        if (splitCodeBlockSpan != null) {
            editable.setSpan(splitCodeBlockSpan, prevLineStart, nlPos, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            splitCodeMonoSpan?.let {
                editable.setSpan(it, prevLineStart, nlPos, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            }
            editable.setSpan(
                CodeBlockSpan(bgColor = styleColors.codeBackground, density = styleColors.density),
                nextLineStart,
                nextLineEnd,
                Spanned.SPAN_INCLUSIVE_INCLUSIVE,
            )
            editable.setSpan(
                CodeBlockMonoSpan(),
                nextLineStart,
                nextLineEnd,
                Spanned.SPAN_INCLUSIVE_INCLUSIVE,
            )
            setSelection(nextLineStart)
            return
        }

        if (splitAlignSpan != null) {
            editable.setSpan(splitAlignSpan, prevLineStart, nlPos, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            editable.setSpan(
                ParagraphAlignSpan(splitAlignSpan.align),
                nextLineStart,
                nextLineEnd,
                Spanned.SPAN_INCLUSIVE_INCLUSIVE,
            )
        }
    }

    private fun tryRemoveListMarker(): Boolean {
        val ed = editableText ?: return false
        if (selectionStart != selectionEnd) return false
        val pos = selectionStart
        if (freshRule?.selectionEnd == pos && freshRule === undoStack.current()) {
            undo()
            return true
        }
        if (pos < 0) return false

        val lStart = SpannableHtmlBridge.findParagraphStart(ed, pos)
        val lEnd = SpannableHtmlBridge.findParagraphEnd(ed, pos)
        if (pos != lStart) return false

        val listSpan = findListSpanForLine(ed, lStart, lEnd) ?: return false
        if (listSpan.level > 0) {
            outdentList()
            return true
        }
        commitPendingTypingSnapshotIfNeeded(forceBoundary = false)
        lastUserInputUptimeMs = SystemClock.uptimeMillis()

        withProgrammaticChange {
            ed.removeSpan(listSpan)
            refreshListRegion(ed, lStart, lEnd)
            ed.pulseForceRedraw(lStart, lEnd)
        }

        recordUndoBoundaryNow()
        markContentDirty()
        emitSelectionAndHistoryIfChanged()
        return true
    }

    private fun <T : InlineMarkSpan> toggleInlineStyle(
        tag: String,
        spanClass: Class<T>,
        factory: () -> T,
    ) {
        val ed = editableText ?: return
        val sStart = minOf(selectionStart, selectionEnd).coerceIn(0, ed.length)
        val sEnd = maxOf(selectionStart, selectionEnd).coerceIn(0, ed.length)

        if (sStart == sEnd) {
            pendingInlineToggleAnchor = sStart
            val current = currentStyleState()
            val currentlyActive = when (tag) {
                "b" -> current.bold
                "i" -> current.italic
                "u" -> current.underline
                "s" -> current.strike
                "code" -> current.inlineCode
                else -> false
            }
            pendingInlineToggles[tag] = !currentlyActive
            emitSelectionAndHistoryIfChanged()
            return
        }

        commitPendingTypingSnapshotIfNeeded(forceBoundary = false)
        val state = SpannableHtmlBridge.activeStyleMask(ed, sStart, sEnd)
        val shouldRemove = when (tag) {
            "b" -> state.bold
            "i" -> state.italic
            "u" -> state.underline
            "s" -> state.strike
            "code" -> state.inlineCode
            else -> false
        }

        withProgrammaticChange {
            val overlapping = ed.getSpans(sStart, sEnd, spanClass)
            for (existing in overlapping) {
                val eStart = ed.getSpanStart(existing)
                val eEnd = ed.getSpanEnd(existing)
                if (eEnd <= sStart || eStart >= sEnd) continue
                ed.removeSpan(existing)
                if (shouldRemove) {
                    if (eStart < sStart) {
                        ed.setSpan(factory(), eStart, sStart, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
                    }
                    if (eEnd > sEnd) {
                        ed.setSpan(factory(), sEnd, eEnd, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
                    }
                } else {
                    if (eStart < sStart) {
                        ed.setSpan(factory(), eStart, sStart, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
                    }
                    if (eEnd > sEnd) {
                        ed.setSpan(factory(), sEnd, eEnd, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
                    }
                }
            }

            if (!shouldRemove) {
                for ((segStart, segEnd) in splitRangeOnNewlines(ed, sStart, sEnd)) {
                    if (segEnd > segStart) {
                        ed.setSpan(factory(), segStart, segEnd, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
                    }
                }
            }
        }

        recordUndoBoundaryNow()
        markContentDirty()
        emitSelectionAndHistoryIfChanged()
    }

    private fun clearHighlightAtSelection() {
        setHighlightAtSelection(targetHue = null)
    }

    private fun setHighlightAtSelection(targetHue: HighlightHue?) {
        val ed = editableText ?: return
        val sStart = minOf(selectionStart, selectionEnd).coerceIn(0, ed.length)
        val sEnd = maxOf(selectionStart, selectionEnd).coerceIn(0, ed.length)

        if (sStart == sEnd) {
            pendingInlineToggleAnchor = sStart
            pendingHighlightOverride = if (targetHue != null) {
                PendingHighlightOverride.Apply(targetHue)
            } else {
                PendingHighlightOverride.Clear
            }
            emitSelectionAndHistoryIfChanged()
            return
        }

        commitPendingTypingSnapshotIfNeeded(forceBoundary = false)
        withProgrammaticChange {
            val overlapping = ed.getSpans(sStart, sEnd, HighlightMarkSpan::class.java)
            for (existing in overlapping) {
                val eStart = ed.getSpanStart(existing)
                val eEnd = ed.getSpanEnd(existing)
                if (eEnd <= sStart || eStart >= sEnd) continue
                ed.removeSpan(existing)
                if (eStart < sStart) {
                    cloneInlineSpan(existing)?.let { beforeClone ->
                        ed.setSpan(beforeClone, eStart, sStart, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
                    }
                }
                if (eEnd > sEnd) {
                    cloneInlineSpan(existing)?.let { afterClone ->
                        ed.setSpan(afterClone, sEnd, eEnd, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
                    }
                }
            }

            if (targetHue != null) {
                for ((segStart, segEnd) in splitRangeOnNewlines(ed, sStart, sEnd)) {
                    if (segEnd > segStart) {
                        ed.setSpan(
                            createHighlightSpan(targetHue),
                            segStart,
                            segEnd,
                            Spanned.SPAN_EXCLUSIVE_INCLUSIVE,
                        )
                    }
                }
            }
        }

        recordUndoBoundaryNow()
        markContentDirty()
        emitSelectionAndHistoryIfChanged()
    }

    private fun createHighlightSpan(hue: HighlightHue): HighlightMarkSpan {
        val (fg, bg) = HighlightPalette.styleColors(hue)
        return HighlightMarkSpan(
            bgColor = bg,
            textColor = fg,
            sourceMark = HighlightPalette.toMark(hue),
        )
    }

    private fun clearPendingInlineOverrides() {
        pendingInlineToggles.clear()
        pendingHighlightOverride = null
    }

    private fun applyPendingInlineTogglesToInsertedRange(
        editable: Editable,
        rangeStart: Int,
        rangeEnd: Int,
    ) {
        for ((tag, enabled) in pendingInlineToggles) {
            val spanClass: Class<out InlineMarkSpan> = when (tag) {
                "b" -> BoldMarkSpan::class.java
                "i" -> ItalicMarkSpan::class.java
                "u" -> UnderlineMarkSpan::class.java
                "s" -> StrikethroughInkSpan::class.java
                "code" -> InlineCodeSpan::class.java
                else -> continue
            }
            val factory: () -> InlineMarkSpan = when (tag) {
                "b" -> ({ BoldMarkSpan() })
                "i" -> ({ ItalicMarkSpan() })
                "u" -> ({ UnderlineMarkSpan() })
                "s" -> ({ StrikethroughInkSpan(StrikethroughInkSpan.withStrikeAlpha(styleColors.foreground)) })
                "code" -> ({ InlineCodeSpan(bgColor = styleColors.codeBackground) })
                else -> continue
            }

            if (enabled) {
                editable.setSpan(factory(), rangeStart, rangeEnd, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
            } else {
                for (existing in editable.getSpans(rangeStart, rangeEnd, spanClass)) {
                    val eStart = editable.getSpanStart(existing)
                    val eEnd = editable.getSpanEnd(existing)
                    editable.removeSpan(existing)
                    if (eStart < rangeStart) {
                        editable.setSpan(factory(), eStart, rangeStart, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
                    }
                    if (eEnd > rangeEnd) {
                        editable.setSpan(factory(), rangeEnd, eEnd, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
                    }
                }
            }
        }

        val highlightOverride = pendingHighlightOverride
        if (highlightOverride != null) {
            for (existing in editable.getSpans(rangeStart, rangeEnd, HighlightMarkSpan::class.java)) {
                val eStart = editable.getSpanStart(existing)
                val eEnd = editable.getSpanEnd(existing)
                if (eEnd <= rangeStart || eStart >= rangeEnd) continue
                editable.removeSpan(existing)
                if (eStart < rangeStart) {
                    cloneInlineSpan(existing)?.let { beforeClone ->
                        editable.setSpan(beforeClone, eStart, rangeStart, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
                    }
                }
                if (eEnd > rangeEnd) {
                    cloneInlineSpan(existing)?.let { afterClone ->
                        editable.setSpan(afterClone, rangeEnd, eEnd, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
                    }
                }
            }
            if (highlightOverride is PendingHighlightOverride.Apply) {
                editable.setSpan(
                    createHighlightSpan(highlightOverride.hue),
                    rangeStart,
                    rangeEnd,
                    Spanned.SPAN_EXCLUSIVE_INCLUSIVE,
                )
            }
        }
    }

    private fun indentOrOutdentSelection(delta: Int) {
        val ed = editableText ?: return
        val selStart = minOf(selectionStart, selectionEnd).coerceIn(0, ed.length)
        val selEnd = maxOf(selectionStart, selectionEnd).coerceIn(0, ed.length)
        val ranges = collectLineRanges(ed, selStart, selEnd)

        var anyChanged = false
        commitPendingTypingSnapshotIfNeeded(forceBoundary = false)

        withProgrammaticChange {
            for ((lStart, lEnd) in ranges) {
                val existing = findListSpanForLine(ed, lStart, lEnd) ?: continue
                val nextLevel = (existing.level + delta).coerceIn(0, MAX_LIST_INDENT_LEVEL)
                if (nextLevel != existing.level) {
                    ed.removeSpan(existing)
                    val updated = createListSpan(
                        kind = existing.kind,
                        level = nextLevel,
                        checked = (existing as? CheckboxListSpan)?.checked == true,
                        number = (existing as? NumberedListSpan)?.number ?: 1,
                    )
                    ed.setSpan(updated, lStart, lEnd, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
                    ed.pulseForceRedraw(lStart, lEnd)
                    anyChanged = true
                }
            }
            if (anyChanged) {
                renumberOrderedLists(ed, selStart, selEnd)
                refreshPresentationSpans()
            }
        }

        if (anyChanged) {
            recordUndoBoundaryNow()
            markContentDirty()
            emitSelectionAndHistoryIfChanged()
        }
    }

    private fun clearBlockSpansOnLine(editable: Editable, lStart: Int, lEnd: Int) {
        val candidates = editable.getSpans(lStart, lEnd, Any::class.java)
        for (span in candidates) {
            val isBlockSpan = span is HeadingSpan ||
                span is ListLineSpan ||
                span is QuoteSpan ||
                span is CodeBlockSpan ||
                span is CodeBlockMonoSpan
            if (!isBlockSpan) continue
            val sStart = editable.getSpanStart(span)
            val sEnd = editable.getSpanEnd(span)
            if (SpannableHtmlBridge.paragraphSpanCoversLine(sStart, sEnd, lStart, lEnd)) {
                editable.removeSpan(span)
            }
        }
    }

    private fun findListSpanForLine(spanned: Spanned, lStart: Int, lEnd: Int): ListLineSpan? {
        val candidates = spanned.getSpans(lStart, lEnd, ListLineSpan::class.java)
        for (span in candidates) {
            val sStart = spanned.getSpanStart(span)
            val sEnd = spanned.getSpanEnd(span)
            if (SpannableHtmlBridge.paragraphSpanCoversLine(sStart, sEnd, lStart, lEnd)) {
                return span
            }
        }
        return null
    }

    private fun refreshListRegion(ed: Editable, start: Int, end: Int) {
        val from = start.coerceIn(0, ed.length)
        val to = end.coerceIn(from, ed.length)
        renumberOrderedLists(ed, from, to)
        SpannableHtmlBridge.refreshBlockSpacingSpans(ed, styleColors.density, blockSpacingEnabled, from, to)
    }

    private fun renumberOrderedLists(editable: Editable, start: Int, end: Int) {
        val counters = IntArray(MAX_LIST_INDENT_LEVEL + 1)
        val totalLen = editable.length
        var cursor = SpannableHtmlBridge.findParagraphStart(editable, start)
        // Reconstruct numbering from the contiguous run before a split or
        // merge. Continue past the edit until a non-list resets all levels.
        while (cursor > 0) {
            val previous = SpannableHtmlBridge.findParagraphStart(editable, cursor - 1)
            if (findListSpanForLine(editable, previous, cursor - 1) == null) break
            cursor = previous
        }
        while (true) {
            val nl = editable.indexOf('\n', cursor)
            val lStart = cursor
            val lEnd = if (nl == -1) totalLen else nl

            val listSpan = findListSpanForLine(editable, lStart, lEnd)
            if (listSpan == null) {
                if (lStart > end) break
                counters.fill(0)
            } else {
                val lvl = listSpan.level.coerceIn(0, MAX_LIST_INDENT_LEVEL)
                for (deeper in (lvl + 1)..MAX_LIST_INDENT_LEVEL) {
                    counters[deeper] = 0
                }
                if (listSpan is NumberedListSpan) {
                    counters[lvl] += 1
                    val expected = counters[lvl]
                    if (listSpan.number != expected) {
                        editable.removeSpan(listSpan)
                        editable.setSpan(
                            NumberedListSpan(
                                level = lvl,
                                number = expected,
                                color = styleColors.mutedForeground,
                                density = styleColors.density,
                            ),
                            lStart,
                            lEnd,
                            Spanned.SPAN_INCLUSIVE_INCLUSIVE,
                        )
                        editable.pulseForceRedraw(lStart, lEnd)
                    }
                } else {
                    counters[lvl] = 0
                }
            }

            if (nl == -1) break
            cursor = nl + 1
        }
    }

    private fun createListSpan(
        kind: String,
        level: Int,
        checked: Boolean,
        number: Int,
    ): Any {
        val clamped = level.coerceIn(0, MAX_LIST_INDENT_LEVEL)
        return when (kind) {
            "ul" -> BulletListSpan(level = clamped, color = styleColors.foreground, density = styleColors.density)
            "dash" -> DashListSpan(level = clamped, color = styleColors.mutedForeground, density = styleColors.density)
            "ol" -> NumberedListSpan(
                level = clamped,
                number = number,
                color = styleColors.mutedForeground,
                density = styleColors.density,
            )
            "checkbox" -> CheckboxListSpan(
                level = clamped,
                checked = checked,
                strokeColor = styleColors.mutedForeground,
                fillColor = styleColors.limeTint,
                checkCutoutColor = styleColors.background,
                density = styleColors.density,
            )
            else -> BulletListSpan(level = clamped, color = styleColors.foreground, density = styleColors.density)
        }
    }

    private fun cloneInlineSpan(span: InlineMarkSpan): InlineMarkSpan? = when (span) {
        is BoldMarkSpan -> BoldMarkSpan(span.sourceMark)
        is ItalicMarkSpan -> ItalicMarkSpan(span.sourceMark)
        is UnderlineMarkSpan -> UnderlineMarkSpan(span.sourceMark)
        is StrikethroughInkSpan -> StrikethroughInkSpan(span.inkColorWithAlpha, span.sourceMark)
        is InlineCodeSpan -> InlineCodeSpan(span.bgColor, span.sourceMark)
        is HighlightMarkSpan -> HighlightMarkSpan(span.bgColor, span.textColor, span.sourceMark)
        is LinkMarkSpan -> LinkMarkSpan(span.url, span.linkColor, span.sourceMark)
        else -> null
    }

    private fun collectLineRanges(text: CharSequence, selStart: Int, selEnd: Int): List<Pair<Int, Int>> {
        val firstLineStart = SpannableHtmlBridge.findParagraphStart(text, selStart)
        val lastAnchor = if (selEnd > selStart && text[selEnd - 1] == '\n') selEnd - 1 else selEnd
        val lastLineEnd = SpannableHtmlBridge.findParagraphEnd(text, lastAnchor)

        val ranges = ArrayList<Pair<Int, Int>>(4)
        var cursor = firstLineStart
        while (true) {
            val lEnd = SpannableHtmlBridge.findParagraphEnd(text, cursor)
            ranges.add(cursor to lEnd)
            if (lEnd >= lastLineEnd || lEnd >= text.length) break
            cursor = lEnd + 1
        }
        return ranges
    }

    private fun splitRangeOnNewlines(text: CharSequence, start: Int, end: Int): List<Pair<Int, Int>> {
        val parts = ArrayList<Pair<Int, Int>>(2)
        var segStart = start
        var i = start
        while (i < end) {
            if (text[i] == '\n') {
                if (i > segStart) parts.add(segStart to i)
                segStart = i + 1
            }
            i++
        }
        if (end > segStart) {
            parts.add(segStart to end)
        }
        return parts
    }

    private fun applySnapshot(snapshot: EditorSnapshot) {
        cancelCheckboxAnimators()
        removeCallbacks(idleUndoSnapshotRunnable)
        clearPendingInlineOverrides()

        val lines = HtmlCodec.readLines(snapshot.html)
            ?: NoteDocument.fromHtml(snapshot.html).segments
                .filterIsInstance<TextBlockSegment>()
                .flatMap { it.lines }
                .ifEmpty { listOf(DocLine(kind = "h1")) }

        val savedScrollY = currentVerticalScrollY()
        withProgrammaticChange {
            setText(
                SpannableHtmlBridge.buildSpannable(lines, styleColors, blockSpacingEnabled),
                BufferType.EDITABLE,
            )
            refreshPresentationSpans()
            val newLen = editableText.length
            setSelection(
                snapshot.selectionStart.coerceIn(0, newLen),
                snapshot.selectionEnd.coerceIn(0, newLen),
            )
            restoreVerticalScrollY(savedScrollY, suppressPreDrawJump = true)
        }

        hasUncommittedTypingSnapshot = false
        markContentDirty()
        emitSelectionAndHistoryIfChanged()
    }

    private fun commitPendingTypingSnapshotIfNeeded(forceBoundary: Boolean) {
        if (!hasUncommittedTypingSnapshot) return
        removeCallbacks(idleUndoSnapshotRunnable)
        val ed = editableText ?: return
        val html = (ed as? DocumentEditable)?.snapshotHtml() ?: SpannableHtmlBridge.toHtml(ed)
        val sStart = selectionStart.coerceIn(0, ed.length)
        val sEnd = selectionEnd.coerceIn(0, ed.length)
        undoStack.record(
            EditorSnapshot(html = html, selectionStart = sStart, selectionEnd = sEnd),
            forceBoundary = forceBoundary,
        )
        hasUncommittedTypingSnapshot = false
    }

    private fun recordUndoBoundaryNow() {
        removeCallbacks(idleUndoSnapshotRunnable)
        val ed = editableText ?: return
        val html = (ed as? DocumentEditable)?.snapshotHtml() ?: SpannableHtmlBridge.toHtml(ed)
        val sStart = selectionStart.coerceIn(0, ed.length)
        val sEnd = selectionEnd.coerceIn(0, ed.length)
        undoStack.record(
            EditorSnapshot(html = html, selectionStart = sStart, selectionEnd = sEnd),
            forceBoundary = true,
        )
        hasUncommittedTypingSnapshot = false
    }

    private fun markContentDirty() {
        if (!isDirtySinceLastFlush) {
            isDirtySinceLastFlush = true
            onContentDirty?.invoke()
        } else {
            removeCallbacks(trailingDirtyRunnable)
            postDelayed(trailingDirtyRunnable, DIRTY_DEBOUNCE_MS)
        }
    }

    private fun emitSelectionAndHistoryIfChanged(force: Boolean = false) {
        val nextStyle = currentStyleState()
        if (force || nextStyle != lastEmittedStyleState) {
            lastEmittedStyleState = nextStyle
            onSelectionStyleChanged?.invoke(nextStyle)
        }

        val nextCanUndo = canUndo
        val nextCanRedo = canRedo
        if (force || nextCanUndo != lastEmittedCanUndo || nextCanRedo != lastEmittedCanRedo) {
            lastEmittedCanUndo = nextCanUndo
            lastEmittedCanRedo = nextCanRedo
            onHistoryChanged?.invoke(nextCanUndo, nextCanRedo)
        }
    }

    private fun cancelCheckboxAnimators() {
        for (animator in activeAnimators.values) {
            animator.cancel()
        }
        activeAnimators.clear()
    }

    private fun findParentScrollView(): NestedScrollView? {
        var p = parent
        while (p != null) {
            if (p is NestedScrollView) return p
            p = p.parent
        }
        return null
    }

    internal fun currentVerticalScrollY(): Int =
        findParentScrollView()?.scrollY ?: scrollY

    private fun restoreVerticalScrollY(targetScrollY: Int, suppressPreDrawJump: Boolean) {
        if (suppressPreDrawJump) {
            suppressBringIntoView = true
        }
        val parentScroll = findParentScrollView()
        if (parentScroll != null) {
            parentScroll.scrollTo(parentScroll.scrollX, targetScrollY)
        } else {
            scrollTo(scrollX, targetScrollY)
        }
    }

    private inline fun withProgrammaticChange(block: () -> Unit) {
        val prev = isApplyingProgrammaticChange
        isApplyingProgrammaticChange = true
        try {
            block()
        } finally {
            isApplyingProgrammaticChange = prev
        }
    }

    companion object {
        private const val DIRTY_DEBOUNCE_MS: Long = 200L
        private val BLOCK_LAYOUT_SWIPE_LADDER: List<String> = listOf("h1", "h2", "h3", "p", "blockquote")
        internal const val HIGHLIGHT_PAD_Y_DP: Float = 2.0f
        internal const val HIGHLIGHT_PAD_X_DP: Float = 2.5f
        internal const val HIGHLIGHT_CORNER_RADIUS_DP: Float = 4.0f
        private const val PICTURE_ROOM_COLOR: Int = 0x24808080
        internal const val FIND_MATCH_BG_COLOR: Int = 0x38888888
        internal const val ACTIVE_FIND_MATCH_BG_COLOR: Int = 0x88E5A93B.toInt()

        fun defaultStyleColors(density: Float): EditorStyleColors = EditorStyleColors(
            foreground = 0xFF2A2C26.toInt(),
            mutedForeground = 0xFF66695F.toInt(),
            limeTint = 0xFF6A8D29.toInt(),
            background = 0xFFFAFAF6.toInt(),
            codeBackground = 0xFFE9EBE2.toInt(),
            highlightDefaultBg = 0x88FEF08A.toInt(),
            linkColor = 0xFF6A8D29.toInt(),
            density = density,
        )
    }
}

internal fun computeCenteredHighlightVerticalBounds(
    lineTop: Float,
    lineBaseline: Float,
    lineAscent: Float,
    fontAscent: Float,
    fontDescent: Float,
    padY: Float,
): Pair<Float, Float> {
    val trueGlyphDescent = if (fontAscent < 0f) {
        (-lineAscent) * (fontDescent / -fontAscent)
    } else {
        fontDescent
    }
    val top = maxOf(lineTop, lineBaseline + lineAscent - padY)
    val bottom = lineBaseline + trueGlyphDescent + padY
    return top to bottom
}

private fun populateCenteredHighlightVerticalBounds(
    lineTop: Float,
    lineBaseline: Float,
    lineAscent: Float,
    fontAscent: Float,
    fontDescent: Float,
    padY: Float,
    outRect: RectF,
) {
    val trueGlyphDescent = if (fontAscent < 0f) {
        (-lineAscent) * (fontDescent / -fontAscent)
    } else {
        fontDescent
    }
    outRect.top = maxOf(lineTop, lineBaseline + lineAscent - padY)
    outRect.bottom = lineBaseline + trueGlyphDescent + padY
}

internal fun computeHighlightHorizontalBounds(
    layout: Layout,
    line: Int,
    spanStart: Int,
    spanEnd: Int,
    padX: Float,
): Pair<Float, Float>? {
    val rect = RectF()
    if (!populateHighlightHorizontalBounds(layout, line, spanStart, spanEnd, padX, rect)) {
        return null
    }
    return rect.left to rect.right
}

private fun populateHighlightHorizontalBounds(
    layout: Layout,
    line: Int,
    spanStart: Int,
    spanEnd: Int,
    padX: Float,
    outRect: RectF,
): Boolean {
    val segStart = maxOf(spanStart, layout.getLineStart(line))
    val segEnd = minOf(spanEnd, layout.getLineVisibleEnd(line))
    if (segEnd <= segStart) return false

    val x1 = layout.getPrimaryHorizontal(segStart)
    val x2 = if (segEnd >= layout.getLineEnd(line) || layout.getLineForOffset(segEnd) != line) {
        if (layout.getParagraphDirection(line) >= 0) {
            layout.getLineRight(line)
        } else {
            layout.getLineLeft(line)
        }
    } else {
        layout.getPrimaryHorizontal(segEnd)
    }
    outRect.left = minOf(x1, x2) - padX
    outRect.right = maxOf(x1, x2) + padX
    return true
}
