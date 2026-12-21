import { Selection } from '@tiptap/pm/state';
import type { EditorView } from '@tiptap/pm/view';

/**
 * Vendored (patch 0018): a click in the blank space below a note's last line
 * puts the caret at the end of the note, at once.
 *
 * The typing area runs to the bottom of the pane, so that space is part of
 * it. Left to the browser, the caret lands there a moment later, when the
 * selection change reaches the editor. A key pressed in between went to the
 * editor's old caret, which for a note just clicked into is the very top.
 *
 * Returns true when it handled the click.
 */
export function handleClickBelowText(
  view: EditorView,
  event: MouseEvent
): boolean {
  if (event.button !== 0) return false;
  // Shift extends a selection, and the others mean something of their own.
  if (event.shiftKey || event.metaKey || event.ctrlKey || event.altKey) {
    return false;
  }
  const last = view.dom.lastElementChild;
  if (!last) return false;
  if (event.clientY <= last.getBoundingClientRect().bottom) return false;

  event.preventDefault();
  const end = Selection.atEnd(view.state.doc);
  view.dispatch(view.state.tr.setSelection(end));
  view.focus();
  return true;
}
