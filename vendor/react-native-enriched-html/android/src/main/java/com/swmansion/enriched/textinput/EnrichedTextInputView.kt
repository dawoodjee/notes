package com.swmansion.enriched.textinput

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.CornerPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.graphics.RectF
import android.graphics.text.LineBreaker
import android.os.Build
import android.text.Editable
import android.text.InputType
import android.text.Spannable
import android.text.SpannableString
import android.util.AttributeSet
import android.util.Log
import android.util.Patterns
import android.util.TypedValue
import android.view.ActionMode
import android.view.Gravity
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.ViewTreeObserver
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.OverScroller
import android.widget.TextView
import androidx.appcompat.widget.AppCompatEditText
import androidx.core.view.ViewCompat
import com.facebook.react.bridge.ReactContext
import com.facebook.react.bridge.ReadableArray
import com.facebook.react.bridge.ReadableMap
import com.facebook.react.common.ReactConstants
import com.facebook.react.uimanager.PixelUtil
import com.facebook.react.uimanager.StateWrapper
import com.facebook.react.uimanager.UIManagerHelper
import com.facebook.react.views.text.ReactTypefaceUtils.applyStyles
import com.facebook.react.views.text.ReactTypefaceUtils.parseFontStyle
import com.facebook.react.views.text.ReactTypefaceUtils.parseFontWeight
import com.swmansion.enriched.common.EnrichedConstants
import com.swmansion.enriched.common.EnrichedSpanFlags
import com.swmansion.enriched.common.GumboNormalizer
import com.swmansion.enriched.common.MentionBackgroundDrawer
import com.swmansion.enriched.common.isInternalHtml
import com.swmansion.enriched.common.isInternalPastedHtml
import com.swmansion.enriched.common.parser.EnrichedParser
import com.swmansion.enriched.common.pixelFromSpOrDp
import com.swmansion.enriched.textinput.events.MentionHandler
import com.swmansion.enriched.textinput.events.OnContextMenuItemPressEvent
import com.swmansion.enriched.textinput.events.OnInputBlurEvent
import com.swmansion.enriched.textinput.events.OnInputFocusEvent
import com.swmansion.enriched.textinput.events.OnInputScrollEvent
import com.swmansion.enriched.textinput.events.OnRequestHtmlResultEvent
import com.swmansion.enriched.textinput.events.OnSetValueResultEvent
import com.swmansion.enriched.textinput.events.OnSubmitEditingEvent
import com.swmansion.enriched.textinput.spans.EnrichedInputH1Span
import com.swmansion.enriched.textinput.spans.EnrichedInputH2Span
import com.swmansion.enriched.textinput.spans.EnrichedInputH3Span
import com.swmansion.enriched.textinput.spans.EnrichedInputH4Span
import com.swmansion.enriched.textinput.spans.EnrichedInputH5Span
import com.swmansion.enriched.textinput.spans.EnrichedInputH6Span
import com.swmansion.enriched.textinput.spans.EnrichedInputImageSpan
import com.swmansion.enriched.textinput.spans.EnrichedLineHeightSpan
import com.swmansion.enriched.textinput.spans.EnrichedSpans
import com.swmansion.enriched.textinput.spans.interfaces.EnrichedInputSpan
import com.swmansion.enriched.textinput.styles.AlignmentStyles
import com.swmansion.enriched.textinput.styles.CustomStyles
import com.swmansion.enriched.textinput.styles.HtmlStyle
import com.swmansion.enriched.textinput.styles.InlineStyles
import com.swmansion.enriched.textinput.styles.ListStyles
import com.swmansion.enriched.textinput.styles.ParagraphStyles
import com.swmansion.enriched.textinput.styles.ParametrizedStyles
import com.swmansion.enriched.textinput.utils.EnrichedEditableFactory
import com.swmansion.enriched.textinput.utils.EnrichedSelection
import com.swmansion.enriched.textinput.utils.EnrichedSpanState
import com.swmansion.enriched.textinput.utils.RichContentReceiver
import com.swmansion.enriched.textinput.utils.ShortcutsHandler
import com.swmansion.enriched.textinput.utils.mergeSpannables
import com.swmansion.enriched.textinput.utils.setCheckboxClickListener
import com.swmansion.enriched.textinput.utils.zwsCountBefore
import com.swmansion.enriched.textinput.watchers.EnrichedSpanWatcher
import com.swmansion.enriched.textinput.watchers.EnrichedTextWatcher
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException
import kotlin.math.abs
import kotlin.math.ceil

class EnrichedTextInputView :
  AppCompatEditText,
  TextView.OnEditorActionListener {
  var stateWrapper: StateWrapper? = null
  val selection: EnrichedSelection? = EnrichedSelection(this)
  val spanState: EnrichedSpanState? = EnrichedSpanState(this)
  val inlineStyles: InlineStyles? = InlineStyles(this)
  val paragraphStyles: ParagraphStyles? = ParagraphStyles(this)
  val listStyles: ListStyles? = ListStyles(this)
  val shortcutsHandler: ShortcutsHandler? = ShortcutsHandler(this)
  val parametrizedStyles: ParametrizedStyles? = ParametrizedStyles(this)
  val alignmentStyles: AlignmentStyles? = AlignmentStyles(this)
  val customStyles: CustomStyles? = CustomStyles(this)
  var isDuringTransaction: Boolean = false
  var isRemovingMany: Boolean = false

  var isWaitingForHeightUpdate: Boolean = false
  private var didCapScrollWhileWaiting = false
  var scrollEnabled: Boolean = true
  var allowFontScaling: Boolean = EnrichedConstants.ALLOW_FONT_SCALING_DEFAULT
    set(value) {
      if (field != value) {
        field = value
        // Invalidate the spannable factory so that it is recreated with the new allowFontScaling value
        cachedSpannableFactory = null
        val raw = fontSizeRaw
        if (raw != null) {
          setFontSize(raw) // re-invokes invalidateStyles internally
        } else {
          htmlStyle.invalidateStyles()
        }
        applyLineSpacing()
        reApplyHtmlStyleForSpans(htmlStyle, htmlStyle) // force re-apply
      }
    }

  val mentionHandler: MentionHandler? = MentionHandler(this)
  var htmlStyle: HtmlStyle = HtmlStyle(this, null)
    set(value) {
      if (field != value) {
        val prev = field
        field = value
        reApplyHtmlStyleForSpans(prev, value)
      }
    }

  var linkRegex: Pattern? = Patterns.WEB_URL
  var spanWatcher: EnrichedSpanWatcher? = null
  var layoutManager: EnrichedTextInputViewLayoutManager = EnrichedTextInputViewLayoutManager(this)

  var shouldEmitHtml: Boolean = false
  var shouldEmitOnChangeText: Boolean = false
  var shouldEmitOnScroll: Boolean = false
  var experimentalSynchronousEvents: Boolean = false
  var useHtmlNormalizer: Boolean = false

  // Pair: (trigger, style)
  var textShortcuts: List<Pair<String, String>> = emptyList()

  private var fontSizeRaw: Float? = null
  var fontSize: Float? = null
  private var lineHeight: Float? = null
  var submitBehavior: String? = null
  private var autoFocus = false
  private var typefaceDirty = false
  private var didAttachToWindow = false
  private var detectScrollMovement = false
  private var fontFamily: String? = null
  private var fontStyle: Int = ReactConstants.UNSET
  private var fontWeight: Int = ReactConstants.UNSET
  private var defaultValue: CharSequence? = null
  private var defaultValueDirty: Boolean = false

  private var inputMethodManager: InputMethodManager? = null

  private var cachedSpannableFactory: EnrichedTextInputSpannableFactory? = null
  private val spannableFactory: EnrichedTextInputSpannableFactory
    get() =
      cachedSpannableFactory
        ?: EnrichedTextInputSpannableFactory(context.assets, allowFontScaling).also { cachedSpannableFactory = it }

  private var contextMenuItems: List<Pair<Int, String>> = emptyList()

  constructor(context: Context) : super(context) {
    prepareComponent()
  }

  constructor(context: Context, attrs: AttributeSet) : super(context, attrs) {
    prepareComponent()
  }

  constructor(context: Context, attrs: AttributeSet, defStyleAttr: Int) : super(
    context,
    attrs,
    defStyleAttr,
  ) {
    prepareComponent()
  }

  override fun scrollTo(
    x: Int,
    y: Int,
  ) {
    // Android's internal cursor tracker gets confused by ALIGN_CENTER + LeadingMarginSpan
    // and attempts to scroll the text horizontally.
    // We lock the horizontal scroll to 0 to prevent the view from shifting.
    // Height updates are async, so new text is laid out before the view grows. Cap the scroll at its
    // post-resize value, otherwise EditText jumps to the new line and back.
    val targetY = if (isWaitingForHeightUpdate) y.coerceAtMost(getMaxScrollAfterHeightUpdate()) else y
    if (targetY < y) didCapScrollWhileWaiting = true
    super.scrollTo(0, targetY)
  }

  fun onHeightUpdateMounted() {
    isWaitingForHeightUpdate = false
    if (!didCapScrollWhileWaiting) return
    didCapScrollWhileWaiting = false
    // The predicted height can be wrong (e.g. when it comes from flex)
    post { forceScrollToSelection() }
  }

  private fun getMaxScrollAfterHeightUpdate(): Int {
    val maxTextHeight = MeasurementStore.getMaxTextHeight(id) ?: return Int.MAX_VALUE
    val textHeight = layout?.height ?: return Int.MAX_VALUE
    return (textHeight - maxTextHeight).toInt().coerceAtLeast(0)
  }

  override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
    var inputConnection = super.onCreateInputConnection(outAttrs)

    if (shouldSubmitOnReturn()) {
      // Remove the "No Enter Action" flag if it exists
      outAttrs.imeOptions = outAttrs.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION.inv()

      // Force the key to be "Done" (or whatever label you set) instead of "Return"
      // This ensures onEditorAction gets called instead of just inserting \n
      if (outAttrs.imeOptions and EditorInfo.IME_MASK_ACTION == EditorInfo.IME_ACTION_UNSPECIFIED) {
        outAttrs.imeOptions = outAttrs.imeOptions or EditorInfo.IME_ACTION_DONE
      }
    }

    if (inputConnection != null) {
      inputConnection =
        EnrichedTextInputConnectionWrapper(
          inputConnection,
          context as ReactContext,
          this,
          experimentalSynchronousEvents,
        )
    }

    return inputConnection
  }

  init {
    inputMethodManager = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
    ViewCompat.setOnReceiveContentListener(
      this,
      RichContentReceiver.MIME_TYPES,
      RichContentReceiver(this, context as ReactContext),
    )
  }

  private fun prepareComponent() {
    isSingleLine = false
    isHorizontalScrollBarEnabled = false
    isVerticalScrollBarEnabled = true
    gravity = Gravity.TOP or Gravity.START
    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      breakStrategy = LineBreaker.BREAK_STRATEGY_HIGH_QUALITY
    }

    setPadding(0, 0, 0, 0)
    setBackgroundColor(Color.TRANSPARENT)

    // Vendored (0027): let list numbers reach into the side padding. TextView
    // clips its drawing there, which cut the first digit off "10." The one way
    // it widens that clip is to make room for a text shadow, so ask for
    // one, offset by the room a long number needs.
    setShadowLayer(0.01f, -MARKER_OVERHANG_DP * resources.displayMetrics.density, 0f, Color.TRANSPARENT)
    // The view keeps the wider clip; the text itself needn't draw a shadow.
    paint.clearShadowLayer()

    // Ensure that every time new editable is created, it has EnrichedSpanWatcher attached
    val spanWatcher = EnrichedSpanWatcher(this)
    this.spanWatcher = spanWatcher

    setEditableFactory(EnrichedEditableFactory(spanWatcher))
    addTextChangedListener(EnrichedTextWatcher(this))

    // Handle checkbox list item clicks
    this.setCheckboxClickListener()

    setOnEditorActionListener(this)
    setReturnKeyLabel(DEFAULT_IME_ACTION_LABEL)
  }

  // Similar implementation to: https://github.com/facebook/react-native/blob/c1f5445f4a59d0035389725e47da58eb3d2c267c/packages/react-native/ReactAndroid/src/main/java/com/facebook/react/views/textinput/ReactTextInputManager.kt#L940
  override fun onEditorAction(
    v: TextView?,
    actionId: Int,
    event: KeyEvent?,
  ): Boolean {
    // Check if it's a valid keyboard action (Done, Next, etc.) or the Enter key (IME_NULL)
    val isAction = (actionId and EditorInfo.IME_MASK_ACTION) != 0 || actionId == EditorInfo.IME_NULL

    if (isAction) {
      val shouldSubmit = shouldSubmitOnReturn()
      val shouldBlur = shouldBlurOnReturn()

      if (shouldSubmit) {
        emitSubmitEditing()
      }

      if (shouldBlur) {
        clearFocus()
      }

      if (shouldSubmit || shouldBlur) {
        return true
      }
    }

    // Return false to let the system handle default behavior (like inserting \n)
    return false
  }

  private fun emitSubmitEditing() {
    val context = context as ReactContext
    val surfaceId = UIManagerHelper.getSurfaceId(context)
    val dispatcher = UIManagerHelper.getEventDispatcherForReactTag(context, id)
    dispatcher?.dispatchEvent(
      OnSubmitEditingEvent(
        surfaceId,
        id,
        text,
        experimentalSynchronousEvents,
      ),
    )
  }

  // Vendored (patch 0026): the painted Find match. A boolean, not a -1 start:
  // TextView calls onTextChanged from its own constructor, before this
  // class's initialisers run, and a JVM default of false is already right.
  private var findMatchShown = false
  private var findMatchStart = 0
  private var findMatchEnd = 0
  private val findMatchPath = Path()
  private val findMatchBounds = RectF()
  private val findMatchPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      // Apple's find yellow, solid, with the words redrawn in dark ink on it
      // so it reads the same in light and dark mode.
      color = Color.rgb(255, 214, 10)
      style = Paint.Style.FILL
      pathEffect = CornerPathEffect(6f)
    }
  private val findMatchInk = Color.rgb(29, 29, 31)
  private val findMatchInkPaint =
    Paint().apply {
      color = findMatchInk
      xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
    }

  /**
   * Vendored (patch 0026): show a Find match without focusing the note.
   *
   * An EditText only draws its selection while it has the keyboard, and taking
   * the keyboard from the Find field made the next Return type a line break
   * over the match. So the match is drawn in onDraw from the layout's own
   * selection outline, over the text, and the matched words are drawn again
   * in dark ink on top; the text and its spans are never touched, so nothing
   * is saved. The selection is still set, unshown,
   * so Done leaves the caret on the match. Any edit clears the paint.
   */
  fun showFindMatch(
    visibleStart: Int,
    visibleEnd: Int,
  ) {
    val start = getActualIndex(visibleStart)
    val end = getActualIndex(visibleEnd)
    val length = text?.length ?: 0
    if (start < 0 || end <= start || end > length) {
      clearFindMatch()
      return
    }
    findMatchStart = start
    findMatchEnd = end
    findMatchShown = true
    setSelection(start, end)

    // Centre it between the bars (the top and bottom padding).
    layout?.let { l ->
      val top = l.getLineTop(l.getLineForOffset(start))
      val bottom = l.getLineBottom(l.getLineForOffset(end))
      val visible = height - totalPaddingTop - totalPaddingBottom
      val maxY = maxOf(0, l.height + totalPaddingTop + totalPaddingBottom - height)
      val target = ((top + bottom) / 2 - visible / 2).coerceIn(0, maxY)
      if (!flingScroller.isFinished) flingScroller.forceFinished(true)
      scrollTo(scrollX, target)
    }
    invalidate()
  }

  fun clearFindMatch() {
    if (!findMatchShown) return
    findMatchShown = false
    invalidate()
  }

  override fun onTextChanged(
    text: CharSequence?,
    start: Int,
    lengthBefore: Int,
    lengthAfter: Int,
  ) {
    super.onTextChanged(text, start, lengthBefore, lengthAfter)
    // The words under the paint may have moved.
    clearFindMatch()
  }

  override fun onDraw(canvas: Canvas) {
    val currentLayout = MentionBackgroundDrawer.ensureLayout(this)
    val currentText = text
    if (currentLayout != null && currentText != null) {
      canvas.save()
      MentionBackgroundDrawer.clipToTextBounds(canvas, this, currentLayout)
      canvas.translate(totalPaddingLeft.toFloat(), totalPaddingTop.toFloat())
      MentionBackgroundDrawer.draw(canvas, currentLayout, currentText, htmlStyle)
      canvas.restore()
    }

    super.onDraw(canvas)

    if (findMatchShown && currentLayout != null) drawFindMatch(canvas, currentLayout)
  }

  // Vendored (patch 0026): a solid yellow block over the match, then the same
  // words drawn again inside it in dark ink, whatever colour the note's text
  // is. A layer-wide SRC_IN recolour alone left them white on the emulator.
  private fun drawFindMatch(
    canvas: Canvas,
    layout: android.text.Layout,
  ) {
    canvas.save()
    MentionBackgroundDrawer.clipToTextBounds(canvas, this, layout)
    canvas.translate(totalPaddingLeft.toFloat(), totalPaddingTop.toFloat())
    findMatchPath.reset()
    layout.getSelectionPath(findMatchStart, findMatchEnd, findMatchPath)
    canvas.drawPath(findMatchPath, findMatchPaint)
    canvas.clipPath(findMatchPath)
    findMatchPath.computeBounds(findMatchBounds, true)
    canvas.saveLayer(findMatchBounds, null)
    // The layout draws with TextView's own paint; borrow it in dark ink for
    // this one pass (setColor doesn't redraw), then recolour whatever a span
    // drew in its own colour.
    val textPaint = layout.paint
    val oldColor = textPaint.color
    textPaint.color = findMatchInk
    layout.draw(canvas)
    textPaint.color = oldColor
    canvas.drawRect(findMatchBounds, findMatchInkPaint)
    canvas.restore()
    canvas.restore()
  }

  // Vendored (patch 0008): swipe-to-indent, on when `listSwipeNesting` is.
  // Detected HERE rather than by a gesture handler above the view, because
  // ACTION_DOWN below disallows every parent from intercepting -- a parent's
  // gesture is cancelled before it can recognise anything.
  //
  // Judged at the lift by distance and time, not by velocity: Android's
  // velocity tracker reads a pointer that paused 40 ms before lifting as
  // stopped, and with the keyboard up the moves arrive far enough apart that
  // a real flick measured zero (logged on the emulator). Under 500 ms also
  // keeps out a long-press selection drag, which only starts after 500 ms.
  var listSwipeNesting = false
  private var listSwipeTracking = false
  private var listSwipeDownX = 0f
  private var listSwipeDownY = 0f
  private var listSwipeDownScreenX = 0f
  private var listSwipeDownTime = 0L
  private var listSwipeSelection = Pair(0, 0)

  private fun isListSwipe(up: MotionEvent): Boolean {
    val density = resources.displayMetrics.density
    val dx = up.x - listSwipeDownX
    val dy = up.y - listSwipeDownY
    return up.eventTime - listSwipeDownTime <= 500 &&
      abs(dx) >= 48 * density &&
      abs(dx) >= 2 * abs(dy) &&
      // The system back gesture's edge: measured from the screen (patch 0020),
      // so a field that doesn't start at the edge swipes along its whole width.
      listSwipeDownScreenX >= 24 * density
  }

  // Vendored (patch 0023): momentum. Android's text field scrolls only while
  // the finger is down and stops dead on the lift -- it has no fling of its own
  // (measured on the emulator: a 900 px flick moved the note ~830 px). That is
  // the "sticky" scrolling. This measures the finger's speed and carries the
  // scroll on, as every other Android list does. A drag that starts after the
  // long-press delay is a selection drag, not a scroll, and gets no fling.
  private val flingScroller = OverScroller(context)
  private var flingTracker: VelocityTracker? = null
  private var flingDownY = 0f
  private var flingDownTime = 0L
  private var flingDragging = false
  private var flingSelection = Pair(0, 0)

  private fun trackFling(ev: MotionEvent) {
    val config = ViewConfiguration.get(context)
    when (ev.actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        // A touch stops a fling, as it does in any list.
        if (!flingScroller.isFinished) flingScroller.forceFinished(true)
        flingTracker?.recycle()
        flingTracker = VelocityTracker.obtain().also { it.addMovement(ev) }
        flingDownY = ev.y
        flingDownTime = ev.eventTime
        flingDragging = false
        flingSelection = Pair(selectionStart, selectionEnd)
      }

      MotionEvent.ACTION_MOVE -> {
        flingTracker?.addMovement(ev)
        if (!flingDragging &&
          abs(ev.y - flingDownY) > config.scaledTouchSlop &&
          ev.eventTime - flingDownTime < ViewConfiguration.getLongPressTimeout()
        ) {
          flingDragging = true
        }
      }

      MotionEvent.ACTION_UP -> {
        val tracker = flingTracker
        if (tracker != null && flingDragging && scrollEnabled) {
          tracker.addMovement(ev)
          tracker.computeCurrentVelocity(1000, config.scaledMaximumFlingVelocity.toFloat())
          val velocityY = tracker.yVelocity
          if (abs(velocityY) > config.scaledMinimumFlingVelocity) startFling(-velocityY.toInt())
        }
        flingTracker?.recycle()
        flingTracker = null
      }

      MotionEvent.ACTION_CANCEL -> {
        flingTracker?.recycle()
        flingTracker = null
      }
    }
  }

  private fun startFling(velocityY: Int) {
    val textHeight = layout?.height ?: return
    val maxY = (textHeight + totalPaddingTop + totalPaddingBottom - height).coerceAtLeast(0)
    if (maxY == 0) return
    flingScroller.fling(scrollX, scrollY, 0, velocityY, scrollX, scrollX, 0, maxY)
    postInvalidateOnAnimation()
  }

  override fun computeScroll() {
    if (flingScroller.computeScrollOffset()) {
      scrollTo(scrollX, flingScroller.currY)
      postInvalidateOnAnimation()
      return
    }
    super.computeScroll()
  }

  // https://github.com/facebook/react-native/blob/36df97f500aa0aa8031098caf7526db358b6ddc1/packages/react-native/ReactAndroid/src/main/java/com/facebook/react/views/textinput/ReactEditText.kt#L295C1-L296C1
  override fun onTouchEvent(ev: MotionEvent): Boolean {
    if (listSwipeNesting) {
      when (ev.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          listSwipeTracking = true
          listSwipeDownX = ev.x
          listSwipeDownY = ev.y
          listSwipeDownScreenX = ev.rawX
          listSwipeDownTime = ev.eventTime
          listSwipeSelection = Pair(selectionStart, selectionEnd)
        }

        MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> listSwipeTracking = false

        MotionEvent.ACTION_UP -> {
          val swiped = listSwipeTracking && isListSwipe(ev)
          listSwipeTracking = false
          if (swiped) {
            nestListAtPx(listSwipeDownX, listSwipeDownY, ev.x > listSwipeDownX)
            // Hand the text field a CANCEL instead of the lift: a lift counts
            // as a tap, and a tap focuses the field, raises the keyboard and
            // moves the caret -- none of which a swipe should do.
            val cancel = MotionEvent.obtain(ev)
            cancel.action = MotionEvent.ACTION_CANCEL
            super.onTouchEvent(cancel)
            cancel.recycle()
            // While editing, the field moves the caret on touch-down already;
            // put it back. Nesting changes spans, never characters, so the
            // old offsets are still valid.
            val (selStart, selEnd) = listSwipeSelection
            val length = text?.length ?: 0
            if (isFocused && selStart in 0..length && selEnd in 0..length) {
              setSelection(selStart, selEnd)
            }
            return true
          }
        }
      }
    }

    trackFling(ev)

    // A lift that ends a scroll is not a tap. TextView only knows that when the
    // text actually moved: a drag at the top or end of the note, which can't
    // move it, landed as a tap -- keyboard up, caret where the finger lifted.
    // So the field gets a CANCEL instead, as for a list swipe above.
    if (ev.actionMasked == MotionEvent.ACTION_UP && flingDragging) {
      flingDragging = false
      val cancel = MotionEvent.obtain(ev)
      cancel.action = MotionEvent.ACTION_CANCEL
      super.onTouchEvent(cancel)
      cancel.recycle()
      val (selStart, selEnd) = flingSelection
      val length = text?.length ?: 0
      if (isFocused && selStart in 0..length && selEnd in 0..length &&
        (selectionStart != selStart || selectionEnd != selEnd)
      ) {
        setSelection(selStart, selEnd)
      }
      return true
    }

    when (ev.action) {
      MotionEvent.ACTION_DOWN -> {
        detectScrollMovement = true
        // Disallow parent views to intercept touch events, until we can detect if we should be
        // capturing these touches or not.
        this.parent.requestDisallowInterceptTouchEvent(true)
      }

      MotionEvent.ACTION_MOVE -> {
        if (detectScrollMovement) {
          if (!canScrollVertically(-1) &&
            !canScrollVertically(1) &&
            !canScrollHorizontally(-1) &&
            !canScrollHorizontally(1)
          ) {
            // We cannot scroll, let parent views take care of these touches.
            this.parent.requestDisallowInterceptTouchEvent(false)
          }
          detectScrollMovement = false
        }
      }
    }

    return super.onTouchEvent(ev)
  }

  override fun canScrollVertically(direction: Int): Boolean = scrollEnabled

  override fun canScrollHorizontally(direction: Int): Boolean = scrollEnabled

  override fun onScrollChanged(
    horiz: Int,
    vert: Int,
    oldHoriz: Int,
    oldVert: Int,
  ) {
    super.onScrollChanged(horiz, vert, oldHoriz, oldVert)
    if (!shouldEmitOnScroll) return
    if (horiz == oldHoriz && vert == oldVert) return

    val reactContext = context as? ReactContext ?: return
    val surfaceId = UIManagerHelper.getSurfaceId(reactContext)
    val dispatcher = UIManagerHelper.getEventDispatcher(reactContext, com.facebook.react.uimanager.common.UIManagerType.FABRIC)

    val dipHorizontal = PixelUtil.toDIPFromPixel(horiz.toFloat())
    val dipVertical = PixelUtil.toDIPFromPixel(vert.toFloat())

    dispatcher?.dispatchEvent(
      OnInputScrollEvent(
        surfaceId,
        id,
        dipHorizontal,
        dipVertical,
        experimentalSynchronousEvents,
      ),
    )
  }

  override fun onSelectionChanged(
    selStart: Int,
    selEnd: Int,
  ) {
    super.onSelectionChanged(selStart, selEnd)
    selection?.onSelection(selStart, selEnd)
  }

  override fun clearFocus() {
    super.clearFocus()
    inputMethodManager?.hideSoftInputFromWindow(windowToken, 0)
  }

  override fun onFocusChanged(
    focused: Boolean,
    direction: Int,
    previouslyFocusedRect: Rect?,
  ) {
    super.onFocusChanged(focused, direction, previouslyFocusedRect)
    val context = context as ReactContext
    val surfaceId = UIManagerHelper.getSurfaceId(context)
    val dispatcher = UIManagerHelper.getEventDispatcherForReactTag(context, id)

    if (focused) {
      dispatcher?.dispatchEvent(OnInputFocusEvent(surfaceId, id, experimentalSynchronousEvents))
    } else {
      dispatcher?.dispatchEvent(OnInputBlurEvent(surfaceId, id, experimentalSynchronousEvents))
    }
  }

  override fun onTextContextMenuItem(id: Int): Boolean {
    when (id) {
      android.R.id.copy -> {
        handleCustomCopy()
        return true
      }

      // Vendored (patch 0022): Cut keeps the formatting, like Copy. The
      // default cut puts plain text on the clipboard.
      android.R.id.cut -> {
        handleCustomCut()
        return true
      }

      android.R.id.pasteAsPlainText -> {
        handlePasteAsPlainText()
        return true
      }
    }
    return super.onTextContextMenuItem(id)
  }

  private fun handlePasteAsPlainText() {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = clipboard.primaryClip ?: return
    if (clip.itemCount == 0) return

    val item = clip.getItemAt(0)
    val plainText = item.coerceToText(context).toString()
    val plainTextItem = ClipData.Item(plainText)

    handleTextPaste(plainTextItem)
  }

  private fun handleCustomCopy() {
    val start = selectionStart
    val end = selectionEnd
    val spannable = text as Spannable

    if (start < end) {
      val selectedText = spannable.subSequence(start, end) as Spannable
      val selectedHtml = EnrichedParser.toHtml(selectedText)

      val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
      val clip = ClipData.newHtmlText(EnrichedConstants.CLIPBOARD_TAG, selectedText, selectedHtml)
      clipboard.setPrimaryClip(clip)
    }
  }

  private fun handleCustomCut() {
    val start = selectionStart
    val end = selectionEnd
    if (start >= end) return
    handleCustomCopy()
    (text as? Editable)?.delete(start, end)
  }

  fun handleTextPaste(item: ClipData.Item) {
    val currentText = text as Spannable
    val start = selectionStart.coerceAtLeast(0)
    val end = selectionEnd.coerceAtLeast(0)
    val lengthBefore = currentText.length

    val pastedSpannable: Spannable =
      when {
        item.htmlText != null -> {
          val parsed = parseText(item.htmlText, pasted = true)
          // Not parsed (e.g. external HTML with the normalizer off): fall back to the plain text item
          (parsed as? Spannable)
            ?: item.text?.let { SpannableString(it.toString()) }
            ?: return
        }

        item.text != null -> {
          SpannableString(item.text.toString())
        }

        else -> {
          return
        }
      }

    val finalText = currentText.mergeSpannables(start, end, pastedSpannable, htmlStyle)
    setValue(finalText, false, keepPlace = false)

    // replacement-safe: oldLength - removed + inserted
    val insertedLength = finalText.length - (lengthBefore - (end - start))
    val pasteEnd = (start + insertedLength).coerceIn(0, finalText.length)
    setSelection(pasteEnd)

    // Update links and mentions in the newly pasted range
    val editable = text as? Editable ?: return
    parametrizedStyles?.afterTextChanged(editable, start.coerceAtMost(pasteEnd), pasteEnd)
  }

  // Vendored (patch 0010): the keyboard goes away, focus and selection stay.
  // `showSoftInputOnFocus` keeps it away when the text is tapped meanwhile.
  // Vendored (patch 0023): room under the text for a bar floating over the
  // input. Kept apart from React's own bottom padding and added to it, so a
  // style update can't wipe it. Bottom padding is what TextView keeps the
  // cursor above when it scrolls. Unlike iOS, TextView always hides text in its
  // bottom padding until it is scrolled to the end, so on Android the text
  // shows around the bar only at the end of the note.
  private var layoutPaddingBottom = 0
  private var scrollInsetBottomPx = 0

  override fun setPadding(left: Int, top: Int, right: Int, bottom: Int) {
    layoutPaddingBottom = bottom
    super.setPadding(left, top, right, bottom + scrollInsetBottomPx)
  }

  fun setScrollInsetBottom(dip: Float) {
    val px = PixelUtil.toPixelFromDIP(dip).toInt()
    if (px == scrollInsetBottomPx) return
    scrollInsetBottomPx = px
    super.setPadding(paddingLeft, paddingTop, paddingRight, layoutPaddingBottom + px)
  }

  /**
   * Vendored (patch 0023): typing an opening or closing quote or bracket over a
   * selection within one line wraps it in the pair and keeps it selected, as
   * Apple Notes does. The same rule as the web editor's wrapPairs.ts. Reached
   * from the soft keyboard (the input connection's commitText) and from a
   * hardware keyboard (onKeyDown).
   */
  fun wrapSelectionWith(typed: CharSequence): Boolean {
    val editable = text ?: return false
    val start = selectionStart
    val end = selectionEnd
    if (start < 0 || end <= start || typed.length != 1) return false
    val pair = WRAP_PAIRS[typed.toString()] ?: return false
    if (editable.subSequence(start, end).contains('\n')) return false
    // The closing half first, so the opening half doesn't move where it goes.
    editable.insert(end, pair.second)
    editable.insert(start, pair.first)
    setSelection(start + pair.first.length, end + pair.first.length)
    return true
  }

  override fun onKeyDown(
    keyCode: Int,
    event: KeyEvent,
  ): Boolean {
    // Tab / Shift+Tab on list lines nest every selected line; off a list,
    // Tab types a tab as before.
    if (keyCode == KeyEvent.KEYCODE_TAB && listStyles?.selectionHasListLine() == true) {
      if (event.isShiftPressed) outdentList() else indentList()
      return true
    }
    val typed = event.unicodeChar
    if (typed != 0 && wrapSelectionWith(String(Character.toChars(typed)))) return true
    return super.onKeyDown(keyCode, event)
  }

  fun setSoftKeyboardHidden(hidden: Boolean) {
    if (showSoftInputOnFocus == !hidden) return
    showSoftInputOnFocus = !hidden
    if (!isFocused) return
    if (hidden) {
      inputMethodManager?.hideSoftInputFromWindow(windowToken, 0)
    } else {
      inputMethodManager?.showSoftInput(this, 0)
    }
  }

  fun requestFocusProgrammatically() {
    requestFocus()
    inputMethodManager?.showSoftInput(this, 0)
    setSelection(selection?.start ?: text?.length ?: 0)
  }

  private fun normalizeHtmlIfNeeded(
    text: CharSequence,
    pasted: Boolean = false,
  ): CharSequence {
    if (!useHtmlNormalizer) return text
    val normalized =
      (
        if (pasted) {
          GumboNormalizer.normalizePastedHtml(text.toString())
        } else {
          GumboNormalizer.normalizeHtml(text.toString())
        }
      ) ?: return text

    return try {
      val parsed = EnrichedParser.fromHtml(normalized, htmlStyle, spannableFactory, linkRegex)
      parsed.trimEnd('\n')
    } catch (e: Exception) {
      Log.e(TAG, "Error parsing normalized HTML: ${e.message}")
      text
    }
  }

  private fun parseText(
    text: CharSequence,
    pasted: Boolean = false,
  ): CharSequence {
    if (if (pasted) isInternalPastedHtml(text) else isInternalHtml(text)) {
      try {
        val parsed = EnrichedParser.fromHtml(text.toString(), htmlStyle, spannableFactory, linkRegex)
        return parsed.trimEnd('\n')
      } catch (e: Exception) {
        Log.e(TAG, "Error parsing HTML: ${e.message}")
        return normalizeHtmlIfNeeded(text, pasted)
      }
    }

    return normalizeHtmlIfNeeded(text, pasted)
  }

  fun setValue(
    value: CharSequence?,
    shouldParseHtml: Boolean = true,
    keepPlace: Boolean = true,
  ) {
    if (value == null) return
    val place = if (keepPlace) currentPlace() else null

    runAsATransaction {
      val newText = if (shouldParseHtml) parseText(value) else value
      setText(newText)
      (text as? Spannable)?.let { listStyles?.validateListIntegrity(it, 0, it.length) }
      applyLineSpacing()

      observeAsyncImages()

      // Scroll to the last line of text
      if (place == null) setSelection(text?.length ?: 0)
    }
    layoutManager.invalidateLayout()
    if (place != null) {
      restorePlace(place)
    } else {
      keepingPlace?.let { viewTreeObserver.removeOnPreDrawListener(it) }
      keepingPlace = null
    }
  }

  // Vendored (patch 0031): new content keeps the caret and the view where they
  // were, as on iOS (0029): another device's edit, undo, redo, dictation.
  // Upstream puts the caret at the end and TextView then scrolls to it.
  // Places are counted in the visible text, without the zero-width spaces.
  private class Place(
    val text: String,
    val start: Int,
    val end: Int,
    val topLine: Int,
    val gap: Int,
  )

  private var keepingPlace: ViewTreeObserver.OnPreDrawListener? = null
  private var heldTopLine = 0
  private var heldGap = 0
  private var revealCaretAfter = false

  private fun currentPlace(): Place? {
    val current = text ?: return null
    val visible = visibleText(current)
    if (visible.isEmpty()) return null
    // Not drawn since the last replace: the view is still going to that place.
    if (keepingPlace != null) {
      return Place(visible, visibleIndex(current, selectionStart), visibleIndex(current, selectionEnd), heldTopLine, heldGap)
    }
    val textLayout = layout ?: return null
    val line = textLayout.getLineForVertical(scrollY)
    return Place(
      visible,
      visibleIndex(current, selectionStart),
      visibleIndex(current, selectionEnd),
      visibleIndex(current, textLayout.getLineStart(line)),
      textLayout.getLineTop(line) - scrollY,
    )
  }

  private fun restorePlace(place: Place) {
    val now = visibleText(text ?: return)
    val start = placeIn(now, place.text, place.start)
    val end = placeIn(now, place.text, place.end)
    setSelection(getActualIndex(start), getActualIndex(maxOf(start, end)))

    heldTopLine = placeIn(now, place.text, place.topLine)
    heldGap = place.gap
    revealCaretAfter = false
    if (keepingPlace != null) return
    // TextView scrolls to its caret just before it draws. This listener was
    // added later, so it runs after that and before anything is on screen.
    val listener =
      object : ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
          viewTreeObserver.removeOnPreDrawListener(this)
          keepingPlace = null
          val textLayout = layout ?: return true
          val line = textLayout.getLineForOffset(getActualIndex(heldTopLine))
          val lowest = (textLayout.height - (height - paddingTop - paddingBottom)).coerceAtLeast(0)
          scrollTo(0, (textLayout.getLineTop(line) - heldGap).coerceIn(0, lowest))
          if (revealCaretAfter) forceScrollToSelection()
          return true
        }
      }
    keepingPlace = listener
    viewTreeObserver.addOnPreDrawListener(listener)
    invalidate()
  }

  private fun visibleText(from: CharSequence): String = from.toString().replace(EnrichedConstants.ZWS_STRING, "")

  private fun visibleIndex(
    from: CharSequence,
    index: Int,
  ): Int = (0 until index.coerceIn(0, from.length)).count { from[it] != EnrichedConstants.ZWS }

  /**
   * Where a place in the old text is in the new one. Text before the first
   * change keeps its place, text after the last one moves with the length. In
   * between, the nearest line with the same words is taken.
   */
  private fun placeIn(
    after: String,
    before: String,
    index: Int,
  ): Int {
    val prefix = before.commonPrefixWith(after).length
    if (index <= prefix) return index
    val shorter = minOf(before.length, after.length)
    var suffix = 0
    while (suffix < shorter - prefix && before[before.length - 1 - suffix] == after[after.length - 1 - suffix]) suffix++
    if (index >= before.length - suffix) return after.length - (before.length - index)

    val lineStart = if (index == 0) 0 else before.lastIndexOf('\n', index - 1) + 1
    val lineEnd = before.indexOf('\n', index).let { if (it == -1) before.length else it + 1 }
    val words = before.substring(lineStart, lineEnd)
    var nearest = -1
    if (words.length > 1) {
      var found = after.indexOf(words)
      while (found != -1) {
        if (nearest == -1 || abs(found - lineStart) < abs(nearest - lineStart)) nearest = found
        found = after.indexOf(words, found + words.length)
      }
    }
    return if (nearest != -1) nearest + (index - lineStart) else minOf(index, after.length)
  }

  fun setCustomSelection(
    visibleStart: Int,
    visibleEnd: Int,
  ) {
    val actualStart = getActualIndex(visibleStart)
    val actualEnd = getActualIndex(visibleEnd)

    setSelection(actualStart, actualEnd)
    // Vendored (patch 0031): shown once the view is back in its place.
    if (keepingPlace != null) revealCaretAfter = true
  }

  // Helper: Walks through the string skipping ZWSPs to find the Nth visible character
  private fun getActualIndex(visibleIndex: Int): Int {
    val currentText = text as Spannable
    var currentVisibleCount = 0
    var actualIndex = 0

    while (actualIndex < currentText.length) {
      if (currentVisibleCount == visibleIndex) {
        return actualIndex
      }

      // If the current char is not a hidden space, it counts towards our visible index
      if (currentText[actualIndex] != EnrichedConstants.ZWS) {
        currentVisibleCount++
      }
      actualIndex++
    }

    return actualIndex
  }

  /**
   * Finds all async images in the current text and sets up listeners
   * to redraw the text layout when they finish downloading.
   */
  private fun observeAsyncImages() {
    val liveText = text ?: return

    val spans = liveText.getSpans(0, liveText.length, EnrichedInputImageSpan::class.java)

    for (span in spans) {
      span.observeAsyncDrawableLoaded(liveText)
    }
  }

  fun setAutoFocus(autoFocus: Boolean) {
    this.autoFocus = autoFocus
  }

  fun setPlaceholder(placeholder: String?) {
    if (placeholder == null) return

    hint = placeholder
  }

  fun setPlaceholderTextColor(colorInt: Int?) {
    if (colorInt == null) return

    setHintTextColor(colorInt)
  }

  fun setSelectionColor(colorInt: Int?) {
    if (colorInt == null) return

    highlightColor = colorInt
  }

  fun setCursorColor(colorInt: Int?) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val current = textCursorDrawable ?: return
      val cursorDrawable = current as? CursorDrawable ?: CursorDrawable(current)

      if (colorInt != null) {
        cursorDrawable.colorFilter = BlendModeColorFilter(colorInt, BlendMode.SRC_IN)
      } else {
        cursorDrawable.clearColorFilter()
      }

      textCursorDrawable = cursorDrawable
    }
  }

  /**
   * Vendored (patch 0028): the cursor without the space drawn under its line.
   * Android draws it as tall as the line, space included.
   */
  private inner class CursorDrawable(
    drawable: Drawable,
  ) : DrawableWrapper(drawable) {
    override fun setBounds(
      left: Int,
      top: Int,
      right: Int,
      bottom: Int,
    ) {
      super.setBounds(left, top, right, maxOf(top, bottom - spaceBelowCursor()))
    }
  }

  private fun spaceBelowCursor(): Int {
    val textLayout = layout ?: return 0
    val content = text ?: return 0
    if (blockSpacingPx == 0 || selectionStart !in 0..content.length) return 0
    val line = textLayout.getLineForOffset(selectionStart)
    val span = content.getSpans(0, content.length, EnrichedLineHeightSpan::class.java).firstOrNull()
    return span?.spaceBelow(content, textLayout.getLineStart(line), textLayout.getLineEnd(line)) ?: 0
  }

  fun setReturnKeyLabel(returnKeyLabel: String?) {
    setImeActionLabel(returnKeyLabel, EditorInfo.IME_ACTION_UNSPECIFIED)
  }

  fun setColor(colorInt: Int?) {
    if (colorInt == null) {
      setTextColor(Color.BLACK)
      return
    }

    setTextColor(colorInt)
  }

  fun setFontSize(size: Float) {
    if (size == 0f) return
    fontSizeRaw = size

    val sizeInt = ceil(pixelFromSpOrDp(size, allowFontScaling))
    fontSize = sizeInt
    setTextSize(TypedValue.COMPLEX_UNIT_PX, sizeInt)

    // This ensured that newly created spans will take the new font size into account
    htmlStyle.invalidateStyles()
    layoutManager.invalidateLayout()
    forceScrollToSelection()
  }

  fun setLineHeight(height: Float) {
    lineHeight = if (height <= 0f) null else height
    applyLineSpacing()
    layoutManager.invalidateLayout()
    forceScrollToSelection()
  }

  // Vendored (patch 0028): space drawn under headings and lists. The line
  // height span adds it, so it is never in the text.
  private var blockSpacingPx = 0

  fun setBlockSpacing(dip: Float) {
    val px = PixelUtil.toPixelFromDIP(dip).toInt()
    if (px == blockSpacingPx) return
    blockSpacingPx = px
    applyLineSpacing()
    layoutManager.invalidateLayout()
  }

  /**
   * Lays out the paragraph before the one at `offset` again. Whether a list
   * item gets space under it depends on the next line, and Android only lays
   * out the paragraph that changed.
   */
  fun relayoutParagraphBefore(offset: Int) {
    if (blockSpacingPx == 0) return
    val spannable = text as? Spannable ?: return
    val lineStart = spannable.lastIndexOf('\n', offset.coerceIn(0, spannable.length) - 1) + 1
    if (lineStart == 0) return
    val previous = spannable.lastIndexOf('\n', lineStart - 2) + 1
    val redraw = com.swmansion.enriched.common.ForceRedrawSpan()
    spannable.setSpan(redraw, previous, lineStart, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    spannable.removeSpan(redraw)
  }

  private fun applyLineSpacing() {
    val spannable = text as? Spannable ?: return
    spannable
      .getSpans(0, spannable.length, EnrichedLineHeightSpan::class.java)
      .forEach { spannable.removeSpan(it) }

    if (lineHeight == null && blockSpacingPx == 0) return
    spannable.setSpan(
      EnrichedLineHeightSpan(lineHeight ?: 0f, allowFontScaling, blockSpacingPx),
      0,
      spannable.length,
      Spannable.SPAN_INCLUSIVE_INCLUSIVE,
    )
    // Vendored (0017): the span no longer forces a re-layout by itself.
    val redraw = com.swmansion.enriched.common.ForceRedrawSpan()
    spannable.setSpan(redraw, 0, spannable.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    spannable.removeSpan(redraw)
  }

  fun setFontFamily(family: String?) {
    if (family != fontFamily) {
      fontFamily = family
      typefaceDirty = true
    }
  }

  fun setFontWeight(weight: String?) {
    val fontWeight = parseFontWeight(weight)

    if (fontWeight != fontStyle) {
      this.fontWeight = fontWeight
      typefaceDirty = true
    }
  }

  fun setFontStyle(style: String?) {
    val fontStyle = parseFontStyle(style)

    if (fontStyle != this.fontStyle) {
      this.fontStyle = fontStyle
      typefaceDirty = true
    }
  }

  fun setAutoCorrect(autoCorrect: Boolean) {
    val flagsToUnset = InputType.TYPE_TEXT_FLAG_AUTO_CORRECT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS

    val flagsToSet =
      when (autoCorrect) {
        true -> InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
        false -> InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
      }

    this.inputType = (this.inputType and flagsToUnset.inv()) or flagsToSet
  }

  fun setAutoCapitalize(flagName: String?) {
    val flag =
      when (flagName) {
        "none" -> InputType.TYPE_NULL
        "sentences" -> InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        "words" -> InputType.TYPE_TEXT_FLAG_CAP_WORDS
        "characters" -> InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        else -> InputType.TYPE_NULL
      }

    inputType = (
      inputType and
        InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS.inv() and
        InputType.TYPE_TEXT_FLAG_CAP_WORDS.inv() and
        InputType.TYPE_TEXT_FLAG_CAP_SENTENCES.inv()
    ) or if (flag == InputType.TYPE_NULL) 0 else flag
  }

  fun setLinkRegex(config: ReadableMap?) {
    val patternStr = config?.getString("pattern")
    if (patternStr == null) {
      linkRegex = Patterns.WEB_URL
      return
    }

    if (config.getBoolean("isDefault")) {
      linkRegex = Patterns.WEB_URL
      return
    }

    if (config.getBoolean("isDisabled")) {
      linkRegex = null
      return
    }

    var flags = 0
    if (config.getBoolean("caseInsensitive")) flags = flags or Pattern.CASE_INSENSITIVE
    if (config.getBoolean("dotAll")) flags = flags or Pattern.DOTALL

    try {
      linkRegex = Pattern.compile("(?s).*?($patternStr).*", flags)
    } catch (_: PatternSyntaxException) {
      Log.w(TAG, "Invalid link regex pattern: $patternStr")
      linkRegex = Patterns.WEB_URL
    }
  }

  fun setContextMenuItems(items: ReadableArray?) {
    if (items == null) {
      contextMenuItems = emptyList()
      return
    }

    val result = mutableListOf<Pair<Int, String>>()
    for (i in 0 until items.size()) {
      val item = items.getMap(i) ?: continue
      val text = item.getString("text") ?: continue
      result.add(Pair(i, text))
    }

    contextMenuItems = result
  }

  override fun startActionMode(
    callback: ActionMode.Callback?,
    type: Int,
  ): ActionMode? {
    if (contextMenuItems.isEmpty()) {
      return super.startActionMode(callback, type)
    }

    val wrappedCallback =
      object : ActionMode.Callback2() {
        override fun onCreateActionMode(
          mode: ActionMode,
          menu: Menu,
        ): Boolean {
          val result = callback?.onCreateActionMode(mode, menu) ?: false
          for ((index, text) in contextMenuItems) {
            menu.add(Menu.NONE, CONTEXT_MENU_ITEM_ID + index, Menu.NONE, text)
          }

          return result
        }

        override fun onPrepareActionMode(
          mode: ActionMode,
          menu: Menu,
        ) = callback?.onPrepareActionMode(mode, menu) ?: false

        override fun onActionItemClicked(
          mode: ActionMode,
          menuItem: MenuItem,
        ): Boolean {
          val itemId = menuItem.itemId
          if (itemId < CONTEXT_MENU_ITEM_ID) {
            return callback?.onActionItemClicked(mode, menuItem) ?: false
          }

          val selStart = selection?.start ?: 0
          val selEnd = selection?.end ?: 0
          val itemText = contextMenuItems.getOrNull(itemId - CONTEXT_MENU_ITEM_ID)?.second ?: return false
          emitContextMenuItemPressEvent(itemText)
          mode.finish()
          post {
            // Ensures selection is not lost after the action mode is finished
            if (selStart in 0..selEnd) {
              setSelection(selStart, selEnd)
            }
          }
          return true
        }

        override fun onDestroyActionMode(mode: ActionMode) {
          callback?.onDestroyActionMode(mode)
        }
      }

    return super.startActionMode(wrappedCallback, type)
  }

  private fun emitContextMenuItemPressEvent(itemText: String) {
    val start = selection?.start ?: return
    val end = selection.end
    val styleState = spanState?.getStyleStatePayload() ?: return
    val currentText = text ?: return
    val selectedText = currentText.subSequence(start, end).toString().replace(EnrichedConstants.ZWS_STRING, "")

    val visibleStart = start - currentText.zwsCountBefore(start)
    val visibleEnd = end - currentText.zwsCountBefore(end)

    val reactContext = context as ReactContext
    val surfaceId = UIManagerHelper.getSurfaceId(reactContext)
    val dispatcher = UIManagerHelper.getEventDispatcherForReactTag(reactContext, id)
    dispatcher?.dispatchEvent(
      OnContextMenuItemPressEvent(
        surfaceId,
        id,
        itemText,
        selectedText,
        visibleStart,
        visibleEnd,
        styleState,
        experimentalSynchronousEvents,
      ),
    )
  }

  // https://github.com/facebook/react-native/blob/36df97f500aa0aa8031098caf7526db358b6ddc1/packages/react-native/ReactAndroid/src/main/java/com/facebook/react/views/textinput/ReactEditText.kt#L283C2-L284C1
  // After the text changes inside an EditText, TextView checks if a layout() has been requested.
  // If it has, it will not scroll the text to the end of the new text inserted, but wait for the
  // next layout() to be called. However, we do not perform a layout() after a requestLayout(), so
  // we need to override isLayoutRequested to force EditText to scroll to the end of the new text
  // immediately.
  override fun isLayoutRequested(): Boolean = false

  fun afterUpdateTransaction() {
    updateTypeface()
    updateDefaultValue()
  }

  fun setDefaultValue(value: CharSequence?) {
    defaultValue = value
    defaultValueDirty = true
  }

  fun shouldBlurOnReturn(): Boolean = submitBehavior == "blurAndSubmit"

  fun shouldSubmitOnReturn(): Boolean = submitBehavior == "submit" || submitBehavior == "blurAndSubmit"

  private fun updateDefaultValue() {
    if (!defaultValueDirty) return

    defaultValueDirty = false
    setValue(defaultValue ?: "")
  }

  private fun updateTypeface() {
    if (!typefaceDirty) return
    typefaceDirty = false

    val newTypeface = applyStyles(typeface, fontStyle, fontWeight, fontFamily, context.assets)
    typeface = newTypeface
    paint.typeface = newTypeface

    layoutManager.invalidateLayout()
  }

  internal fun toggleStyle(
    name: String,
    ancestorListStyles: List<List<String>>? = null,
  ) {
    when (name) {
      EnrichedSpans.BOLD -> inlineStyles?.toggleStyle(EnrichedSpans.BOLD)
      EnrichedSpans.ITALIC -> inlineStyles?.toggleStyle(EnrichedSpans.ITALIC)
      EnrichedSpans.UNDERLINE -> inlineStyles?.toggleStyle(EnrichedSpans.UNDERLINE)
      EnrichedSpans.STRIKETHROUGH -> inlineStyles?.toggleStyle(EnrichedSpans.STRIKETHROUGH)
      EnrichedSpans.INLINE_CODE -> inlineStyles?.toggleStyle(EnrichedSpans.INLINE_CODE)
      EnrichedSpans.H1 -> paragraphStyles?.toggleStyle(EnrichedSpans.H1)
      EnrichedSpans.H2 -> paragraphStyles?.toggleStyle(EnrichedSpans.H2)
      EnrichedSpans.H3 -> paragraphStyles?.toggleStyle(EnrichedSpans.H3)
      EnrichedSpans.H4 -> paragraphStyles?.toggleStyle(EnrichedSpans.H4)
      EnrichedSpans.H5 -> paragraphStyles?.toggleStyle(EnrichedSpans.H5)
      EnrichedSpans.H6 -> paragraphStyles?.toggleStyle(EnrichedSpans.H6)
      EnrichedSpans.CODE_BLOCK -> paragraphStyles?.toggleStyle(EnrichedSpans.CODE_BLOCK)
      EnrichedSpans.BLOCK_QUOTE -> paragraphStyles?.toggleStyle(EnrichedSpans.BLOCK_QUOTE)
      EnrichedSpans.ORDERED_LIST -> listStyles?.toggleStyle(EnrichedSpans.ORDERED_LIST, ancestorListStyles)
      EnrichedSpans.UNORDERED_LIST -> listStyles?.toggleStyle(EnrichedSpans.UNORDERED_LIST, ancestorListStyles)
      EnrichedSpans.CHECKBOX_LIST -> listStyles?.toggleStyle(EnrichedSpans.CHECKBOX_LIST, ancestorListStyles)
      EnrichedSpans.DASHED_LIST -> listStyles?.toggleStyle(EnrichedSpans.DASHED_LIST, ancestorListStyles)
      else -> Log.w(TAG, "Unknown style: $name")
    }

    layoutManager.invalidateLayout()
  }

  private fun removeStyle(
    name: String,
    start: Int,
    end: Int,
  ): Boolean {
    val removed =
      when (name) {
        EnrichedSpans.BOLD -> inlineStyles?.removeStyle(EnrichedSpans.BOLD, start, end)
        EnrichedSpans.ITALIC -> inlineStyles?.removeStyle(EnrichedSpans.ITALIC, start, end)
        EnrichedSpans.UNDERLINE -> inlineStyles?.removeStyle(EnrichedSpans.UNDERLINE, start, end)
        EnrichedSpans.STRIKETHROUGH -> inlineStyles?.removeStyle(EnrichedSpans.STRIKETHROUGH, start, end)
        EnrichedSpans.INLINE_CODE -> inlineStyles?.removeStyle(EnrichedSpans.INLINE_CODE, start, end)
        EnrichedSpans.H1 -> paragraphStyles?.removeStyle(EnrichedSpans.H1, start, end)
        EnrichedSpans.H2 -> paragraphStyles?.removeStyle(EnrichedSpans.H2, start, end)
        EnrichedSpans.H3 -> paragraphStyles?.removeStyle(EnrichedSpans.H3, start, end)
        EnrichedSpans.H4 -> paragraphStyles?.removeStyle(EnrichedSpans.H4, start, end)
        EnrichedSpans.H5 -> paragraphStyles?.removeStyle(EnrichedSpans.H5, start, end)
        EnrichedSpans.H6 -> paragraphStyles?.removeStyle(EnrichedSpans.H6, start, end)
        EnrichedSpans.CODE_BLOCK -> paragraphStyles?.removeStyle(EnrichedSpans.CODE_BLOCK, start, end)
        EnrichedSpans.BLOCK_QUOTE -> paragraphStyles?.removeStyle(EnrichedSpans.BLOCK_QUOTE, start, end)
        EnrichedSpans.ORDERED_LIST -> listStyles?.removeStyle(EnrichedSpans.ORDERED_LIST, start, end)
        EnrichedSpans.UNORDERED_LIST -> listStyles?.removeStyle(EnrichedSpans.UNORDERED_LIST, start, end)
        EnrichedSpans.CHECKBOX_LIST -> listStyles?.removeStyle(EnrichedSpans.CHECKBOX_LIST, start, end)
        EnrichedSpans.DASHED_LIST -> listStyles?.removeStyle(EnrichedSpans.DASHED_LIST, start, end)
        EnrichedSpans.LINK -> parametrizedStyles?.removeStyle(EnrichedSpans.LINK, start, end)
        EnrichedSpans.IMAGE -> parametrizedStyles?.removeStyle(EnrichedSpans.IMAGE, start, end)
        EnrichedSpans.MENTION -> parametrizedStyles?.removeStyle(EnrichedSpans.MENTION, start, end)
        else -> false
      }

    return removed == true
  }

  private fun getTargetRange(name: String): Pair<Int, Int> {
    val result =
      when (name) {
        EnrichedSpans.BOLD -> inlineStyles?.getStyleRange()
        EnrichedSpans.ITALIC -> inlineStyles?.getStyleRange()
        EnrichedSpans.UNDERLINE -> inlineStyles?.getStyleRange()
        EnrichedSpans.STRIKETHROUGH -> inlineStyles?.getStyleRange()
        EnrichedSpans.INLINE_CODE -> inlineStyles?.getStyleRange()
        EnrichedSpans.H1 -> paragraphStyles?.getStyleRange()
        EnrichedSpans.H2 -> paragraphStyles?.getStyleRange()
        EnrichedSpans.H3 -> paragraphStyles?.getStyleRange()
        EnrichedSpans.H4 -> paragraphStyles?.getStyleRange()
        EnrichedSpans.H5 -> paragraphStyles?.getStyleRange()
        EnrichedSpans.H6 -> paragraphStyles?.getStyleRange()
        EnrichedSpans.CODE_BLOCK -> paragraphStyles?.getStyleRange()
        EnrichedSpans.BLOCK_QUOTE -> paragraphStyles?.getStyleRange()
        EnrichedSpans.ORDERED_LIST -> listStyles?.getStyleRange()
        EnrichedSpans.UNORDERED_LIST -> listStyles?.getStyleRange()
        EnrichedSpans.CHECKBOX_LIST -> listStyles?.getStyleRange()
        EnrichedSpans.DASHED_LIST -> listStyles?.getStyleRange()
        EnrichedSpans.LINK -> parametrizedStyles?.getStyleRange()
        EnrichedSpans.IMAGE -> parametrizedStyles?.getStyleRange()
        EnrichedSpans.MENTION -> parametrizedStyles?.getStyleRange()
        else -> Pair(0, 0)
      }

    return result ?: Pair(0, 0)
  }

  private fun verifyStyle(name: String): Boolean {
    val mergingConfig = EnrichedSpans.getMergingConfigForStyle(name, htmlStyle) ?: return true
    val conflictingStyles = mergingConfig.conflictingStyles
    val blockingStyles = mergingConfig.blockingStyles
    val isEnabling = spanState?.getStart(name) == null
    if (!isEnabling) return true

    for (style in blockingStyles) {
      if (spanState?.getStart(style) != null) {
        spanState.setStart(name, null)
        return false
      }
    }

    for (style in conflictingStyles) {
      val start = selection?.start ?: 0
      val end = selection?.end ?: 0
      val lengthBefore = text?.length ?: 0

      runAsATransaction {
        val targetRange = getTargetRange(name)
        val removed = removeStyle(style, targetRange.first, targetRange.second)
        if (removed) {
          spanState?.setStart(style, null)
        }

        // We might have removed a conflicting list span when toggling e.g. a heading style,
        // so we need to validate the nested list structure. If the style we are toggling
        // is a list style itself, the list integrity check will be run after the toggle,
        // as we don't want to intercept that flow
        if (removed && EnrichedSpans.listSpans.containsKey(style) && !EnrichedSpans.listSpans.containsKey(name)) {
          (text as? Spannable)?.let { listStyles?.validateListIntegrity(it, targetRange.first, targetRange.second) }
        }
      }

      val lengthAfter = text?.length ?: 0
      val charactersRemoved = lengthBefore - lengthAfter
      val finalEnd =
        if (charactersRemoved > 0) {
          (end - charactersRemoved).coerceAtLeast(0)
        } else {
          end
        }

      val finalStart = start.coerceAtLeast(0).coerceAtMost(finalEnd)
      selection?.onSelection(finalStart, finalEnd)
    }

    return true
  }

  fun verifyAndToggleStyle(name: String) {
    // capture the current list ancestors, as that data might be removed if
    // it's a conflicting style
    val currentAncestorListStyles = getCurrentAncestorListStylesIfApplicable(name)

    val isValid = verifyStyle(name)
    if (!isValid) return

    val (rangeStart, rangeEnd) = getTargetRange(name)

    runAsATransaction {
      toggleStyle(name, currentAncestorListStyles)
    }

    parametrizedStyles?.onStyleToggled(name, rangeStart, rangeEnd)
  }

  fun toggleCheckboxListItem(checked: Boolean) {
    // capture the current list ancestors, as that data might be removed if
    // it's a conflicting style
    val currentAncestorListStyles = getCurrentAncestorListStylesIfApplicable(EnrichedSpans.CHECKBOX_LIST)

    val isValid = verifyStyle(EnrichedSpans.CHECKBOX_LIST)
    if (!isValid) return

    runAsATransaction {
      listStyles?.toggleCheckboxListStyle(checked, currentAncestorListStyles)
    }
  }

  private fun getCurrentAncestorListStylesIfApplicable(name: String): List<List<String>>? {
    if (!EnrichedSpans.listSpans.containsKey(name)) return null

    val (start, end) = listStyles?.getStyleRange() ?: return null
    return listStyles?.getCurrentAncestorListStyles(start, end)
  }

  fun indentList() {
    runAsATransaction {
      listStyles?.indentList()
    }

    layoutManager.invalidateLayout()
  }

  fun outdentList() {
    runAsATransaction {
      listStyles?.outdentList()
    }

    layoutManager.invalidateLayout()
  }

  // Vendored (patch 0014): tick or untick the caret's checklist item.
  fun toggleChecked() {
    runAsATransaction {
      listStyles?.toggleChecked()
    }
  }

  // Vendored (patch 0008): swipe-to-indent. (x, y) is in this view's own
  // coordinates, in dp as React Native sends them. getOffsetForPosition
  // accounts for padding and scroll; the line check stops a point below the
  // last line, or between paragraphs' padding, from snapping to a character.
  // The selection is not touched, so the keyboard is not raised.
  fun nestListAt(
    xDp: Float,
    yDp: Float,
    increasing: Boolean,
  ) {
    val density = resources.displayMetrics.density
    nestListAtPx(xDp * density, yDp * density, increasing)
  }

  private fun nestListAtPx(
    x: Float,
    y: Float,
    increasing: Boolean,
  ) {
    val textLayout = layout ?: return
    val localY = y - totalPaddingTop + scrollY
    if (localY < 0 || localY > textLayout.height) return
    val offset = getOffsetForPosition(x, y)
    if (offset < 0) return

    runAsATransaction {
      listStyles?.nestListAt(offset, increasing)
    }

    layoutManager.invalidateLayout()
  }

  fun addLink(
    start: Int,
    end: Int,
    text: String,
    url: String,
  ) {
    val isValid = verifyStyle(EnrichedSpans.LINK)
    if (!isValid) return

    parametrizedStyles?.setLinkSpan(getActualIndex(start), getActualIndex(end), text, url)
  }

  fun removeLink(
    start: Int,
    end: Int,
  ) {
    parametrizedStyles?.removeLinkSpans(getActualIndex(start), getActualIndex(end))
  }

  fun addImage(
    src: String,
    width: Float,
    height: Float,
  ) {
    val isValid = verifyStyle(EnrichedSpans.IMAGE)
    if (!isValid) return

    parametrizedStyles?.setImageSpan(src, width, height)
    layoutManager.invalidateLayout()
  }

  fun startMention(indicator: String) {
    val isValid = verifyStyle(EnrichedSpans.MENTION)
    if (!isValid) return

    parametrizedStyles?.startMention(indicator)
  }

  fun addMention(
    indicator: String,
    text: String,
    attributes: Map<String, String>,
  ) {
    val isValid = verifyStyle(EnrichedSpans.MENTION)
    if (!isValid) return

    parametrizedStyles?.setMentionSpan(text, indicator, attributes)
  }

  fun setTextAlignment(alignment: String) {
    runAsATransaction {
      alignmentStyles?.setAlignment(alignment)
    }
    selection?.validateStyles()
  }

  fun setStyle(styleJSON: String) {
    val isValid = verifyStyle(EnrichedSpans.CUSTOM_STYLE)
    if (!isValid) return

    runAsATransaction {
      customStyles?.setStyle(styleJSON)
    }
    layoutManager.invalidateLayout()
  }

  /**
   * Replace the content with `value` only if the plain text -- as onChangeText
   * reports it, zero-width spaces removed -- still equals `expected`.
   *
   * WHY: a JS `setValue` lands here asynchronously (measured 0.86 s after the
   * app decided), and overwrote whatever the person typed in between. Commands
   * and keystrokes both run on this UI thread, one at a time, so a check and
   * a replace inside one command cannot be interleaved with typing.
   *
   * The answer is dispatched BEFORE the replace, so it reaches JS ahead of the
   * replace's change events. Before replacing, the keyboard's open
   * composition is dropped and the IME restarted: Gboard would otherwise keep
   * a stale composing word and re-apply it over the new text.
   */
  fun setValueIfText(
    value: String,
    expected: String,
    requestId: Int,
  ) {
    val current = text?.toString()?.replace(Regex(EnrichedConstants.ZWS_STRING), "") ?: ""
    val applied = current == expected

    val reactContext = context as ReactContext
    val surfaceId = UIManagerHelper.getSurfaceId(reactContext)
    val dispatcher = UIManagerHelper.getEventDispatcherForReactTag(reactContext, id)
    dispatcher?.dispatchEvent(OnSetValueResultEvent(surfaceId, id, requestId, applied, experimentalSynchronousEvents))
    if (!applied) return

    (text as? Spannable)?.let { BaseInputConnection.removeComposingSpans(it) }
    setValue(value)
    inputMethodManager?.restartInput(this)
  }

  fun requestHTML(requestId: Int) {
    val html =
      try {
        EnrichedParser.toHtmlWithDefault(text)
      } catch (_: Exception) {
        null
      }

    val reactContext = context as ReactContext
    val surfaceId = UIManagerHelper.getSurfaceId(reactContext)
    val dispatcher = UIManagerHelper.getEventDispatcherForReactTag(reactContext, id)
    dispatcher?.dispatchEvent(OnRequestHtmlResultEvent(surfaceId, id, requestId, html, experimentalSynchronousEvents))
  }

  // Sometimes setting up style triggers many changes in sequence
  // Eg. removing conflicting styles -> changing text -> applying spans
  // In such scenario we want to prevent from handling side effects (eg. onTextChanged)
  fun runAsATransaction(block: () -> Unit) {
    try {
      isDuringTransaction = true
      block()
    } finally {
      isDuringTransaction = false
    }
  }

  fun usesLocalePreferredLineHeight(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && isLocalePreferredLineHeightForMinimumUsed

  private fun forceScrollToSelection() {
    val textLayout = layout ?: return
    val cursorOffset = selectionStart
    if (cursorOffset <= 0) return

    val selectedLineIndex = textLayout.getLineForOffset(cursorOffset)
    val selectedLineTop = textLayout.getLineTop(selectedLineIndex)
    val selectedLineBottom = textLayout.getLineBottom(selectedLineIndex)
    val visibleTextHeight = height - paddingTop - paddingBottom

    if (visibleTextHeight <= 0) return

    val visibleTop = scrollY
    val visibleBottom = scrollY + visibleTextHeight
    var targetScrollY = scrollY

    if (selectedLineTop < visibleTop) {
      targetScrollY = selectedLineTop
    } else if (selectedLineBottom > visibleBottom) {
      targetScrollY = selectedLineBottom - visibleTextHeight
    }

    val maxScrollY = (textLayout.height - visibleTextHeight).coerceAtLeast(0)
    targetScrollY = targetScrollY.coerceIn(0, maxScrollY)
    scrollTo(scrollX, targetScrollY)
  }

  private fun isHeadingBold(
    style: HtmlStyle,
    span: EnrichedInputSpan,
  ): Boolean =
    when (span) {
      is EnrichedInputH1Span -> style.h1Bold
      is EnrichedInputH2Span -> style.h2Bold
      is EnrichedInputH3Span -> style.h3Bold
      is EnrichedInputH4Span -> style.h4Bold
      is EnrichedInputH5Span -> style.h5Bold
      is EnrichedInputH6Span -> style.h6Bold
      else -> false
    }

  private fun shouldRemoveBoldFromHeading(
    span: EnrichedInputSpan,
    prevStyle: HtmlStyle,
    nextStyle: HtmlStyle,
  ): Boolean {
    val wasBold = isHeadingBold(prevStyle, span)
    val isNowBold = isHeadingBold(nextStyle, span)

    return !wasBold && isNowBold
  }

  private fun reApplyHtmlStyleForSpans(
    previousHtmlStyle: HtmlStyle,
    nextHtmlStyle: HtmlStyle,
  ) {
    val spannable = text as? Spannable ?: return
    if (spannable.isEmpty()) return

    var shouldEmitStateChange = false

    runAsATransaction {
      val spans = spannable.getSpans(0, spannable.length, EnrichedInputSpan::class.java)
      for (span in spans) {
        if (!span.dependsOnHtmlStyle) continue

        val start = spannable.getSpanStart(span)
        val end = spannable.getSpanEnd(span)
        val flags = spannable.getSpanFlags(span)

        if (start == -1 || end == -1) continue

        // Check if we need to remove explicit bold spans
        if (shouldRemoveBoldFromHeading(span, previousHtmlStyle, nextHtmlStyle)) {
          val isRemoved = removeStyle(EnrichedSpans.BOLD, start, end)
          if (isRemoved) shouldEmitStateChange = true
        }

        spannable.removeSpan(span)
        val newSpan = span.rebuildWithStyle(htmlStyle)
        spannable.setSpan(newSpan, start, end, EnrichedSpanFlags.forSpan(newSpan, flags))
      }

      if (shouldEmitStateChange) {
        selection?.validateStyles()
      }
    }
    layoutManager.invalidateLayout()
    forceScrollToSelection()
  }

  override fun onAttachedToWindow() {
    super.onAttachedToWindow()

    // https://github.com/facebook/react-native/blob/36df97f500aa0aa8031098caf7526db358b6ddc1/packages/react-native/ReactAndroid/src/main/java/com/facebook/react/views/textinput/ReactEditText.kt#L946
    // setTextIsSelectable internally calls setText(), which fires afterTextChanged that should be marked as a transaction to avoid unwanted side effects
    runAsATransaction { super.setTextIsSelectable(true) }

    if (autoFocus && !didAttachToWindow) {
      requestFocusProgrammatically()
    }

    didAttachToWindow = true
  }

  companion object {
    // Room for a three-digit list number, inside the 24 dp note margin.
    private const val MARKER_OVERHANG_DP = 20f

    const val TAG = "EnrichedTextInputView"
    private const val CONTEXT_MENU_ITEM_ID = 10000
    const val DEFAULT_IME_ACTION_LABEL = "DONE"
  }
}

/** Either half of a pair, mapped to the pair (patch 0023). */
private val WRAP_PAIRS: Map<String, Pair<String, String>> =
  listOf(
    "\"" to "\"",
    "'" to "'",
    "(" to ")",
    "[" to "]",
    "{" to "}",
    "\u201C" to "\u201D",
    "\u2018" to "\u2019",
  ).flatMap { listOf(it.first to it, it.second to it) }.toMap()
