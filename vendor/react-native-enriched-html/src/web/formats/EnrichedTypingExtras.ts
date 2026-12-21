import { Extension } from '@tiptap/core';
import { Plugin, PluginKey, TextSelection } from '@tiptap/pm/state';

import { wrapPairFor } from './wrapPairs';

/**
 * Vendored (patch 0023): two small typing behaviours from Apple Notes.
 *
 * - Shift+Return does what Return does. With no hard-break node in this
 *   editor it did nothing at all, which felt like a dropped key.
 * - A quote or bracket typed over a selection wraps it (wrapPairs.ts), and the
 *   wrapped text stays selected so a second pair can go round it.
 */
export const EnrichedTypingExtras = Extension.create({
  name: 'enrichedTypingExtras',

  addKeyboardShortcuts() {
    return {
      'Shift-Enter': ({ editor }) => editor.commands.keyboardShortcut('Enter'),
    };
  },

  addProseMirrorPlugins() {
    return [
      new Plugin({
        key: new PluginKey('enrichedWrapPairs'),
        props: {
          handleTextInput(view, from, to, text) {
            const pair = wrapPairFor(text, to - from);
            if (!pair) return false;
            const { $from, $to } = view.state.selection;
            // Within one line only: wrapping across paragraphs has no single
            // place for each half that reads right.
            if (!$from.sameParent($to)) return false;
            const [open, close] = pair;
            const tr = view.state.tr.insertText(close, to).insertText(open, from);
            tr.setSelection(
              TextSelection.create(tr.doc, from + open.length, to + open.length)
            );
            view.dispatch(tr);
            return true;
          },
        },
      }),
    ];
  },
});
