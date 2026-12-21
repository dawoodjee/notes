import type { Editor } from '@tiptap/core';
import type { ResolvedPos } from '@tiptap/pm/model';
import type { EditorState } from '@tiptap/pm/state';

import { levelAt, moveLine, shiftLines } from './listLines';

/*
 * Nested lists on web -- the counterpart of iOS #814 and Android #836.
 *
 * Stored form, the same as native:
 *   <ul><li>a<ul><li>b</li></ul></li></ul>
 *
 * In the editor a list item is `paragraph` followed by its sub-lists, one
 * per run of the same kind (EnrichedListItem / EnrichedCheckboxItem `content`).
 * It held a single one until patch 0014, which pulled the second sub-list of a
 * native note out to the parent's level. Indent and outdent are in
 * listLines.ts, which works on the list as lines.
 */

export const LIST_NAMES = [
  'unorderedList',
  'dashedList',
  'orderedList',
  'checkboxList',
] as const;
export type ListName = (typeof LIST_NAMES)[number];

const ITEM_NAMES = ['listItem', 'checkboxItem'] as const;
type ItemName = (typeof ITEM_NAMES)[number];

/** The item the caret is in, innermost first -- the one Tab acts on. */
function innermostItem(state: EditorState): ItemName | null {
  return innermostItemAt(state.selection.$from);
}

function innermostItemAt($from: ResolvedPos): ItemName | null {
  for (let d = $from.depth; d > 0; d--) {
    const name = $from.node(d).type.name;
    if ((ITEM_NAMES as readonly string[]).includes(name))
      return name as ItemName;
  }
  return null;
}

/**
 * Nesting depth of the caret's list, reported per list type the way native
 * does: 0 is top level; a type that is not the innermost list reports 0.
 */
export function listDepth(state: EditorState, type: ListName): number {
  const { $from } = state.selection;
  for (let d = $from.depth; d > 0; d--) {
    const { name } = $from.node(d).type;
    if ((LIST_NAMES as readonly string[]).includes(name)) {
      return name === type ? levelAt($from) : 0;
    }
  }
  return 0;
}

function shift(editor: Editor, by: 1 | -1): boolean {
  const { from, to } = editor.state.selection;
  const tr = shiftLines(editor.state, from, to, by);
  if (!tr) return false;
  editor.view.dispatch(tr.scrollIntoView());
  editor.view.focus();
  return true;
}

/**
 * One level deeper, at most one deeper than the line above. The first item of
 * a list can be indented too (patch 0012).
 */
export const indentList = (editor: Editor): boolean => shift(editor, 1);

/** One level shallower, stopping at the top level: leaving the list is
 *  Backspace's job, not outdent's. */
export const outdentList = (editor: Editor): boolean => shift(editor, -1);

/** Vendored (patch 0014): the caret's list item, up or down. */
export function moveListItem(editor: Editor, by: 1 | -1): boolean {
  const tr = moveLine(editor.state, by);
  if (tr) editor.view.dispatch(tr.scrollIntoView());
  return tr !== null;
}

/** Vendored (patch 0014): tick or untick the caret's checklist item. */
export function toggleChecked(editor: Editor): boolean {
  const { $from } = editor.state.selection;
  for (let d = $from.depth; d > 0; d--) {
    const node = $from.node(d);
    if (!(ITEM_NAMES as readonly string[]).includes(node.type.name)) continue;
    if (node.type.name !== 'checkboxItem') return false;
    editor.view.dispatch(
      editor.state.tr.setNodeAttribute(
        $from.before(d),
        'checked',
        !node.attrs.checked
      )
    );
    return true;
  }
  return false;
}

/**
 * Vendored (patch 0008): nest or un-nest the list item at document position
 * `pos` -- the one under a finger, not the one with the caret. Used by the
 * swipe-to-indent gesture, through `nestListAtPoint` below.
 *
 * The caret stays in its line, and the editor is NOT focused: a swipe while
 * reading must not raise the keyboard. Same limits as indent/outdent.
 */
export function nestListAtPos(
  editor: Editor,
  pos: number,
  increasing: boolean
): boolean {
  if (pos < 0 || pos > editor.state.doc.content.size) return false;
  const tr = shiftLines(editor.state, pos, pos, increasing ? 1 : -1);
  if (!tr) return false;
  editor.view.dispatch(tr);
  return true;
}

/**
 * `nestListAtPos` for a point given in the input's own coordinates (what a
 * React Native gesture reports): (0, 0) is the top-left of the component.
 * A point beside or between lines, rather than on one, does nothing.
 */
export function nestListAtPoint(
  editor: Editor,
  x: number,
  y: number,
  increasing: boolean
): boolean {
  const host = editor.view.dom.parentElement ?? editor.view.dom;
  const box = host.getBoundingClientRect();
  const left = box.left + x;
  const top = box.top + y;
  const hit = editor.view.posAtCoords({ left, top });
  if (!hit) return false;
  // Only a point on the line itself, not above, below or between lines. Both
  // sides of the position (patch 0020): where a line wraps, the same position
  // ends one visual line and starts the next, and the default side is the
  // next -- so a swipe right of a wrapped first line did nothing.
  const onLine = (side: number) => {
    const line = editor.view.coordsAtPos(hit.pos, side);
    return top >= line.top - 4 && top <= line.bottom + 4;
  };
  if (!onLine(-1) && !onLine(1)) return false;
  return nestListAtPos(editor, hit.pos, increasing);
}

/** Tab / Shift-Tab inside a list; outside one they fall through. */
export const listTabShortcuts = {
  'Tab': ({ editor }: { editor: Editor }) => {
    if (!innermostItem(editor.state)) return false;
    // Consumed even when the item can't go deeper: a Tab that moved
    // focus out of the note from inside a list would be worse than nothing.
    indentList(editor);
    return true;
  },
  'Shift-Tab': ({ editor }: { editor: Editor }) => {
    if (!innermostItem(editor.state)) return false;
    outdentList(editor);
    return true;
  },
};
