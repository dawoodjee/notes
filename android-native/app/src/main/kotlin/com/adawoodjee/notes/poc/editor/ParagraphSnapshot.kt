package com.adawoodjee.notes.poc.editor

import android.text.Spanned
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.document.isList

/**
 * Keep one native selection and one undo history. Cache HTML in groups of
 * paragraphs ending outside lists and boxes, where the codec has no open tags.
 * Dirty bounds are UTF-16 lengths measured from opposite ends of the buffer,
 * so earlier insertions don't invalidate offsets in the unchanged suffix.
 */
internal class ParagraphSnapshot {
    private data class Block(var start: Int, val body: String)

    private val blocks = mutableListOf<Block>()
    private var snapshotLength = 0
    private var trackedLength = -1
    private var prefix = 0
    private var suffix = 0

    fun changed(start: Int, end: Int, newLength: Int) {
        prefix = minOf(prefix, start)
        suffix = minOf(suffix, newLength - end)
        trackedLength = newLength
    }

    fun html(text: Spanned): String {
        refresh(text)
        return HtmlCodec.wrapBody(blocks.joinToString("") { it.body })
    }

    fun refresh(text: Spanned) {
        if (blocks.isEmpty() || trackedLength != text.length || prefix < 0 || suffix < 0) {
            blocks.clear()
            blocks.addAll(encode(text, 0, text.length))
        } else if (prefix + suffix <= snapshotLength) {
            val first = blockAt(prefix)
            // Include the next group in case the edit converted the last
            // paragraph of a group into the start of a list or quote.
            val after = minOf(blockAt(snapshotLength - suffix) + 2, blocks.size)
            val delta = text.length - snapshotLength
            val start = blocks[first].start
            val end = if (after == blocks.size) text.length else blocks[after].start + delta - 1
            val replacement = encode(text, start, end)
            for (i in after until blocks.size) blocks[i].start += delta
            blocks.subList(first, after).clear()
            blocks.addAll(first, replacement)
        }
        snapshotLength = text.length
        trackedLength = text.length
        prefix = text.length
        suffix = text.length
    }

    private fun blockAt(offset: Int): Int {
        val index = blocks.binarySearchBy(offset) { it.start }
        return if (index >= 0) index else -index - 2
    }

    private fun encode(text: Spanned, start: Int, end: Int): List<Block> {
        val lines = SpannableHtmlBridge.compactLines(text, start, end)
        val result = ArrayList<Block>()
        var first = 0
        var offset = start
        for ((i, line) in lines.withIndex()) {
            if (i != lines.lastIndex && (i - first + 1 < 10 || isList(line) || line.box.isNotEmpty())) continue
            result.add(Block(offset, HtmlCodec.writeBody(lines.subList(first, i + 1))))
            if (i != lines.lastIndex) {
                repeat(i - first + 1) { offset = SpannableHtmlBridge.findParagraphEnd(text, offset) + 1 }
            }
            first = i + 1
        }
        return result
    }
}
