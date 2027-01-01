import type {
  Attrs,
  Node as PMNode,
  NodeType,
  ResolvedPos,
} from '@tiptap/pm/model';
import { Fragment } from '@tiptap/pm/model';
import {
  TextSelection,
  type EditorState,
  type Transaction,
} from '@tiptap/pm/state';

/*
 * Vendored (patch 0011): Enter, Backspace and Delete in lists, the way Apple
 * Notes does them.
 *
 * The document stores a list as a tree (an item holds its sub-items), so
 * ProseMirror's own commands move whole branches: removing one bullet could
 * shift the bullets below it. Apple Notes behaves as if a list were plain
 * lines, each with an indent level. These moves do the same: read the list as
 * lines, change one line, and write the tree back.
 *
 * Patch 0012: a list may START indented. Its top list then carries `indent`
 * (stored as `data-indent`), so sub-items stay put when the line above them
 * leaves the list, and the first item of a list can be indented.
 *
 * Patch 0019: a line only moves when you act on it. A nested list can carry
 * `indent` too, `<li>b<ul data-indent="1"><li>c</li></ul></li>`: c sits two
 * levels under b. So outdenting, deleting or joining a line leaves its
 * sub-items exactly where they were, gap and all.
 */

/** The deepest a list may start. */
export const MAX_INDENT = 8;

const LIST_NAMES = ['unorderedList', 'dashedList', 'orderedList', 'checkboxList'];

interface Line {
  level: number;
  /** The list node this line came from: its type and attributes. */
  list: PMNode;
  item: { type: NodeType; attrs: Attrs };
  para: PMNode;
  /** Where the line's text starts in the document it was read from. */
  textStart: number;
}

interface Run {
  from: number;
  to: number;
  lines: Line[];
}

type Move = (state: EditorState) => Transaction | null;

const isList = (node: PMNode | null | undefined): node is PMNode =>
  !!node && LIST_NAMES.includes(node.type.name);

/** How many levels a list skips: from the top, or from the item it is in. */
export const baseIndent = (list: PMNode): number =>
  Number(list.attrs.indent) || 0;

/** The indent level of the list line at `$pos`; -1 outside a list. */
export function levelAt($pos: ResolvedPos): number {
  let level = -1;
  for (let d = $pos.depth; d > 0; d--) {
    const node = $pos.node(d);
    if (isList(node)) level += 1 + baseIndent(node);
  }
  return level;
}

/** The same kind of list with the same settings, wherever it starts. */
const sameList = (a: PMNode, b: PMNode): boolean =>
  a === b ||
  (a.type === b.type &&
    Object.keys(a.attrs).every(
      (key) => key === 'indent' || a.attrs[key] === b.attrs[key]
    ));

function readLines(
  list: PMNode,
  listPos: number,
  level: number,
  out: Line[]
): void {
  list.forEach((item, itemOffset) => {
    const itemPos = listPos + 1 + itemOffset;
    item.forEach((child, childOffset) => {
      const childPos = itemPos + 1 + childOffset;
      if (isList(child)) {
        readLines(child, childPos, level + 1 + baseIndent(child), out);
      } else {
        out.push({
          level,
          list,
          item: { type: item.type, attrs: item.attrs },
          para: child,
          textStart: childPos + 1,
        });
      }
    });
  });
}

/** The lists touching position `pos` (a gap between blocks), read as one run. */
function runAround(doc: PMNode, pos: number): Run | null {
  const $pos = doc.resolve(pos);
  const parent = $pos.parent;
  let first = $pos.index();
  let last = first;
  while (first > 0 && isList(parent.child(first - 1))) first--;
  while (last < parent.childCount && isList(parent.child(last))) last++;
  if (first === last) return null;

  const from = $pos.posAtIndex(first);
  const lines: Line[] = [];
  let at = from;
  for (let i = first; i < last; i++) {
    const list = parent.child(i);
    readLines(list, at, baseIndent(list), lines);
    at += list.nodeSize;
  }
  return { from, to: at, lines };
}

/** The run a position is in, and which of its lines holds it. */
function runAtCaret(
  $cursor: ResolvedPos
): { run: Run; index: number } | null {
  let depth = 0;
  for (let d = $cursor.depth; d > 0; d--) {
    if (isList($cursor.node(d))) depth = d;
    // A quote inside a list would be a list of its own; none exist today.
    else if (depth > 0 && !$cursor.node(d).type.name.endsWith('Item')) break;
  }
  if (depth === 0) return null;
  const run = runAround($cursor.doc, $cursor.before(depth));
  const index = run
    ? run.lines.findIndex((line) => line.textStart === $cursor.start())
    : -1;
  return run && index >= 0 ? { run, index } : null;
}

/** Lines back into nested lists. */
function writeLines(lines: Line[]): PMNode[] {
  const out: PMNode[] = [];
  let i = 0;

  // One list, starting at line i, inside an item at level `base - 1` (or at the
  // top, base 0). It skips the levels between base and its first line. A
  // change of kind, or a shallower line, ends it, and the next list starts
  // beside it: in the same item, or at the top of the document with its own
  // indent. That is the form native stores.
  function readList(base: number, top: boolean): PMNode {
    const head = lines[i]!;
    const level = head.level;
    const items: PMNode[] = [];
    let previous = head.list;
    while (i < lines.length && lines[i]!.level >= level) {
      const line = lines[i]!;
      if (line !== head) {
        // At the top, lists with different settings stay separate too
        // (numbering restarts between them).
        const joins = top
          ? sameList(line.list, previous)
          : line.list.type === head.list.type;
        if (!joins) break;
        previous = line.list;
      }
      i++;
      const children: PMNode[] = [line.para];
      while (i < lines.length && lines[i]!.level > level) {
        children.push(readList(level + 1, false));
      }
      items.push(line.item.type.create(line.item.attrs, children));
    }
    const attrs =
      'indent' in head.list.attrs
        ? { ...head.list.attrs, indent: level - base }
        : head.list.attrs;
    return head.list.type.create(attrs, items);
  }

  while (i < lines.length) out.push(readList(0, true));
  return out;
}

/** The line after `index`'s sub-items. */
function endOfBranch(lines: Line[], index: number): number {
  let end = index + 1;
  while (end < lines.length && lines[end]!.level > lines[index]!.level) end++;
  return end;
}

const fits = ($pos: ResolvedPos, from: number, to: number, nodes: PMNode[]) =>
  $pos.parent.canReplace(
    $pos.doc.resolve(from).index(),
    $pos.doc.resolve(to).index(),
    Fragment.from(nodes)
  );

/** Replace a run with `nodes`, caret at `caret` (a position in the new doc). */
function replaceRun(
  state: EditorState,
  from: number,
  to: number,
  nodes: PMNode[],
  caret: (tr: Transaction) => number
): Transaction | null {
  if (!fits(state.doc.resolve(from), from, to, nodes)) return null;
  const tr = state.tr.replaceWith(from, to, nodes);
  tr.setSelection(TextSelection.create(tr.doc, caret(tr)));
  return tr.scrollIntoView();
}

/** Where line `index`'s text starts once `nodes` sits at `from`. */
function lineStart(doc: PMNode, from: number, index: number): number {
  return runAround(doc, from)!.lines[index]!.textStart;
}

/** Delete just one item, keeping any sub-items at their original levels. */
export function removeListLine(state: EditorState, where: ResolvedPos) {
  const at = runAtCaret(where);
  if (!at) return null;
  const { run, index } = at;
  const rest = run.lines.filter((_, i) => i !== index);
  const tr = state.tr.replaceWith(run.from, run.to, writeLines(rest));
  const here = runAtCaret(state.selection.$from);
  if (here?.run.from === run.from) {
    const line = here.index > index ? here.index - 1 : here.index;
    const pos = lineStart(tr.doc, run.from, line) + state.selection.$from.parentOffset;
    tr.setSelection(TextSelection.create(tr.doc, pos));
  }
  return tr;
}

/** Text of line `index` joins the end of the line above. */
function joinIntoPrevious(
  state: EditorState,
  run: Run,
  index: number
): Transaction | null {
  const lines = [...run.lines];
  const above = lines[index - 1]!;
  const joined = lines[index]!;
  lines[index - 1] = {
    ...above,
    para: above.para.copy(above.para.content.append(joined.para.content)),
  };
  lines.splice(index, 1);
  const offset = above.para.content.size;
  return replaceRun(
    state,
    run.from,
    run.to,
    writeLines(lines),
    (tr) => lineStart(tr.doc, run.from, index - 1) + offset
  );
}

/** A line as ordinary text, keeping its list's alignment. */
function asText({ list, para }: Line): PMNode {
  const align = list.attrs.textAlign;
  return align && 'textAlign' in para.attrs
    ? para.type.create({ ...para.attrs, textAlign: align }, para.content)
    : para;
}

/**
 * Line `index` becomes ordinary text. The lists above and below stay lists,
 * and its sub-items keep their indent.
 */
function leaveList(
  state: EditorState,
  run: Run,
  index: number
): Transaction | null {
  const lines = [...run.lines];
  const line = lines[index]!;
  const before = writeLines(lines.slice(0, index));
  const after = writeLines(lines.slice(index + 1));
  const para = asText(line);
  const beforeSize = before.reduce((sum, node) => sum + node.nodeSize, 0);
  return replaceRun(
    state,
    run.from,
    run.to,
    [...before, para, ...after],
    () => run.from + beforeSize + 1
  );
}

function caretOf(state: EditorState): ResolvedPos | null {
  const { selection } = state;
  return selection instanceof TextSelection ? selection.$cursor : null;
}

/**
 * Enter on an empty line: one level out, or out of the list from the top
 * level. Anything else is a normal split, which ProseMirror does right.
 */
export const enterOnEmptyLine: Move = (state) => {
  const $cursor = caretOf(state);
  if (!$cursor || $cursor.parent.content.size > 0) return null;
  const at = runAtCaret($cursor);
  if (!at) return null;
  const { run, index } = at;
  const line = run.lines[index]!;
  if (line.level === 0) return leaveList(state, run, index);

  const lines = [...run.lines];
  lines[index] = { ...line, level: line.level - 1 };
  return replaceRun(state, run.from, run.to, writeLines(lines), (tr) =>
    lineStart(tr.doc, run.from, index)
  );
};

/**
 * Backspace at the start of a line: it joins the line above. The first line of
 * a list has none, so it leaves the list instead.
 */
export const backspaceAtLineStart: Move = (state) => {
  const $cursor = caretOf(state);
  if (!$cursor || $cursor.parentOffset > 0) return null;
  const at = runAtCaret($cursor);
  if (!at) return null;
  return at.index === 0
    ? leaveList(state, at.run, 0)
    : joinIntoPrevious(state, at.run, at.index);
};

/** Delete (forward) at the end of a line: the next line joins this one. */
export const deleteAtLineEnd: Move = (state) => {
  const $cursor = caretOf(state);
  if (!$cursor || $cursor.parentOffset < $cursor.parent.content.size) {
    return null;
  }
  const at = runAtCaret($cursor);
  if (at) {
    const { run, index } = at;
    if (index + 1 < run.lines.length) {
      return joinIntoPrevious(state, run, index + 1);
    }
    // Last line of the list: ordinary text below joins it.
    const next = state.doc.resolve(run.to).nodeAfter;
    if (next?.type !== $cursor.parent.type) return null;
    const tr = state.tr.delete(run.to, run.to + next.nodeSize);
    tr.insert($cursor.pos, next.content);
    tr.setSelection(TextSelection.create(tr.doc, $cursor.pos));
    return tr.scrollIntoView();
  }

  // Ordinary text above a list: the list's first line joins it.
  if ($cursor.depth === 0) return null;
  const after = $cursor.after();
  if (!isList(state.doc.resolve(after).nodeAfter)) return null;
  const run = runAround(state.doc, after);
  if (!run) return null;
  const lines = [...run.lines];
  const first = lines[0]!;
  const para = $cursor.parent.copy(
    $cursor.parent.content.append(first.para.content)
  );
  return replaceRun(
    state,
    $cursor.before(),
    run.to,
    [para, ...writeLines(lines.slice(1))],
    () => $cursor.pos
  );
};

/**
 * Indent (+1) or outdent (-1) the lines from position `from` to `to`. Their
 * sub-items stay where they are (patch 0019). The first line goes at most one
 * level deeper than the line above it; the first line of a list has none, so
 * only MAX_INDENT holds it back.
 */
export function shiftLines(
  state: EditorState,
  from: number,
  to: number,
  by: 1 | -1
): Transaction | null {
  const { doc, selection } = state;
  const start = runAtCaret(doc.resolve(from));
  const last = runAtCaret(doc.resolve(to));
  if (!start || !last || start.run.from !== last.run.from) return null;
  const { run, index } = start;
  const lines = [...run.lines];
  const first = lines[index]!;
  const above = lines[index - 1];
  if (by > 0 && above && above.level < first.level) return null;
  if (by < 0 && first.level === 0) return null;

  for (let i = index; i <= last.index; i++) {
    const level = Math.max(0, lines[i]!.level + by);
    if (level > MAX_INDENT) return null;
    lines[i] = { ...lines[i]!, level };
  }

  // The caret stays in its line, even when that isn't a line being moved.
  const keep = (pos: number): ((tr: Transaction) => number) => {
    if (pos <= run.from || pos >= run.to) return (tr) => tr.mapping.map(pos);
    const $pos = doc.resolve(pos);
    const line = run.lines.findIndex((l) => l.textStart === $pos.start());
    if (line < 0) return (tr) => tr.mapping.map(pos);
    return (tr) => lineStart(tr.doc, run.from, line) + $pos.parentOffset;
  };
  const anchor = keep(selection.anchor);
  const head = keep(selection.head);

  const nodes = writeLines(lines);
  if (!fits(doc.resolve(run.from), run.from, run.to, nodes)) return null;
  const tr = state.tr.replaceWith(run.from, run.to, nodes);
  return tr.setSelection(
    TextSelection.between(
      tr.doc.resolve(anchor(tr)),
      tr.doc.resolve(head(tr))
    )
  );
}

/**
 * Vendored (patch 0014): the caret's line, with its sub-items, swaps places
 * with the line above (-1) or below (+1) at its own level. It stays inside its
 * parent, as in Apple Notes.
 */
export function moveLine(state: EditorState, by: 1 | -1): Transaction | null {
  const { $from, $to } = state.selection;
  const at = runAtCaret($from);
  if (!at) return null;
  const { run, index } = at;
  const lines = run.lines;
  const { level } = lines[index]!;
  const end = endOfBranch(lines, index);

  let from: number;
  let middle: number;
  let to: number;
  let moved: number;
  if (by < 0) {
    from = index - 1;
    while (from >= 0 && lines[from]!.level > level) from--;
    if (from < 0 || lines[from]!.level < level) return null;
    middle = index;
    to = end;
    moved = from;
  } else {
    if (end >= lines.length || lines[end]!.level < level) return null;
    from = index;
    middle = end;
    to = endOfBranch(lines, end);
    moved = index + (to - end);
  }
  const nodes = writeLines([
    ...lines.slice(0, from),
    ...lines.slice(middle, to),
    ...lines.slice(from, middle),
    ...lines.slice(to),
  ]);
  if (!fits(state.doc.resolve(run.from), run.from, run.to, nodes)) return null;
  const tr = state.tr.replaceWith(run.from, run.to, nodes);
  const start = lineStart(tr.doc, run.from, moved);
  const head = $to.sameParent($from) ? $to.parentOffset : $from.parentOffset;
  return tr.setSelection(
    TextSelection.create(tr.doc, start + $from.parentOffset, start + head)
  );
}

/**
 * Vendored (patch 0012): the selected lines become another kind of list, or
 * ordinary text for null. Their indent stays, and no other line changes. Null
 * when the selection isn't inside one run of lists.
 */
export function setKind(
  state: EditorState,
  listName: string | null,
  itemName: string | null,
  itemAttrs: Attrs | null = null
): Transaction | null {
  const { doc, schema, selection } = state;
  if (!(selection instanceof TextSelection)) return null;
  const start = runAtCaret(selection.$from);
  const last = runAtCaret(selection.$to);
  if (!start || !last || start.run.from !== last.run.from) return null;
  const { run, index } = start;
  const end = last.index + 1;
  const listType = listName ? schema.nodes[listName] : undefined;
  const itemType = itemName ? schema.nodes[itemName] : undefined;

  let nodes: PMNode[];
  if (listType && itemType) {
    const lines = run.lines.map((line, i) =>
      i < index || i >= end
        ? line
        : {
            ...line,
            list: listType.create({
              textAlign: line.list.attrs.textAlign ?? null,
            }),
            item: { type: itemType, attrs: itemAttrs ?? {} },
          }
    );
    nodes = writeLines(lines);
  } else {
    nodes = [
      ...writeLines(run.lines.slice(0, index)),
      ...run.lines.slice(index, end).map(asText),
      ...writeLines(run.lines.slice(end)),
    ];
  }
  if (!fits(doc.resolve(run.from), run.from, run.to, nodes)) return null;

  const tr = state.tr;
  const { anchor, head, $anchor, $head } = selection;
  const nth = ($pos: ResolvedPos) =>
    run.lines.findIndex((line) => line.textStart === $pos.start());
  const anchorLine = nth($anchor);
  const headLine = nth($head);
  const anchorOffset = anchor - $anchor.start();
  const headOffset = head - $head.start();
  tr.replaceWith(run.from, run.to, nodes);

  // Every line is still there, in order, so the caret goes to the same one.
  const starts: number[] = [];
  const size = nodes.reduce((sum, node) => sum + node.nodeSize, 0);
  tr.doc.nodesBetween(run.from, run.from + size, (node, pos) => {
    if (node.isTextblock) starts.push(pos + 1);
    return !node.isTextblock;
  });
  return tr.setSelection(
    TextSelection.create(
      tr.doc,
      starts[anchorLine]! + anchorOffset,
      starts[headLine]! + headOffset
    )
  );
}
