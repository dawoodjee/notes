package com.adawoodjee.notes.core.sync

import com.adawoodjee.notes.core.document.DocLine
import com.adawoodjee.notes.core.document.DocUnit
import com.adawoodjee.notes.core.document.Mark
import com.adawoodjee.notes.core.document.canonicalHtml
import com.adawoodjee.notes.core.document.escapeAttr
import com.adawoodjee.notes.core.document.readHtmlTagAttrs
import com.adawoodjee.notes.core.document.isWellFormedHtml
import com.adawoodjee.notes.core.document.plain
import com.adawoodjee.notes.core.document.readLines
import com.adawoodjee.notes.core.document.sameLine
import com.adawoodjee.notes.core.document.sameLines
import com.adawoodjee.notes.core.document.sameMark
import com.adawoodjee.notes.core.document.shapeOf
import com.adawoodjee.notes.core.document.textOf
import com.adawoodjee.notes.core.document.writeLines

data class MergeResult(
    val body: String,
    val clean: Boolean,
)

enum class UploadOutcome {
    CLEAN,
    MERGED,
    PARTIAL,
    OVERWROTE,
}

data class UploadPlan(
    val body: String,
    val outcome: UploadOutcome,
)

data class WriteBackResult(
    val body: String?,
    val outcome: UploadOutcome,
)

private const val MAX_TABLE: Int = 1_000_000
private const val MAX_ALIKE_PAIRS: Int = 40_000

object NoteMerger {
    /**
     * Faithful Kotlin port of `/lib/sync/mergeNote.ts`.
     *
     * Merges two concurrent edits of a note line by line and word by word against [base].
     * Returns `null` when any input cannot be parsed into [DocLine]s by [readLines].
     */
    fun mergeNote(base: String, local: String, server: String): MergeResult? {
        val b = readLines(base) ?: return null
        val l = readLines(local) ?: return null
        val s = readLines(server) ?: return null

        if (sameLines(l, s)) {
            if (local != server && l.any { line -> line.units.any { link(it) != null } }) {
                val first = if (local < server) l else s
                return MergeResult(body = writeLines(first.map(::canonicalLinks)), clean = true)
            }
            return MergeResult(body = local, clean = true)
        }
        if (sameLines(b, s)) return MergeResult(body = local, clean = true)
        if (sameLines(b, l)) return MergeResult(body = server, clean = true)

        // Deterministic side ordering by UTF-16 code unit comparison, never locale-dependent.
        val at = l.indices.firstOrNull { i -> i >= s.size || !sameLine(l[i], s[i]) } ?: l.size
        fun written(lines: List<DocLine>): String =
            if (at in lines.indices) writeLines(listOf(lines[at])) else ""

        val swap = written(l) > written(s)
        val merged = mergeLines(b, if (swap) s else l, if (swap) l else s)
        if (merged.any { line -> line.units.any { link(it) != null } }) return MergeResult(writeLines(merged), false)
        if (sameLines(merged, l)) return MergeResult(body = local, clean = false)
        if (sameLines(merged, s)) return MergeResult(body = server, clean = false)
        return MergeResult(body = writeLines(merged), clean = false)
    }

    /**
     * Decides what body to upload to the server given [ancestor], [local], and [server].
     * When [server] is `null` (row does not exist server-side yet), [local] uploads cleanly.
     * Ported from `/lib/sync/noteMerge.ts` + `/lib/powersync/mergeBody.ts`.
     */
    fun planUpload(ancestor: String?, local: String, server: String?): UploadPlan {
        if (server == null) return UploadPlan(body = local, outcome = UploadOutcome.CLEAN)
        if (local == server || (ancestor != null && ancestor == server)) {
            return UploadPlan(body = local, outcome = UploadOutcome.CLEAN)
        }
        if (ancestor != null) {
            val byLine = mergeNote(ancestor, local, server)
            if (byLine != null) {
                return UploadPlan(
                    body = byLine.body,
                    outcome = if (byLine.clean) UploadOutcome.CLEAN else UploadOutcome.MERGED,
                )
            }
        }
        return mergeRawHtmlFallback(ancestor, local, server)
    }

    /**
     * Computes what the local DB row should become after an upload wrote [merged] to the server,
     * preserving any characters the user typed mid-flight (`[readAtStart] -> [rowNow]`).
     * A `null` [WriteBackResult.body] means "leave the local row untouched".
     */
    fun writeBackLocal(readAtStart: String, rowNow: String, merged: String): WriteBackResult {
        if (rowNow == merged) return WriteBackResult(body = null, outcome = UploadOutcome.CLEAN)
        if (rowNow == readAtStart) {
            return WriteBackResult(
                body = if (merged == readAtStart) null else merged,
                outcome = UploadOutcome.CLEAN,
            )
        }
        val result = planUpload(ancestor = readAtStart, local = rowNow, server = merged)
        return WriteBackResult(
            body = if (result.body == rowNow) null else result.body,
            outcome = result.outcome,
        )
    }
}

// ------------------------------------------------------------------- lines

private class SlotEntry(
    val line: Int,
    val from: Int,
)

private class Side(
    val lines: List<DocLine>,
    val at: IntArray,
    val moved: Set<Int>,
    val slots: List<MutableList<SlotEntry>>,
)

private fun mergeLines(base: List<DocLine>, x: List<DocLine>, y: List<DocLine>): List<DocLine> {
    val sideX = sideOf(base, x)
    val sideY = sideOf(base, y)
    val out = ArrayList<DocLine>(maxOf(x.size, y.size) + 4)

    fun emit(i: Int) {
        val lx = if (sideX.at[i] < 0) null else x[sideX.at[i]]
        val ly = if (sideY.at[i] < 0) null else y[sideY.at[i]]
        if (lx != null && ly != null) {
            out.addAll(mergeLine(base[i], lx, ly))
        } else {
            // Deleted by one side: new words from the other keep it; a tick or style alone does not.
            val left = lx ?: ly
            if (left != null && textOf(left) != textOf(base[i])) {
                out.add(left)
            }
        }
    }

    for (i in 0..base.size) {
        val theirs = LinkedHashMap<String, Int>()
        for (n in sideY.slots[i]) {
            if (n.from < 0) bump(theirs, lineKey(y[n.line]), 1)
        }
        val twins = LinkedHashMap<String, Int>()
        for (n in sideX.slots[i]) {
            if (n.from >= 0) {
                emit(n.from)
                continue
            }
            val key = lineKey(x[n.line])
            if ((theirs[key] ?: 0) > 0) {
                bump(theirs, key, -1)
                bump(twins, key, 1)
            }
            out.add(x[n.line])
        }
        for (n in sideY.slots[i]) {
            if (n.from >= 0) {
                if (n.from !in sideX.moved) emit(n.from)
                continue
            }
            val key = lineKey(y[n.line])
            if ((twins[key] ?: 0) > 0) {
                bump(twins, key, -1)
            } else {
                out.add(y[n.line])
            }
        }
        if (i < base.size && i !in sideX.moved && i !in sideY.moved) {
            emit(i)
        }
    }
    return out
}

private fun bump(map: MutableMap<String, Int>, key: String, by: Int) {
    map[key] = (map[key] ?: 0) + by
}

private fun lineKey(line: DocLine): String = "${shapeOf(line)}\n${textOf(line)}"

private fun sideOf(base: List<DocLine>, lines: List<DocLine>): Side {
    val at = IntArray(base.size) { -1 }
    val taken = HashSet<Int>()
    val moved = HashSet<Int>()

    fun pair(i: Int, j: Int) {
        at[i] = j
        taken.add(j)
    }

    // 1. Lines whose text is unchanged, in order.
    val bt = base.map(::textOf)
    val lt = lines.map(::textOf)
    val bs = base.map(::shapeOf)
    val ls = lines.map(::shapeOf)
    val same = align(bt, lt) { i, j ->
        (if (bt[i].trim().isNotEmpty()) 8.0 else 1.0) + (if (bs[i] == ls[j]) 1.0 else 0.0)
    }
    for ((i, j) in same) pair(i, j)

    // 2. Lines carried elsewhere: exact same non-blank text, unique on both sides.
    val gone = LinkedHashMap<String, MutableList<Int>>()
    val fresh = LinkedHashMap<String, MutableList<Int>>()
    for (i in base.indices) {
        if (at[i] < 0 && bt[i].trim().isNotEmpty()) {
            gone.getOrPut(bt[i]) { ArrayList() }.add(i)
        }
    }
    for (j in lines.indices) {
        if (j !in taken && btContainsKey(gone, lt[j])) {
            fresh.getOrPut(lt[j]) { ArrayList() }.add(j)
        }
    }
    for ((text, js) in fresh) {
        val isList = gone.getValue(text)
        if (isList.size != 1 || js.size != 1) continue
        pair(isList[0], js[0])
        moved.add(isList[0])
    }

    // 3. Between anchors, edited lines aligned by likeness.
    var bi = 0
    var li = 0
    val checkpoints = ArrayList<Pair<Int, Int>>(same.size + 1)
    checkpoints.addAll(same)
    checkpoints.add(base.size to lines.size)
    for ((i, j) in checkpoints) {
        val isRange = (bi until i).filter { k -> at[k] < 0 }
        val jsRange = (li until j).filter { k -> k !in taken }
        val aligned = alignAlike(
            isRange.map { base[it] },
            jsRange.map { lines[it] },
        )
        for ((p, q) in aligned) {
            pair(isRange[p], jsRange[q])
        }
        bi = i + 1
        li = j + 1
    }

    val from = HashMap<Int, Int>()
    for (i in at.indices) {
        val j = at[i]
        if (j >= 0) from[j] = i
    }
    val slots = List(base.size + 1) { ArrayList<SlotEntry>() }
    var slot = 0
    for (j in lines.indices) {
        val i = from[j]
        if (i != null && i !in moved) {
            slot = i + 1
        } else {
            slots[slot].add(SlotEntry(line = j, from = i ?: -1))
        }
    }
    return Side(lines = lines, at = at, moved = moved, slots = slots)
}

private fun btContainsKey(map: Map<String, *>, key: String): Boolean = map.containsKey(key)

private fun alignAlike(a: List<DocLine>, b: List<DocLine>): List<Pair<Int, Int>> {
    if (a.isEmpty() || b.isEmpty() || a.size.toLong() * b.size.toLong() > MAX_ALIKE_PAIRS) {
        return emptyList()
    }
    val ba = a.map(::bag)
    val bb = b.map(::bag)
    val score = Array(a.size) { i ->
        DoubleArray(b.size) { j ->
            val alike = likeness(ba[i], bb[j])
            if (alike < 0.5) 0.0 else alike + (if (a[i].kind == b[j].kind) 0.05 else 0.0)
        }
    }
    return best(a.size, b.size) { i, j -> score[i][j] }
}

private class Bag(
    val href: String?,
    val text: String,
    val list: List<String>,
    val words: Map<String, Int>,
    val size: Int,
)

private fun bag(line: DocLine): Bag {
    val list = ArrayList<String>()
    val words = LinkedHashMap<String, Int>()
    var size = 0
    for (t in tokens(line.units)) {
        if (!t.word) continue
        list.add(t.text)
        bump(words, t.text, 1)
        size += t.text.length
    }
    val href = runs(line.units).singleOrNull()?.mark?.let { linkAttrs(it)["href"] }
    return Bag(text = textOf(line), href = href, list = list, words = words, size = size)
}

private fun likeness(a: Bag, b: Bag): Double {
    if (a.text.isEmpty() || b.text.isEmpty()) return 0.0
    var common = 0
    for ((w, n) in a.words) {
        common += w.length * minOf(n, b.words[w] ?: 0)
    }
    val byWords = if (a.size + b.size > 0) (2.0 * common) / (a.size + b.size) else 0.0
    val (start, end) = ends(a.text, b.text)
    val whole = start + end == minOf(a.text.length, b.text.length) ||
        grewInto(a.list, b.list) ||
        grewInto(b.list, a.list)
    val within = if (whole) 0.6 else if (!a.href.isNullOrEmpty() && a.href == b.href) 0.5 else 0.0
    val byEnds = (2.0 * (start + end)) / (a.text.length + b.text.length)
    return maxOf(within, maxOf(byWords, byEnds))
}

private fun grewInto(short: List<String>, long: List<String>): Boolean {
    if (short.isEmpty()) return false
    var i = 0
    for (w in long) {
        if (i < short.size && w.startsWith(short[i])) i++
    }
    return i == short.size
}

private fun ends(a: String, b: String): Pair<Int, Int> {
    val most = minOf(a.length, b.length)
    var start = 0
    while (start < most && a[start] == b[start]) start++
    var end = 0
    while (end < most - start && a[a.length - 1 - end] == b[b.length - 1 - end]) end++
    return start to end
}

// ---------------------------------------------------------------- one line

private fun mergeLine(b: DocLine, x: DocLine, y: DocLine): List<DocLine> {
    fun <T> either(vb: T, vx: T, vy: T): T = if (vx == vb) vy else vx

    val kind = either(b.kind, x.kind, y.kind)
    val box = either(b.box, x.box, y.box)
    val level = either(b.level, x.level, y.level)
    val checked = either(b.checked, x.checked, y.checked)
    val align = either(b.align, x.align, y.align)

    val cx = changes(b.units, x.units)
    val cy = changes(b.units, y.units)
    val (left, right) = mergeLinks(b.units, x.units, y.units, cx, cy, twice = false)
    val mergedUnits = mergeUnits(b.units, left, right, cx, cy)
    return if (mergedUnits != null) {
        listOf(DocLine(kind = kind, box = box, level = level, checked = checked, align = align, units = mergedUnits))
    } else {
        mergeLinks(b.units, x.units, y.units, cx, cy, twice = true).toList().map { own ->
            DocLine(kind = kind, box = box, level = level, checked = checked, align = align, units = own)
        }
    }
}

private fun link(unit: DocUnit) = unit.marks.find { it.tag == "a" }

private class Run(val from: Int, val to: Int, val mark: Mark? = null)

private fun runs(units: List<DocUnit>): List<Run> {
    val all = mutableListOf<Run>()
    var from = 0
    while (from < units.size) {
        val mark = link(units[from])
        var to = from + 1
        while (to < units.size && link(units[to]) === mark) to++
        if (mark != null) all.add(Run(from, to, mark))
        from = to
    }
    return all
}

private fun canonicalLinks(line: DocLine): DocLine {
    val units = line.units.toMutableList()
    for (r in runs(units)) applyLink(units, r, linkMark(linkAttrs(r.mark!!)))
    return line.copy(units = units)
}

// Project each label through the word diff, including complete replacements.
// Expand to the whole new anchor, but skip ambiguous splits and joins.
private fun counterparts(base: List<Run>, side: List<DocUnit>, diff: UnitChanges): List<Run?> {
    val links = runs(side)
    // Touching links can share a word replacement. Match unchanged addresses in order.
    val sameOrder = base.size == links.size && base.indices.all {
        linkAttrs(base[it].mark!!)["href"] == linkAttrs(links[it].mark!!)["href"]
    }
    val used = mutableSetOf<Run>()
    val shared = mutableSetOf<Run>()
    val matches = base.mapIndexed { index, r ->
        var start = side.size
        var end = 0
        for (i in r.from until r.to) {
            val j = diff.at[i]
            if (j >= 0) {
                start = minOf(start, j)
                end = maxOf(end, j + 1)
            }
        }
        for (h in diff.hunks) {
            if (h.from >= r.to || h.to <= r.from || h.mine == h.mineTo) continue
            start = minOf(start, h.mine)
            end = maxOf(end, h.mineTo)
        }
        val hits = links.filter { it.from < end && it.to > start }
        if (hits.size > 1 && sameOrder && links[index] in hits) return@mapIndexed links[index]
        for (hit in hits) if (!used.add(hit)) shared.add(hit)
        if (hits.size > 1) null else hits.firstOrNull() ?: Run(start, end)
    }
    return matches.map { if (it in shared) null else it }
}

private fun applyLink(units: MutableList<DocUnit>, run: Run, mark: Mark?) {
    for (i in run.from until run.to) {
        val marks = units[i].marks.filterNot { it.tag == "a" }
        units[i] = units[i].copy(marks = if (mark == null) marks else marks + mark)
    }
}

/**
 * Both sides, with each link's fields merged. When the line is to be there
 * [twice], each copy keeps its own address and what was read from it: only the
 * style is shared, or one line would point where the other one should.
 */
private fun mergeLinks(
    b: List<DocUnit>,
    xs: List<DocUnit>,
    ys: List<DocUnit>,
    cx: UnitChanges,
    cy: UnitChanges,
    twice: Boolean,
): Pair<List<DocUnit>, List<DocUnit>> {
    val base = runs(b)
    if (base.isEmpty()) return xs to ys
    val x = xs.toMutableList()
    val y = ys.toMutableList()
    val left = counterparts(base, x, cx)
    val right = counterparts(base, y, cy)
    fun text(units: List<DocUnit>, r: Run) = (r.from until r.to).joinToString("") { plain(units[it]) }
    for ((i, r) in base.withIndex()) {
        val mine = left[i] ?: continue
        val theirs = right[i] ?: continue
        val old = r.mark!!
        if (mine.mark != null && theirs.mark != null) {
            val merged = mergeLink(old, mine.mark, theirs.mark)
            fun own(m: Mark) = if (twice && linkAttrs(m)["href"] != linkAttrs(merged)["href"]) restyled(m, merged) else merged
            applyLink(x, mine, own(mine.mark))
            applyLink(y, theirs, own(theirs.mark))
        } else if (!twice) {
            // Taken away by one. The other's new style keeps it, but not on
            // words typed in its place.
            val kept = mine.mark ?: theirs.mark
            val same = if (mine.mark != null) text(y, theirs) else text(x, mine)
            val merged = kept?.takeIf { !sameMark(old, it) && same == text(b, r) }?.let { linkMark(linkAttrs(it)) }
            applyLink(x, mine, merged)
            applyLink(y, theirs, merged)
        }
    }
    return x to y
}

/** [mark] with the style of [from]. */
private fun restyled(mark: Mark, from: Mark): Mark {
    val layout = linkAttrs(from)["data-notes-layout"]
    val rest = linkAttrs(mark).filterKeys { it != "data-notes-layout" }
    return linkMark(if (layout == null) rest else rest + ("data-notes-layout" to layout))
}

private fun linkAttrs(mark: Mark) = readHtmlTagAttrs(mark.open.substring(2, mark.open.length - 1))!!

private fun mergeLink(base: Mark, x: Mark, y: Mark): Mark {
    val (b, a, c) = listOf(base, x, y).map(::linkAttrs)
    val changedX = a["href"] != b["href"]
    val changedY = c["href"] != b["href"]
    val page = if (changedX == changedY) null else if (changedX) a else c
    val attrs = sortedMapOf<String, String>()
    for (name in a.keys + c.keys) {
        val source = if (page != null && name.startsWith("data-notes-") && name != "data-notes-layout") page
            else if (a[name] == b[name]) c else a
        source[name]?.let { attrs[name] = it }
    }
    return linkMark(attrs)
}

private fun linkMark(attrs: Map<String, String>): Mark {
    val key = attrs.map { (name, value) -> "$name=$value" }.sorted().joinToString(" ")
    val open = buildString {
        append("<a")
        for (name in setOf("href") + attrs.keys.sorted()) {
            attrs[name]?.let { append(" $name=\"${escapeAttr(it)}\"") }
        }
        append(">")
    }
    return Mark("a", key, open)
}

private class Token(
    val text: String,
    val word: Boolean,
    val from: Int,
    val to: Int,
)

private fun inWord(ch: String): Boolean {
    if (ch.isEmpty() || ch.length > 2) return false
    val c = ch.codePointAt(0)
    if (c < 0x80) {
        val ascii = c.toChar()
        return ascii in 'A'..'Z' || ascii in 'a'..'z' || ascii in '0'..'9' || ascii == '\'' || ascii == '_'
    }
    if (c < 0xc0 || c == 0xd7 || c == 0xf7) return false
    if (c in 0x2000..0x206f) return c == 0x2019 || c == 0x200c || c == 0x200d
    return c !in 0x20a0..0x2bff && !standsAlone(ch)
}

private fun standsAlone(ch: String): Boolean {
    val c = ch.codePointAt(0)
    return c in 0x2e80..0xa4cf ||
        c in 0xac00..0xd7af ||
        c in 0xf900..0xfaff ||
        c in 0xfe30..0xfe4f ||
        c in 0xff00..0xffef ||
        c >= 0x20000
}

private fun inEmoji(ch: String): Boolean {
    if (ch.isEmpty()) return false
    val c = ch.codePointAt(0)
    return c in 0x1f000..0x1ffff ||
        c in 0x2600..0x27bf ||
        c == 0x200d ||
        c == 0xfe0f ||
        c == 0x20e3 ||
        c in 0xe0020..0xe007f
}

private fun tokens(units: List<DocUnit>): List<Token> {
    val out = ArrayList<Token>()
    var i = 0
    while (i < units.size) {
        val u = units[i]
        val runKind: ((String) -> Boolean)? = when {
            u.atom -> null
            inEmoji(u.ch) -> ::inEmoji
            inWord(u.ch) -> ::inWord
            else -> null
        }
        var to = i + 1
        while (runKind != null && to < units.size && !units[to].atom && runKind(units[to].ch)) {
            to++
        }
        val sb = StringBuilder(to - i)
        for (k in i until to) sb.append(plain(units[k]))
        val p = plain(u)
        val isSingleSpace = p.length == 1 && (p[0].isWhitespace() || p[0] == '\ufeff')
        out.add(Token(text = sb.toString(), word = !isSingleSpace, from = i, to = to))
        i = to
    }
    return out
}

/** Reference-identity hunk matching JS object identity in Set/Map. */
private class Hunk(
    val from: Int,
    val to: Int,
    val mine: Int,
    val mineTo: Int,
    val text: String,
)

private class UnitChanges(
    val hunks: List<Hunk>,
    val at: IntArray,
)

private fun changes(b: List<DocUnit>, s: List<DocUnit>): UnitChanges {
    val bt = tokens(b)
    val st = tokens(s)
    val full = align(
        bt.map { it.text },
        st.map { it.text },
    ) { i, _ ->
        if (bt[i].word) (4 + minOf(bt[i].text.length, 8)).toDouble() else 1.0
    }
    val pairs = full.filterIndexed { k, (i, j) ->
        if (bt[i].word) {
            true
        } else {
            val (pi, pj) = if (k > 0) full[k - 1] else (-1 to -1)
            val (ni, nj) = if (k + 1 < full.size) full[k + 1] else (bt.size to st.size)
            !(i - pi > 1 && j - pj > 1 && ni - i > 1 && nj - j > 1)
        }
    }

    val at = IntArray(b.size) { -1 }
    val hunks = ArrayList<Hunk>()
    var from = 0
    var mine = 0

    fun until(to: Int, mineTo: Int) {
        if (to > from || mineTo > mine) {
            val sb = StringBuilder(mineTo - mine)
            for (k in mine until mineTo) sb.append(plain(s[k]))
            hunks.add(Hunk(from = from, to = to, mine = mine, mineTo = mineTo, text = sb.toString()))
        }
    }

    for ((i, j) in pairs) {
        until(bt[i].from, st[j].from)
        val span = bt[i].to - bt[i].from
        for (k in 0 until span) {
            at[bt[i].from + k] = st[j].from + k
        }
        from = bt[i].to
        mine = st[j].to
    }
    until(b.size, s.size)
    return UnitChanges(hunks = hunks, at = at)
}

private class Piece(
    val unit: DocUnit,
    val x: Int,
    val y: Int,
    val tight: Boolean = false,
)

private class HunkPlacement(
    val h: Hunk,
    val units: List<DocUnit>,
    val isX: Boolean,
)

private fun mergeUnits(b: List<DocUnit>, x: List<DocUnit>, y: List<DocUnit>, cx: UnitChanges, cy: UnitChanges): List<DocUnit>? {
    val out = ArrayList<Piece>(maxOf(x.size, y.size) + 4)
    val skipY = HashSet<Hunk>()
    val joined = HashMap<Hunk, List<Piece>>()

    for (hx in cx.hunks) {
        for (hy in cy.hunks) {
            if (hx.from == hy.from && hx.text.isNotEmpty() && hy.text.isNotEmpty()) {
                if (hx.text == hy.text && (hx.to == hy.to || (hx.to > hx.from) == (hy.to > hy.from))) {
                    skipY.add(hy)
                    continue
                }
            }
            val overlap = hx.from < hy.to && hy.from < hx.to
            if (
                !overlap ||
                hx.text.trim().isEmpty() ||
                hy.text.trim().isEmpty() ||
                hx.from == hx.to ||
                hy.from == hy.to
            ) {
                continue
            }
            val word = joinWord(b, x, y, hx, hy) ?: return null
            joined[hx] = word
            skipY.add(hy)
        }
    }

    fun put(h: Hunk, units: List<DocUnit>, isX: Boolean) {
        val word = joined[h]
        if (word != null) {
            out.addAll(word)
        } else {
            for (k in h.mine until h.mineTo) {
                out.add(Piece(unit = units[k], x = if (isX) k else -1, y = if (isX) -1 else k))
            }
        }
    }

    fun gone(hunks: List<Hunk>, index: Int): Boolean =
        hunks.any { h -> index in h.from until h.to }

    for (i in 0..b.size) {
        val hx = cx.hunks.filter { it.from == i }
        val hy = cy.hunks.filter { it.from == i && it !in skipY }
        for (added in listOf(true, false)) {
            val here = ArrayList<HunkPlacement>()
            for (h in hx) {
                if ((h.from == h.to) == added) here.add(HunkPlacement(h, x, true))
            }
            for (h in hy) {
                if ((h.from == h.to) == added) here.add(HunkPlacement(h, y, false))
            }
            if (here.size == 2 && added && hugs(b, here[1].h) < hugs(b, here[0].h)) {
                here.reverse()
            }
            for (item in here) {
                put(item.h, item.units, item.isX)
            }
        }
        if (i < b.size && !gone(cx.hunks, i) && !gone(cy.hunks, i)) {
            val ux = x[cx.at[i]]
            val uy = y[cy.at[i]]
            val mergedMarks = mergeMarks(b[i].marks, ux.marks, uy.marks)
            out.add(Piece(unit = ux.copy(marks = mergedMarks), x = cx.at[i], y = cy.at[i]))
        }
    }

    val units = ArrayList<DocUnit>(out.size + 2)
    for (i in out.indices) {
        val p = out[i]
        val before = if (i > 0) out[i - 1] else null
        if (before != null && !p.tight && isWordy(before.unit) && isWordy(p.unit)) {
            val together = (before.x >= 0 && p.x == before.x + 1) || (before.y >= 0 && p.y == before.y + 1)
            if (!together) {
                val sharedMarks = before.unit.marks.filter { m -> p.unit.marks.any { n -> sameMark(m, n) } }
                units.add(DocUnit(ch = " ", marks = sharedMarks))
            }
        }
        units.add(p.unit)
    }
    return units
}

private fun hugs(b: List<DocUnit>, h: Hunk): Int {
    fun solid(u: DocUnit?): Boolean = u != null && plain(u) != " "
    val before = solid(b.getOrNull(h.from - 1)) && !h.text.startsWith(" ")
    val after = solid(b.getOrNull(h.from)) && !h.text.endsWith(" ")
    return if (before == after) 0 else if (before) -1 else 1
}

private fun isWordy(u: DocUnit): Boolean = !u.atom && inWord(u.ch)

private class AddedSlice(
    val start: Int,
    val units: List<DocUnit>,
)

private fun joinWord(
    b: List<DocUnit>,
    x: List<DocUnit>,
    y: List<DocUnit>,
    hx: Hunk,
    hy: Hunk,
): List<Piece>? {
    if (hx.from != hy.from || hx.to != hy.to) return null
    val was = b.subList(hx.from, hx.to).map(::plain)

    fun added(units: List<DocUnit>, h: Hunk): AddedSlice? {
        val now = units.subList(h.mine, h.mineTo)
        val text = now.map(::plain)
        var start = 0
        while (start < was.size && start < text.size && was[start] == text[start]) start++
        val extra = now.size - was.size
        if (extra <= 0) return null
        for (idx in start until was.size) {
            if (was[idx] != text[idx + extra]) return null
        }
        return AddedSlice(start = start, units = now.subList(start, start + extra))
    }

    val ax = added(x, hx) ?: return null
    val ay = added(y, hy) ?: return null

    val out = ArrayList<DocUnit>(was.size + ax.units.size + ay.units.size)
    for (i in 0..was.size) {
        if (ax.start == i) out.addAll(ax.units)
        if (ay.start == i) out.addAll(ay.units)
        if (i < was.size) out.add(b[hx.from + i])
    }

    return out.mapIndexed { i, unit ->
        Piece(
            unit = unit,
            x = when (i) {
                0 -> hx.mine
                out.lastIndex -> hx.mineTo - 1
                else -> -1
            },
            y = when (i) {
                0 -> hy.mine
                out.lastIndex -> hy.mineTo - 1
                else -> -1
            },
            tight = i > 0,
        )
    }
}

private fun mergeMarks(b: List<Mark>, x: List<Mark>, y: List<Mark>): List<Mark> {
    if (x === y) return x
    val tags = LinkedHashSet<String>()
    for (m in x) tags.add(m.tag)
    for (m in y) tags.add(m.tag)
    if (tags.isEmpty()) return emptyList()

    val out = ArrayList<Mark>(tags.size)
    for (tag in tags) {
        val mb = b.firstOrNull { it.tag == tag }
        val mx = x.firstOrNull { it.tag == tag }
        val my = y.firstOrNull { it.tag == tag }
        val kept = if ((mb != null && mx != null && sameMark(mb, mx)) || (mb == null && mx == null)) my else mx
        if (kept != null) out.add(kept)
    }
    return out
}

// --------------------------------------------------------------- alignment

private fun align(
    a: List<String>,
    b: List<String>,
    weight: (Int, Int) -> Double,
): List<Pair<Int, Int>> {
    val out = ArrayList<Pair<Int, Int>>()

    fun part(a0Init: Int, a1Init: Int, b0Init: Int, b1Init: Int, cut: Boolean) {
        var a0 = a0Init
        var a1 = a1Init
        var b0 = b0Init
        var b1 = b1Init

        while (a0 < a1 && b0 < b1 && a[a0] == b[b0]) {
            out.add(a0 to b0)
            a0++
            b0++
        }
        val tail = ArrayList<Pair<Int, Int>>()
        while (a0 < a1 && b0 < b1 && a[a1 - 1] == b[b1 - 1]) {
            a1--
            b1--
            tail.add(a1 to b1)
        }
        if (a0 < a1 && b0 < b1) {
            val cells = (a1 - a0).toLong() * (b1 - b0).toLong()
            if (cells <= MAX_TABLE) {
                val sub = best(a1 - a0, b1 - b0) { i, j ->
                    if (a[a0 + i] == b[b0 + j]) weight(a0 + i, b0 + j) else 0.0
                }
                for ((i, j) in sub) out.add((a0 + i) to (b0 + j))
            } else if (cut) {
                var i = a0
                var j = b0
                val cuts = anchors(a, b, a0, a1, b0, b1) + (a1 to b1)
                for ((ni, nj) in cuts) {
                    part(i, ni, j, nj, false)
                    if (ni < a1) out.add(ni to nj)
                    i = ni + 1
                    j = nj + 1
                }
            }
        }
        for (k in tail.lastIndex downTo 0) out.add(tail[k])
    }

    part(0, a.size, 0, b.size, true)
    return out
}

private fun anchors(
    a: List<String>,
    b: List<String>,
    a0: Int,
    a1: Int,
    b0: Int,
    b1: Int,
): List<Pair<Int, Int>> {
    fun uniquePositions(list: List<String>, from: Int, to: Int): LinkedHashMap<String, Int> {
        val pos = LinkedHashMap<String, Int>()
        for (i in from until to) {
            val item = list[i]
            pos[item] = if (pos.containsKey(item)) -1 else i
        }
        return pos
    }

    val inB = uniquePositions(b, b0, b1)
    val pairs = ArrayList<Pair<Int, Int>>()
    for ((text, i) in uniquePositions(a, a0, a1)) {
        val j = inB[text] ?: -1
        if (i >= 0 && j >= 0) pairs.add(i to j)
    }
    pairs.sortBy { it.first }

    val ends = ArrayList<Int>()
    val back = IntArray(pairs.size) { -1 }
    for (k in pairs.indices) {
        val j = pairs[k].second
        var lo = 0
        var hi = ends.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (pairs[ends[mid]].second < j) lo = mid + 1 else hi = mid
        }
        back[k] = if (lo > 0) ends[lo - 1] else -1
        if (lo == ends.size) ends.add(k) else ends[lo] = k
    }

    val out = ArrayList<Pair<Int, Int>>(ends.size)
    var k = if (ends.isNotEmpty()) ends.last() else -1
    while (k >= 0) {
        out.add(pairs[k])
        k = back[k]
    }
    out.reverse()
    return out
}

private fun best(n: Int, m: Int, score: (Int, Int) -> Double): List<Pair<Int, Int>> {
    val w = m + 1
    val table = DoubleArray((n + 1) * w)
    for (i in n - 1 downTo 0) {
        for (j in m - 1 downTo 0) {
            val s = score(i, j)
            val skip = maxOf(table[(i + 1) * w + j], table[i * w + j + 1])
            table[i * w + j] = if (s > 0.0) maxOf(skip, s + table[(i + 1) * w + j + 1]) else skip
        }
    }
    val out = ArrayList<Pair<Int, Int>>()
    var i = 0
    var j = 0
    while (i < n && j < m) {
        val here = table[i * w + j]
        val s = score(i, j)
        when {
            s > 0.0 && here == s + table[(i + 1) * w + j + 1] -> {
                out.add(i to j)
                i++
                j++
            }
            here == table[(i + 1) * w + j] -> i++
            else -> j++
        }
    }
    return out
}

// --------------------------------------------------- fallback raw HTML merge

private class StringHunk(
    val start: Int,
    val end: Int,
    val lines: List<String>,
)

private fun mergeRawHtmlFallback(ancestor: String?, local: String, server: String): UploadPlan {
    if (ancestor != null && ancestor == server) return UploadPlan(body = local, outcome = UploadOutcome.CLEAN)
    if (local == server) return UploadPlan(body = local, outcome = UploadOutcome.CLEAN)

    val cLocal = canonicalHtml(local)
    val cServer = canonicalHtml(server)
    if (cLocal == cServer) return UploadPlan(body = local, outcome = UploadOutcome.CLEAN)

    // No ancestor recorded -> honest overwrite fallback.
    if (ancestor == null) return UploadPlan(body = local, outcome = UploadOutcome.OVERWROTE)

    val cBase = canonicalHtml(ancestor)
    if (cBase == cServer) return UploadPlan(body = local, outcome = UploadOutcome.CLEAN)
    if (cBase == cLocal) return UploadPlan(body = server, outcome = UploadOutcome.CLEAN)

    // Non-overlapping line-level 3-way merge for unparseable legacy HTML (e.g. <table>).
    val exact = mergeApartByLine(cBase, cLocal, cServer)
    if (exact != null) {
        if (!isWellFormedHtml(exact) && isWellFormedHtml(local)) {
            return UploadPlan(body = local, outcome = UploadOutcome.OVERWROTE)
        }
        return UploadPlan(body = exact, outcome = UploadOutcome.MERGED)
    }

    return UploadPlan(body = local, outcome = UploadOutcome.OVERWROTE)
}

private fun mergeApartByLine(base: String, local: String, server: String): String? {
    val baseLines = base.split('\n')
    val localLines = local.split('\n')
    val serverLines = server.split('\n')

    val ours = diffLineHunks(baseLines, localLines)
    val theirs = diffLineHunks(baseLines, serverLines)
    for (o in ours) {
        for (t in theirs) {
            if (o.start <= t.end && t.start <= o.end) return null
        }
    }

    val all = (ours + theirs).sortedBy { it.start }
    val out = ArrayList<String>(baseLines.size + 4)
    var pos = 0
    for (h in all) {
        for (idx in pos until h.start) out.add(baseLines[idx])
        out.addAll(h.lines)
        pos = h.end
    }
    for (idx in pos until baseLines.size) out.add(baseLines[idx])
    return out.joinToString("\n")
}

private fun diffLineHunks(a: List<String>, b: List<String>): List<StringHunk> {
    val matches = align(a, b) { _, _ -> 1.0 }
    val hunks = ArrayList<StringHunk>()
    var ai = 0
    var bi = 0
    for ((ma, mb) in matches + (a.size to b.size)) {
        if (ma > ai || mb > bi) {
            hunks.add(StringHunk(start = ai, end = ma, lines = b.subList(bi, mb).toList()))
        }
        ai = ma + 1
        bi = mb + 1
    }
    return hunks
}

fun mergeNote(base: String, local: String, server: String): MergeResult? =
    NoteMerger.mergeNote(base, local, server)

fun planUpload(ancestor: String?, local: String, server: String?): UploadPlan =
    NoteMerger.planUpload(ancestor, local, server)

fun writeBackLocal(readAtStart: String, rowNow: String, merged: String): WriteBackResult =
    NoteMerger.writeBackLocal(readAtStart, rowNow, merged)
