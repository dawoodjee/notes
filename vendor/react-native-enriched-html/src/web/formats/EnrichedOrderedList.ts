import { OrderedList } from '@tiptap/extension-list';

import { applyWrappingListToSelection } from './applyWrappingListToSelection';
import { withPreservedAlignment } from './formatRules';
import { setKind } from './listLines';

export const EnrichedOrderedList = OrderedList.extend({
  addInputRules() {
    return [];
  },

  addKeyboardShortcuts() {
    return {};
  },

  addCommands() {
    return {
      toggleOrderedList:
        () =>
        ({ editor, chain, state }) => {
          const active = editor.isActive('orderedList');
          const changed = active
            ? setKind(state, null, null)
            : setKind(state, 'orderedList', 'listItem');
          if (changed) return true;
          if (active) {
            return withPreservedAlignment(editor, chain(), (c) =>
              c.clearNodes().setParagraph()
            );
          }

          return applyWrappingListToSelection(
            editor,
            chain,
            'orderedList',
            'listItem'
          );
        },
    };
  },
});
