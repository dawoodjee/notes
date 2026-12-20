import { TaskItem } from '@tiptap/extension-list';

import { listBackspace, listDelete, listEnter } from './listKeyboard';
import { listTabShortcuts } from './listNesting';

const CHECKBOX_LIST_WRAPPERS = [
  'checkboxList',
  'unorderedList',
  'dashedList',
  'orderedList',
] as const;

export const EnrichedCheckboxItem = TaskItem.extend({
  name: 'checkboxItem',

  addOptions() {
    return {
      nested: true,
      HTMLAttributes: {},
      taskListTypeName: 'checkboxList',
    };
  },

  // A paragraph, then its sub-lists: one per run of the same kind
  // (listNesting.ts).
  content: 'paragraph (unorderedList | dashedList | orderedList | checkboxList)*',

  addKeyboardShortcuts() {
    return {
      ...listTabShortcuts,
      Enter: ({ editor }) => listEnter(editor, 'checkboxItem'),
      Backspace: ({ editor }) => listBackspace(editor, CHECKBOX_LIST_WRAPPERS),
      Delete: ({ editor }) => listDelete(editor),
    };
  },
});
