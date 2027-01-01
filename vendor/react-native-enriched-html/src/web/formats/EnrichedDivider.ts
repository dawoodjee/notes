import { Node } from '@tiptap/core';
import type { Node as PMNode, Slice } from '@tiptap/pm/model';
import { Plugin, Selection, TextSelection } from '@tiptap/pm/state';
import { closeHistory, isHistoryTransaction, undo } from '@tiptap/pm/history';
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
      Delete: () => removeAdjacent(this.editor.view, false),
    };
  },
  addProseMirrorPlugins() {
    // Keep the literal keystroke in history. Undoing the next, separate
    // transaction (also on immediate Backspace) restores the entire line.
    let fresh: PMNode | null = null;
    let literal = -1;
    function tryRule(view: EditorView, key: string) {
      const { selection, schema } = view.state;
      const { $from } = selection;
      const line = $from.parent;
      if (view.composing || !selection.empty || $from.depth !== 1 ||
          !['paragraph', 'heading'].includes(line.type.name) ||
          $from.parentOffset !== line.content.size || $from.before() === literal ||
          line.textContent.length !== line.content.size) return false;
      const finish = key === ' ' || key === 'Enter';
      const text = line.textContent + (finish ? '' : key);
      if ((!finish && text.length !== 4) || !/^(?:-{3,}|_{3,})$/.test(text)) return false;

      if (!finish) view.dispatch(view.state.tr.insertText(key));
      const { tr } = view.state;
      const pos = $from.before();
      const paragraph = schema.nodes.paragraph!;
      const rule = paragraph.create(null, schema.nodes.divider!.create());
      tr.replaceWith(pos, tr.selection.$from.after(), [rule, paragraph.create()]);
      tr.setSelection(TextSelection.create(tr.doc, pos + rule.nodeSize + 1));
      view.dispatch(closeHistory(tr).scrollIntoView());
      view.dispatch(closeHistory(view.state.tr));
      fresh = view.state.doc;
      return true;
    }
    return [new Plugin({
      appendTransaction(transactions, old, state) {
        const { $from } = state.selection;
        if (transactions.some(isHistoryTransaction) && $from.depth === 1 &&
            /^(?:-{3,}|_{3,})$/.test($from.parent.textContent)) {
          // Undo gave the typed line back, now or after typing below the rule.
          literal = $from.before();
        } else if (literal >= 0) {
          for (const tr of transactions) {
            const mapped = tr.mapping.mapResult(literal);
            literal = mapped.deleted ? -1 : mapped.pos;
            if (literal < 0) break;
          }
          if (literal >= 0 && !state.doc.nodeAt(literal)?.content.size) literal = -1;
        }
        if (old.doc !== state.doc || !old.selection.eq(state.selection)) fresh = null;
        return null;
      },
      props: {
        handleKeyDown(view, event) {
          if (event.isComposing || view.composing || event.shiftKey ||
              event.altKey || event.ctrlKey || event.metaKey) return false;
          if (event.key === 'Enter') return tryRule(view, 'Enter');
          if (event.key !== 'Backspace') return false;
          return view.state.doc === fresh ? undo(view.state, view.dispatch) : removeAdjacent(view, true);
        },
        handleTextInput: (view, from, to, text) =>
          from === to && (insertBeside(view, text) ||
            (from === view.state.selection.from && /^[-_ ]$/.test(text) && tryRule(view, text))),
        handlePaste: (view, _event, slice) =>
          slice.size > 0 && insertBeside(view, slice),
      },
    })];
  },
});
