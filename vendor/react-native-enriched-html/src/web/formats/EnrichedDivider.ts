import { Node } from '@tiptap/core';
import type { Node as PMNode, Slice } from '@tiptap/pm/model';
import { Plugin, Selection, TextSelection } from '@tiptap/pm/state';
import { closeHistory } from '@tiptap/pm/history';
import { removeListLine } from './listLines';
import type { EditorView } from '@tiptap/pm/view';

function onlyDivider(node: PMNode | null) {
  return node?.childCount === 1 && node.firstChild?.type.name === 'divider';
}

function insertBeside(view: EditorView, content: string | Slice) {
  const { selection, tr } = view.state;
  const { $from } = selection;
  if (!selection.empty || !onlyDivider($from.parent)) return false;

  const before = $from.parentOffset === 0;
  const item = $from.node(-1).type.name;
  const depth = item === 'listItem' || item === 'checkboxItem' ? 2 : 1;
  tr.split($from.pos, depth);
  const pos = before ? $from.pos : $from.pos + 2 * depth;
  tr.setSelection(TextSelection.create(tr.doc, pos));
  if (typeof content === 'string') tr.insertText(content);
  else tr.replaceSelection(content);
  view.dispatch(tr.scrollIntoView());
  return true;
}

function removeAdjacent(view: EditorView, backward: boolean) {
  const { selection, tr } = view.state;
  const { $from } = selection;
  if (!selection.empty || $from.parentOffset !== (backward ? 0 : $from.parent.content.size)) return false;
  const edge = tr.doc.resolve(backward ? $from.before() : $from.after());
  const next = Selection.findFrom(edge, backward ? -1 : 1, true)?.$from;
  if (!next || !onlyDivider(next.parent)) return false;
  const change = removeListLine(view.state, next) ??
    tr.deleteRange(next.before(), next.after());
  view.dispatch(closeHistory(change).scrollIntoView());
  return true;
}

export const EnrichedDivider = Node.create({
  name: 'divider',
  priority: 1100,
  inline: true,
  group: 'inline',
  atom: true,
  selectable: false,
  parseHTML: () => [{ tag: 'notes-divider' }],
  // Clipboard serialization bypasses the node view.
  renderHTML: () => ['hr'],
  addNodeView() {
    return () => {
      const dom = document.createElement('span');
      dom.setAttribute('role', 'separator');
      return { dom };
    };
  },
  addKeyboardShortcuts() {
    return {
      Backspace: () => removeAdjacent(this.editor.view, true),
      Delete: () => removeAdjacent(this.editor.view, false),
    };
  },
  addProseMirrorPlugins() {
    return [new Plugin({
      props: {
        handleTextInput: (view, from, to, text) =>
          from === to && insertBeside(view, text),
        handlePaste: (view, _event, slice) =>
          slice.size > 0 && insertBeside(view, slice),
      },
    })];
  },
});
