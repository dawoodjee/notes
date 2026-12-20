import { type CommandProps } from '@tiptap/core';
import { BulletList } from '@tiptap/extension-list';

import { applyWrappingListToSelection } from './applyWrappingListToSelection';
import { withPreservedAlignment } from './formatRules';
import { setKind } from './listLines';

declare module '@tiptap/core' {
  interface Commands<ReturnType> {
    unorderedList: {
      toggleUnorderedList: () => ReturnType;
    };
  }
}

export const EnrichedUnorderedList = BulletList.extend({
  name: 'unorderedList',

  addInputRules() {
    return [];
  },

  addKeyboardShortcuts() {
    return {};
  },

  addCommands() {
    return {
      toggleUnorderedList:
        () =>
        ({ editor, chain, state }: CommandProps) => {
          const active = editor.isActive('unorderedList');
          const changed = active
            ? setKind(state, null, null)
            : setKind(state, 'unorderedList', 'listItem');
          if (changed) return true;
          if (active) {
            return withPreservedAlignment(editor, chain(), (c) =>
              c.clearNodes().setParagraph()
            );
          }

          return applyWrappingListToSelection(
            editor,
            chain,
            'unorderedList',
            'listItem'
          );
        },
    };
  },
});
