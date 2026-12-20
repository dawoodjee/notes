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
 * The one limit of the stored form: a line can be at most one level deeper
 * than the line above it. Where a move would break that, the sub-items of the
 * line that went away come up by just enough, and together.
 */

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
        readLines(child, childPos, level + 1, out);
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
    readLines(list, at, 0, lines);
    at += list.nodeSize;
  }
  return { from, to: at, lines };
}

/** The run the caret is in, and which of its lines holds the caret. */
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

  // One list at `level`, starting at line i. Inside an item there's room for a
  // single list, so there every line joins it; at the top, a change of kind
  // starts the next list.
  function readList(level: number): PMNode {
    const head = lines[i]!;
    const itemType = head.item.type;
    const items: PMNode[] = [];
    let previousTop = head.list;
    while (i < lines.length && lines[i]!.level >= level) {
      const line = lines[i]!;
      if (level === 0 && line !== head) {
        if (line.list.type !== head.list.type) break;
        // Two separate lists stay separate (numbering restarts between them).
        if (line.list !== previousTop && !line.list.sameMarkup(previousTop)) {
          break;
        }
        previousTop = line.list;
      }
      i++;
      const children: PMNode[] = [line.para];
      if (i < lines.length && lines[i]!.level > level) {
        children.push(readList(level + 1));
      }
      const attrs = line.item.type === itemType ? line.item.attrs : null;
      items.push(itemType.create(attrs, children));
    }
    return head.list.type.create(head.list.attrs, items);
  }

  while (i < lines.length) out.push(readList(0));
  return out;
}

/** The line after `index`'s sub-items. */
function endOfBranch(lines: Line[], index: number): number {
  let end = index + 1;
  while (end < lines.length && lines[end]!.level > lines[index]!.level) end++;
  return end;
}

/**
 * `index`'s line is going away or moving to `level`: its sub-items follow only
 * as far as they must to stay attached to a line at `level`.
 */
function liftBranch(lines: Line[], index: number, level: number): void {
  const by = lines[index]!.level - level;
  if (by <= 0) return;
  const end = endOfBranch(lines, index);
  for (let i = index + 1; i < end; i++) {
    lines[i] = { ...lines[i]!, level: lines[i]!.level - by };
  }
}

/**
 * A top-level line is leaving the list. What follows starts a list of its own,
 * and a list can only start at the top level, so its sub-items come up one.
 */
function promoteSubItems(lines: Line[], index: number): void {
  const end = endOfBranch(lines, index);
  for (let i = index + 1; i < end; i++) {
    lines[i] = { ...lines[i]!, level: lines[i]!.level - 1 };
  }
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

/** Text of line `index` joins the end of the line above. */
function joinIntoPrevious(
  state: EditorState,
  run: Run,
  index: number
): Transaction | null {
  const lines = [...run.lines];
  const above = lines[index - 1]!;
  const joined = lines[index]!;
  liftBranch(lines, index, Math.min(above.level, joined.level));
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

/** Line `index` becomes ordinary text; the lists above and below stay lists. */
function leaveList(
  state: EditorState,
  run: Run,
  index: number
): Transaction | null {
  const lines = [...run.lines];
  const line = lines[index]!;
  promoteSubItems(lines, index);
  const before = writeLines(lines.slice(0, index));
  const after = writeLines(lines.slice(index + 1));
  const align = line.list.attrs.textAlign;
  const para =
    align && 'textAlign' in line.para.attrs
      ? line.para.type.create(
          { ...line.para.attrs, textAlign: align },
          line.para.content
        )
      : line.para;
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
  liftBranch(lines, index, line.level - 1);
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
  promoteSubItems(lines, 0);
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
