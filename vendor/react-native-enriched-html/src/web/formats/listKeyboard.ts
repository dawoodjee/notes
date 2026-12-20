import type { Editor } from '@tiptap/core';
import type { EditorState, Transaction } from '@tiptap/pm/state';

import {
  backspaceAtLineStart,
  deleteAtLineEnd,
  enterOnEmptyLine,
} from './listLines';
import { lineStartBackspace } from './wrappedBlockKeyboard';

function run(
  editor: Editor,
  move: (state: EditorState) => Transaction | null
): boolean {
  const tr = move(editor.state);
  if (!tr) return false;
  editor.view.dispatch(tr);
  return true;
}

// Enter: on an empty item, out one level (or out of the list). Checked first:
// splitListItem "succeeds" on an empty item that has sub-items, which made it
// impossible to leave the list there. Otherwise split the item.
export function listEnter(editor: Editor, itemName: string): boolean {
  if (!editor.isActive(itemName)) {
    return false;
  }
  if (run(editor, enterOnEmptyLine)) {
    return true;
  }
  return editor.chain().focus().splitListItem(itemName).scrollIntoView().run();
}

// Backspace at the start of an item joins it to the line above, as in Apple
// Notes; the first item leaves the list. In a paragraph below a list it joins
// the list's last line.
export function listBackspace(
  editor: Editor,
  wrapperNames: readonly string[]
): boolean {
  if (run(editor, backspaceAtLineStart)) {
    return true;
  }
  return lineStartBackspace(editor, {
    isActive: () => false,
    lift: () => false,
    shouldJoinBefore: (beforeName) =>
      beforeName != null && wrapperNames.includes(beforeName),
  });
}

// Delete at the end of a line pulls the next line up, in and around lists.
export function listDelete(editor: Editor): boolean {
  return run(editor, deleteAtLineEnd);
}
