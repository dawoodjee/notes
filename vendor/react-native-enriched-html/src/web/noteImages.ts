import type { Editor } from '@tiptap/react';
import { closeHistory } from '@tiptap/pm/history';
import { TextSelection, type Transaction } from '@tiptap/pm/state';
import type { EnrichedTextInputProps } from '../types';

type Options = NonNullable<EnrichedTextInputProps['webImages']>;

export function receive(editor: Editor | null, options: Options | undefined, files: File[], pos?: number) {
  if (!editor?.isEditable || !options || !files.length) return false;
  // Follow edits while decoding. The active note can also change underneath a picker.
  let at = pos ?? editor.state.selection.from;
  const map = ({ transaction }: { transaction: Transaction }) => { at = transaction.mapping.map(at); };
  editor.on('transaction', map);
  void options.add(files).then(pictures => {
    if (editor.isDestroyed || !editor.isEditable || !options.active() || !pictures.length) return;
    const { schema, doc, tr } = editor.state;
    const point = doc.resolve(at);
    const lines = pictures.map(attrs => schema.nodes.paragraph!.create(null, schema.nodes.image!.create(attrs)));
    let insert = point.depth ? point.after(1) : at;
    // Split a paragraph at the caret, preserving styled text on both sides.
    // Nested structures (especially code blocks) get a sibling after the block.
    if (point.depth === 1 && point.parent.type.name === 'paragraph') {
      if (!point.parent.content.size) {
        insert = point.before();
        tr.delete(insert, point.after());
      } else if (!point.parentOffset) insert = point.before();
      else if (point.parentOffset < point.parent.content.size) {
        tr.split(at);
        insert = at + 1;
      }
    }
    const after = insert + lines.reduce((n, line) => n + line.nodeSize, 0);
    if (insert === tr.doc.content.size || tr.doc.nodeAt(insert)?.type.name !== 'paragraph')
      lines.push(schema.nodes.paragraph!.create());
    tr.insert(insert, lines);
    tr.setSelection(TextSelection.create(tr.doc, after + 1));
    options.edited();
    editor.view.dispatch(closeHistory(tr).scrollIntoView());
    editor.view.dispatch(closeHistory(editor.state.tr));
    editor.view.focus();
  }).finally(() => editor.off('transaction', map));
  return true;
}

export function pick(editor: Editor, options: Options) {
  const input = document.createElement('input');
  input.type = 'file';
  input.multiple = true;
  input.accept = 'image/*';
  input.onchange = () => receive(editor, options, Array.from(input.files ?? []));
  input.click();
}
