import Heading from '@tiptap/extension-heading';
import type { Editor } from '@tiptap/core';
import type { Node as PMNode } from '@tiptap/pm/model';
import { TextSelection } from '@tiptap/pm/state';
import { toggleParagraphFormat } from './formatRules';

const isEmptyLine = (node: PMNode | null | undefined) =>
  node?.type.name === 'paragraph' && node.textContent.replace(/\u200B/g, '') === '' &&
  node.childCount === 0;

/**
 * Vendored (patch 0021): smart heading spacing. Return at the end of a
 * heading leaves an empty line and then the cursor when each of the two
 * headings before it is followed by an empty line -- the note keeps the
 * spacing it already has. One transaction, so one Undo takes it all back.
 *
 * The app's lib/notes/headingSpacing.ts holds the same rule
 * (`spacedHeadingsBefore`) for iOS and Android, with its tests; this package
 * can't import the app, so the few lines are repeated here.
 */
function spacedReturn(editor: Editor): boolean {
  const { state } = editor;
  const { selection } = state;
  const { $from } = selection;
  if (!selection.empty || $from.depth !== 1) return false;
  if ($from.parent.type.name !== 'heading') return false;
  if ($from.parentOffset !== $from.parent.content.size) return false;
  const doc = state.doc;
  const index = $from.index(0);
  if (isEmptyLine(doc.maybeChild(index + 1))) return false;
  let found = 0;
  for (let i = index - 1; i >= 0 && found < 2; i--) {
    if (doc.child(i).type.name !== 'heading') continue;
    if (!isEmptyLine(doc.maybeChild(i + 1))) return false;
    found++;
  }
  if (found < 2) return false;
  const paragraph = state.schema.nodes.paragraph!;
  const at = $from.after(1);
  const tr = state.tr.insert(at, [paragraph.create(), paragraph.create()]);
  // Inside the second new paragraph: past the first (2) and into the second (1).
  tr.setSelection(TextSelection.create(tr.doc, at + 3));
  editor.view.dispatch(tr.scrollIntoView());
  return true;
}

export const HEADING_LEVELS = [1, 2, 3, 4, 5, 6] as const;

export type HeadingTag = `h${(typeof HEADING_LEVELS)[number]}`;

export const HEADING_TAGS = HEADING_LEVELS.map(
  (n) => `h${n}` as HeadingTag
) as readonly HeadingTag[];

export const EnrichedHeading = Heading.configure({
  levels: [...HEADING_LEVELS],
}).extend({
  addKeyboardShortcuts() {
    return { Enter: ({ editor }) => spacedReturn(editor) };
  },
  addInputRules() {
    return [];
  },

  addCommands() {
    return {
      ...this.parent?.(),
      toggleHeading:
        (attrs) =>
        ({ editor, commands, chain }) =>
          toggleParagraphFormat(
            () => editor.isActive('heading', attrs),
            () => commands.setParagraph(),
            (c) => c.setHeading(attrs),
            chain,
            editor
          ),
    };
  },
});
