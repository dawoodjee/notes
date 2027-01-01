import { getMarkRange } from '@tiptap/core';
import { closeHistory } from '@tiptap/pm/history';
import { TextSelection } from '@tiptap/pm/state';
import type { Editor } from '@tiptap/react';
import type { EnrichedTextInputProps } from '../types';

type Options = EnrichedTextInputProps['webLinks'];
const layout = 'data-notes-layout';

export function linkAction(editor: Editor | null, options: Options, event: MouseEvent | KeyboardEvent) {
  if (!options || !editor) return false;
  const { view, state } = editor;
  const { doc, selection, schema } = state;
  const type = schema.marks.link!;
  const key = event instanceof KeyboardEvent;
  const anchor = (event.target as HTMLElement).closest('a');
  if (!key && !anchor) return false;
  const pos = anchor ? view.posAtDOM(anchor, 0) : selection.from;
  const range = getMarkRange(doc.resolve(pos), type);
  if (anchor && !range) {
    event.preventDefault();
    return true;
  }
  const { from, to } = range ?? selection;
  const start = doc.resolve(from);
  if (!range && (!editor.isEditable || !start.sameParent(doc.resolve(to)) ||
      !start.parent.type.allowsMarkType(type) || schema.marks.code?.isInSet(start.marks()) ||
      doc.rangeHasMark(from, to, schema.marks.code!))) return false;
  event.preventDefault();
  const mark = range && type.isInSet(start.nodeAfter?.marks ?? []);
  const words = doc.textBetween(from, to);
  const url = mark?.attrs.href ?? '';
  const notes = mark?.attrs.notes ?? {};
  if (anchor?.classList.contains('link-card') && event.type === 'click' && editor.isEditable && selection.empty) {
    view.dispatch(state.tr.setSelection(TextSelection.create(doc, to)));
  }
  const rect = anchor?.getBoundingClientRect() ?? DOMRect.fromRect({
    x: view.coordsAtPos(from).left, y: view.coordsAtPos(from).top,
    height: view.coordsAtPos(from).bottom - view.coordsAtPos(from).top,
  });
  options.show({
    action: key ? (editor.isEditable ? 'edit' : 'popup') :
      event.type === 'contextmenu' ? 'menu' :
      event.metaKey || event.ctrlKey || event.detail === 2 ? 'open' : 'popup',
    from, to, rect, words, url, editable: editor.isEditable,
    style: notes[layout] ?? (url === words ? 'url' : options.style),
    focus: () => { if (!editor.isDestroyed) view.focus(); },
    apply(change) {
      // The note may have changed while the form was open. Go on as long as this
      // link still stands where it was.
      const now = editor.isDestroyed ? null : editor.state.doc;
      if (!now || !editor.isEditable || (now !== doc && (to > now.content.size ||
          now.textBetween(from, to) !== words || !now.slice(from, to).eq(doc.slice(from, to))))) return;
      const tr = closeHistory(editor.state.tr);
      if (!change) tr.removeMark(from, to, type);
      else {
        const href = change.url === undefined ? url : options.address(change.url);
        if (!href) return;
        const attrs = { ...notes };
        if (change.style) attrs[layout] = change.style;
        if (href !== url) {
          delete attrs['data-notes-title'];
          delete attrs['data-notes-image'];
        }
        const next = type.create({ href, notes: attrs });
        const label = change.words || words || href;
        if (label === words) tr.addMark(from, to, next);
        else tr.replaceWith(from, to, schema.text(label, next.addToSet(start.nodeAfter?.marks ?? start.marks())));
        tr.setSelection(TextSelection.create(tr.doc, from + label.length));
      }
      view.dispatch(tr.removeStoredMark(type));
      view.dispatch(closeHistory(view.state.tr));
      view.focus();
    },
  });
  return true;
}

export function linkSpace(editor: Editor | null, options: Options) {
  if (!options || !editor?.isEditable) return false;
  const { selection, schema, tr } = editor.state;
  const { $from, from } = selection;
  const link = schema.marks.link!;
  if (!selection.empty || !$from.parent.type.allowsMarkType(link) ||
      schema.marks.code?.isInSet($from.marks())) return false;
  const token = $from.parent.textBetween(0, $from.parentOffset, '', ' ').match(/\S+$/)?.[0];
  if (!token) return false;
  const existing = link.isInSet($from.nodeBefore?.marks ?? []);
  if (!existing?.attrs.auto && tr.doc.rangeHasMark(from - token.length, from, link)) return false;
  const raw = token.replace(/[.,;:!?'"]+$/, '');
  const href = options.address(raw);
  if (!href) return false;
  closeHistory(tr).addMark(from - token.length, from - token.length + raw.length,
    link.create({ href, notes: { [layout]: options.style } }));
  editor.view.dispatch(tr.removeStoredMark(link).insertText(' '));
  editor.view.dispatch(closeHistory(editor.state.tr));
  return true;
}

export function cardKey(editor: Editor | null, e: KeyboardEvent) {
  if (!editor?.isEditable || e.isComposing || e.metaKey || e.ctrlKey || e.altKey ||
      !['ArrowLeft','ArrowRight','Backspace','Delete'].includes(e.key)) return false;
  const { selection, doc, schema, tr } = editor.state;
  const backward = e.key === 'Backspace' || e.key === 'ArrowLeft';
  const deleting = e.key === 'Backspace' || e.key === 'Delete';
  if (!selection.empty && (deleting || !e.shiftKey)) return false;
  const pos = selection.head - (backward ? 1 : 0);
  if (pos < 0 || pos >= doc.content.size) return false;
  const $pos = doc.resolve(pos);
  const type = schema.marks.link!;
  const mark = type.isInSet($pos.nodeAfter?.marks ?? []);
  // A link showing other words than its own (its page's title, its address) is
  // one unit too: its letters can't be seen, so the caret mustn't stop in them.
  const replaced = mark && editor.view.domAtPos(pos, 1).node.parentElement?.closest('a')?.classList.contains('link-replaced');
  if (!['pill','square'].includes(mark?.attrs.notes?.[layout]) && !replaced) return false;
  const range = getMarkRange($pos, type, mark!.attrs);
  if (!range) return false;
  const end = backward ? range.from : range.to;
  if (deleting) closeHistory(tr).delete(range.from, range.to);
  else tr.setSelection(TextSelection.create(doc, e.shiftKey ? selection.anchor : end, end));
  editor.view.dispatch(tr.scrollIntoView());
  return true;
}
