import { ListItem } from '@tiptap/extension-list';

import { listBackspace, listDelete, listEnter } from './listKeyboard';
import { listTabShortcuts } from './listNesting';

const LIST_WRAPPERS = ['unorderedList', 'dashedList', 'orderedList'] as const;

export const EnrichedListItem = ListItem.extend({
  // A paragraph, then its sub-lists: one per run of the same kind
  // (listNesting.ts).
  content: 'paragraph (unorderedList | dashedList | orderedList | checkboxList)*',

  addKeyboardShortcuts() {
    return {
      ...listTabShortcuts,
      Enter: ({ editor }) => listEnter(editor, 'listItem'),
      Backspace: ({ editor }) => listBackspace(editor, LIST_WRAPPERS),
      Delete: ({ editor }) => listDelete(editor),
    };
  },
});
