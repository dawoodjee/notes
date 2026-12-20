package com.swmansion.enriched.textinput.styles

import android.text.Editable
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import com.swmansion.enriched.common.EnrichedConstants
import com.swmansion.enriched.common.EnrichedSpanFlags
import com.swmansion.enriched.common.spans.interfaces.EnrichedListSpan
import com.swmansion.enriched.textinput.EnrichedTextInputView
import com.swmansion.enriched.textinput.spans.EnrichedInputCheckboxListSpan
import com.swmansion.enriched.textinput.spans.EnrichedInputDashedListSpan
import com.swmansion.enriched.textinput.spans.EnrichedInputOrderedListSpan
import com.swmansion.enriched.textinput.spans.EnrichedInputUnorderedListSpan
import com.swmansion.enriched.textinput.spans.EnrichedSpans
import com.swmansion.enriched.textinput.utils.animateTick
import com.swmansion.enriched.textinput.utils.MAX_LIST_INDENT
import com.swmansion.enriched.textinput.utils.getListCompoundRanges
import com.swmansion.enriched.textinput.utils.getParagraphBounds
import com.swmansion.enriched.textinput.utils.getParagraphListSpan
import com.swmansion.enriched.textinput.utils.getSafeSpanBoundaries
import com.swmansion.enriched.textinput.utils.missingAncestors
import com.swmansion.enriched.textinput.utils.repairListChains
import com.swmansion.enriched.textinput.utils.safelyInsertZWS
import com.swmansion.enriched.textinput.utils.safelyRemoveZWS
import com.swmansion.enriched.textinput.utils.setAncestorListStyles

class ListStyles(
  private val view: EnrichedTextInputView,
) {
  private fun <T> getPreviousParagraphSpan(
    spannable: Spannable,
    s: Int,
    type: Class<T>,
  ): T? {
    if (s <= 0) return null

    val (previousParagraphStart, previousParagraphEnd) = spannable.getParagraphBounds(s - 1)
    val spans = spannable.getSpans(previousParagraphStart, previousParagraphEnd, type)

    if (spans.isNotEmpty()) {
      return spans.last()
    }

    return null
  }

  private fun getParagraphAncestorListStyles(
    spannable: Spannable,
    start: Int,
    end: Int,
  ): List<String>? = spannable.getParagraphListSpan(start, end)?.ancestorListStyles

  private fun getOrderedListIndex(
    spannable: Spannable,
    s: Int,
    depth: Int,
  ): Int {
    var paragraphStart = s

    while (paragraphStart > 0) {
      val (prevStart, prevEnd) = spannable.getParagraphBounds(paragraphStart - 1)
      val prevDepth = getParagraphAncestorListStyles(spannable, prevStart, prevEnd)?.size ?: 0

      if (prevDepth < depth) break

      if (prevDepth == depth) {
        val previousOrderedSpan = spannable.getSpans(prevStart, prevEnd, EnrichedInputOrderedListSpan::class.java).lastOrNull()
        return (previousOrderedSpan?.getListIndex() ?: 0) + 1
      }

      paragraphStart = prevStart
    }

    return 1
  }

  private fun setSpan(
    spannable: Spannable,
    name: String,
    start: Int,
    end: Int,
    isChecked: Boolean? = false,
    ancestorListStyles: List<String> = emptyList(),
  ) {
    val (safeStart, safeEnd) = spannable.getSafeSpanBoundaries(start, end)

    when (name) {
      EnrichedSpans.UNORDERED_LIST -> {
        val span = EnrichedInputUnorderedListSpan(view.htmlStyle, ancestorListStyles)
        spannable.setSpan(span, safeStart, safeEnd, EnrichedSpanFlags.forSpan(span))
      }

      EnrichedSpans.DASHED_LIST -> {
        val span = EnrichedInputDashedListSpan(view.htmlStyle, ancestorListStyles)
        spannable.setSpan(span, safeStart, safeEnd, EnrichedSpanFlags.forSpan(span))
      }

      EnrichedSpans.ORDERED_LIST -> {
        val index = getOrderedListIndex(spannable, safeStart, ancestorListStyles.size)
        val span = EnrichedInputOrderedListSpan(index, view.htmlStyle, ancestorListStyles)
        spannable.setSpan(span, safeStart, safeEnd, EnrichedSpanFlags.forSpan(span))
      }

      EnrichedSpans.CHECKBOX_LIST -> {
        val span = EnrichedInputCheckboxListSpan(isChecked ?: false, view.htmlStyle, ancestorListStyles)
        spannable.setSpan(span, safeStart, safeEnd, EnrichedSpanFlags.forSpan(span))

        // Invalidate layout to update checkbox drawing in case checkbox is bigger than line height
        view.layoutManager.invalidateLayout()
      }
    }
  }

  private fun <T> removeSpansForRange(
    spannable: Spannable,
    start: Int,
    end: Int,
    clazz: Class<T>,
  ): Boolean {
    val ssb = spannable as SpannableStringBuilder
    val spans = ssb.getSpans(start, end, clazz)
    if (spans.isEmpty()) return false

    for (span in spans) {
      ssb.removeSpan(span)
    }

    ssb.safelyRemoveZWS(start, end)
    return true
  }

  fun updateOrderedListIndexes(
    text: Spannable,
    position: Int,
  ) {
    val spans = text.getSpans(position + 1, text.length, EnrichedInputOrderedListSpan::class.java)
    val sortedSpans = spans.sortedBy { text.getSpanStart(it) }
    for (span in sortedSpans) {
      val spanStart = text.getSpanStart(span)
      val index = getOrderedListIndex(text, spanStart, span.depth)
      span.setListIndex(index)
    }
  }

  fun validateListIntegrity(
    spannable: Spannable,
    start: Int,
    end: Int,
  ) {
    var repairedFrom: Int? = null

    for ((compoundStart, compoundEnd) in spannable.getListCompoundRanges(start, end)) {
      if (spannable.repairListChains(compoundStart, compoundEnd)) {
        repairedFrom = repairedFrom ?: compoundStart
      }
    }

    if (repairedFrom == null) return

    updateOrderedListIndexes(spannable, (repairedFrom - 1).coerceAtLeast(0))
    view.selection?.validateStyles()
    view.layoutManager.invalidateLayout()
  }

  fun getCurrentAncestorListStyles(
    start: Int,
    end: Int,
  ): List<List<String>> {
    val spannable = view.text as? Spannable ?: return emptyList()
    var paragraphStart = start
    return spannable.substring(start, end).split("\n").map { paragraph ->
      val paragraphEnd = paragraphStart + paragraph.length
      val ancestorListStyles = getParagraphAncestorListStyles(spannable, paragraphStart, paragraphEnd) ?: emptyList()
      paragraphStart = paragraphEnd + 1
      ancestorListStyles
    }
  }

  private fun toggleStyle(
    name: String,
    checkboxState: Boolean?,
    ancestorListStyles: List<List<String>>? = null,
  ) {
    if (view.selection == null) return
    val config = EnrichedSpans.listSpans[name] ?: return
    val spannable = view.text as SpannableStringBuilder
    val (start, end) = view.selection.getParagraphSelection()
    val styleStart = view.spanState?.getStart(name)

    if (styleStart != null) {
      view.spanState.setStart(name, null)
      removeSpansForRange(spannable, start, end, config.clazz)
      validateListIntegrity(spannable, start, end)
      view.selection.validateStyles()

      return
    }

    if (start == end) {
      val wasInserted = spannable.safelyInsertZWS(start)
      val shift = if (wasInserted) 1 else 0

      view.spanState?.setStart(name, start + shift)
      removeSpansForRange(spannable, start, end, config.clazz)
      setSpan(spannable, name, start, end + shift, checkboxState, ancestorListStyles?.getOrNull(0) ?: emptyList())
      validateListIntegrity(spannable, start, end + shift)

      return
    }

    var currentStart = start
    val paragraphs = spannable.substring(start, end).split("\n")
    removeSpansForRange(spannable, start, end, config.clazz)

    for ((index, paragraph) in paragraphs.withIndex()) {
      val wasInserted = spannable.safelyInsertZWS(currentStart)
      val shift = if (wasInserted) 1 else 0
      val currentEnd = currentStart + paragraph.length + shift
      setSpan(spannable, name, currentStart, currentEnd, checkboxState, ancestorListStyles?.getOrNull(index) ?: emptyList())

      // Safely jump exactly 1 character over the '\n' to the next line
      currentStart = currentEnd + 1
    }

    view.spanState?.setStart(name, currentStart)
    validateListIntegrity(spannable, start, (currentStart - 1).coerceAtLeast(start))
  }

  fun toggleStyle(
    name: String,
    ancestorListStyles: List<List<String>>? = null,
  ) {
    toggleStyle(name, false, ancestorListStyles)
  }

  fun toggleCheckboxListStyle(
    checked: Boolean,
    ancestorListStyles: List<List<String>>? = null,
  ) {
    toggleStyle(EnrichedSpans.CHECKBOX_LIST, checked, ancestorListStyles)
  }

  // The end of the list lines right below a paragraph that are deeper than it.
  private fun endOfSubItems(
    spannable: Spannable,
    paragraphEnd: Int,
  ): Int {
    val (ownStart, ownEnd) = spannable.getParagraphBounds(paragraphEnd)
    val depth = spannable.getParagraphListSpan(ownStart, ownEnd)?.depth ?: return paragraphEnd
    var end = paragraphEnd
    while (end < spannable.length) {
      val (nextStart, nextEnd) = spannable.getParagraphBounds(end + 1)
      val next = spannable.getParagraphListSpan(nextStart, nextEnd) ?: break
      if (next.depth <= depth) break
      end = nextEnd
    }
    return end
  }

  private fun modifyListNesting(
    increasing: Boolean,
    range: Pair<Int, Int>? = null,
  ) {
    val spannable = view.text as? SpannableStringBuilder ?: return
    val (start, ownEnd) = range ?: view.selection?.getParagraphSelection() ?: return
    val end = endOfSubItems(spannable, ownEnd)

    var moved = false
    var nextParagraphStart = start
    for (paragraph in spannable.substring(start, end).split("\n")) {
      val paragraphStart = nextParagraphStart
      val paragraphEnd = paragraphStart + paragraph.length
      nextParagraphStart = paragraphEnd + 1

      // Vendored (patch 0012): sub-items move with their parent, or not at all
      if (paragraphStart > ownEnd && !moved) break
      moved = false

      val span = spannable.getParagraphListSpan(paragraphStart, paragraphEnd) ?: continue
      val newAncestorListStyles =
        if (increasing) {
          // We look at the line before, to inherit the parent list's chain
          val prevChain =
            if (paragraphStart == 0) {
              null
            } else {
              val (prevStart, prevEnd) = spannable.getParagraphBounds(paragraphStart - 1)
              spannable.getParagraphListSpan(prevStart, prevEnd)?.listChain
            }
          val chainSize = span.depth + 1
          if (chainSize > MAX_LIST_INDENT) continue

          if (prevChain == null) {
            // Vendored (patch 0012): the first item of a list
            missingAncestors(chainSize)
          } else {
            if (prevChain.size < chainSize) continue
            prevChain.take(chainSize)
          }
        } else {
          if (span.ancestorListStyles.isEmpty()) continue
          span.ancestorListStyles.dropLast(1)
        }

      spannable.setAncestorListStyles(span, newAncestorListStyles)
      moved = true
    }

    updateOrderedListIndexes(spannable, (start - 1).coerceAtLeast(0))
    validateListIntegrity(spannable, start, end)
    view.selection?.validateStyles()
    view.layoutManager.invalidateLayout()
  }

  fun indentList() {
    modifyListNesting(increasing = true)
  }

  fun outdentList() {
    modifyListNesting(increasing = false)
  }

  // Vendored (patch 0014): the same change a tap on the circle makes.
  fun toggleChecked() {
    val spannable = view.text as? SpannableStringBuilder ?: return
    val (start, end) = spannable.getParagraphBounds(view.selectionStart)
    val span = spannable.getParagraphListSpan(start, end) as? EnrichedInputCheckboxListSpan ?: return
    val spanStart = spannable.getSpanStart(span)
    val spanEnd = spannable.getSpanEnd(span)
    val flags = spannable.getSpanFlags(span)
    span.isChecked = !span.isChecked
    spannable.removeSpan(span)
    spannable.setSpan(span, spanStart, spanEnd, EnrichedSpanFlags.forSpan(span, flags))
    view.animateTick(span)
  }

  // Vendored (patch 0008): the paragraph at `offset`, not the selection's.
  fun nestListAt(
    offset: Int,
    increasing: Boolean,
  ) {
    val spannable = view.text as? SpannableStringBuilder ?: return
    if (offset < 0 || offset > spannable.length) return
    modifyListNesting(increasing, spannable.getParagraphBounds(offset))
  }

  // Vendored (patch 0011): Backspace at the start of an item joins it to the
  // item above, as in Apple Notes. By now the item's ZWS is gone; the newline
  // before it goes too, and the line above keeps its kind and level.
  private fun joinPreviousItem(
    s: Editable,
    start: Int,
    end: Int,
    clazz: Class<*>,
  ): Boolean {
    if (start <= 0) return false
    val (previousStart, previousEnd) = s.getParagraphBounds(start - 1)
    val previousSpan = s.getParagraphListSpan(previousStart, previousEnd) ?: return false

    removeSpansForRange(s, start, end, clazz)
    val flags = s.getSpanFlags(previousSpan)
    s.delete(start - 1, start)
    val (joinedStart, joinedEnd) = s.getParagraphBounds(start - 1)
    s.setSpan(previousSpan, joinedStart, joinedEnd, flags)
    updateOrderedListIndexes(s, (joinedStart - 1).coerceAtLeast(0))
    view.selection?.validateStyles()
    return true
  }

  // Returns true when the text itself was restructured, so the positions the
  // other list kinds would be checked against no longer hold.
  private fun handleAfterTextChanged(
    s: Editable,
    name: String,
    startCursorPosition: Int,
    endCursorPosition: Int,
    previousTextLength: Int,
  ): Boolean {
    val config = EnrichedSpans.listSpans[name] ?: return false
    val cursorPosition = endCursorPosition.coerceAtMost(s.length)
    val (start, end) = s.getParagraphBounds(cursorPosition)

    val isNewLine = cursorPosition > 0 && s[cursorPosition - 1] == '\n'
    // Replacing a selection with a newline shrinks the text too, but it's an Enter, not a backspace.
    val isNewLineInserted = isNewLine && endCursorPosition > startCursorPosition
    val isBackspace = previousTextLength > s.length && !isNewLineInserted
    val spans = s.getSpans(start, end, config.clazz)

    // Remove spans if cursor is at the start of the paragraph and spans exist
    if (isBackspace && start == cursorPosition && spans.isNotEmpty()) {
      val isSingleCharacter = previousTextLength == s.length + 1
      if (isSingleCharacter && joinPreviousItem(s, start, end, config.clazz)) return true
      removeSpansForRange(s, start, end, config.clazz)
      return false
    }

    val previousParagraphSpan = getPreviousParagraphSpan(s, start, config.clazz)
    if (!isBackspace && isNewLine && previousParagraphSpan != null) {
      // Enter in an empty list item ends the list instead of adding another empty item.
      // Populated items also start with a ZWS, so the new paragraph has to be empty too.
      // (1.3.0, #859 -- kept through the nested-lists merge.)
      val isPureInsertion = s.length == previousTextLength + 1
      val (previousStart, previousEnd) = s.getParagraphBounds(start - 1)
      if (isPureInsertion && start == end && s.substring(previousStart, previousEnd) == EnrichedConstants.ZWS_STRING) {
        s.delete(start - 1, start)
        // Vendored (patch 0011): a nested item comes out one level at a time.
        val emptySpan = s.getParagraphListSpan(previousStart, previousEnd)
        if (emptySpan != null && emptySpan.ancestorListStyles.isNotEmpty()) {
          (s as Spannable).setAncestorListStyles(emptySpan, emptySpan.ancestorListStyles.dropLast(1))
          updateOrderedListIndexes(s, (previousStart - 1).coerceAtLeast(0))
          view.selection?.validateStyles()
          view.layoutManager.invalidateLayout()
          return true
        }
        removeSpansForRange(s, previousStart, previousEnd, config.clazz)
        view.selection?.validateStyles()
        return false
      }

      // Check if the span from the previous line "leaked" into this one
      if (spans.isNotEmpty()) {
        val existingSpan = spans[0]
        val spanStart = s.getSpanStart(existingSpan)

        // If the span started before the current paragraph (belongs to the previous item)
        // update it to end at the newline (start - 1)
        if (spanStart < start) {
          val spanFlags = s.getSpanFlags(existingSpan)
          s.setSpan(existingSpan, spanStart, start - 1, spanFlags)
        }
      }

      val wasInserted = (s as SpannableStringBuilder).safelyInsertZWS(cursorPosition)
      val shift = if (wasInserted) 1 else 0
      val ancestorListStyles = (previousParagraphSpan as? EnrichedListSpan)?.ancestorListStyles ?: emptyList()
      setSpan(s, name, start, end + shift, ancestorListStyles = ancestorListStyles)
      // Inform that new span has been added
      view.selection?.validateStyles()
      return false
    }

    if (name === EnrichedSpans.CHECKBOX_LIST) {
      if (spans.isNotEmpty()) {
        val previousSpan = spans[0] as EnrichedInputCheckboxListSpan
        val isChecked = previousSpan.isChecked
        val ancestorListStyles = previousSpan.ancestorListStyles

        for (span in spans) {
          s.removeSpan(span)
        }

        setSpan(s, EnrichedSpans.CHECKBOX_LIST, start, end, isChecked, ancestorListStyles)
      }

      return false
    }

    if (spans.isNotEmpty()) {
      val ancestorListStyles = (spans[0] as? EnrichedListSpan)?.ancestorListStyles ?: emptyList()
      for (span in spans) {
        s.removeSpan(span)
      }

      setSpan(s, name, start, end, ancestorListStyles = ancestorListStyles)
    }

    return false
  }

  fun afterTextChanged(
    s: Editable,
    startCursorPosition: Int,
    endCursorPosition: Int,
    previousTextLength: Int,
  ) {
    view.runAsATransaction {
      listOf(
        EnrichedSpans.ORDERED_LIST,
        EnrichedSpans.UNORDERED_LIST,
        EnrichedSpans.DASHED_LIST,
        EnrichedSpans.CHECKBOX_LIST,
      ).any { handleAfterTextChanged(s, it, startCursorPosition, endCursorPosition, previousTextLength) }
    }

    // A join takes out a newline as well, so the end can be past the text now.
    validateListIntegrity(s, startCursorPosition.coerceAtMost(s.length), endCursorPosition.coerceAtMost(s.length))
  }

  fun getStyleRange(): Pair<Int, Int> = view.selection?.getParagraphSelection() ?: Pair(0, 0)

  fun removeStyle(
    name: String,
    start: Int,
    end: Int,
  ): Boolean {
    val config = EnrichedSpans.listSpans[name] ?: return false
    val spannable = view.text as Spannable
    return removeSpansForRange(spannable, start, end, config.clazz)
  }
}
