import { Node } from '@tiptap/core';
import type { Node as PMNode, Slice } from '@tiptap/pm/model';
import { Plugin, TextSelection } from '@tiptap/pm/state';
import { closeHistory } from '@tiptap/pm/history';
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
  for (let depth = $from.depth; depth > 0; depth--) {
    const edge = backward ? $from.before(depth) : $from.after(depth);
    const boundary = tr.doc.resolve(edge);
    const next = backward ? boundary.nodeBefore : boundary.nodeAfter;
    if (!next) continue;
    if (!onlyDivider(next)) return false;
    const start = backward ? edge - next.nodeSize : edge;
    view.dispatch(closeHistory(tr).delete(start, start + next.nodeSize).scrollIntoView());
    return true;
  }
  return false;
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
