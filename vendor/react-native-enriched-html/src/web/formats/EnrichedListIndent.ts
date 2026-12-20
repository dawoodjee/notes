import { Extension } from '@tiptap/core';

import { MAX_INDENT } from './listLines';
import { LIST_NAMES } from './listNesting';

/** The level a list element starts at: only a top-level list can have one. */
export function listIndentOf(element: Element): number {
  if (element.parentElement?.closest('li')) return 0;
  const value = Number.parseInt(element.getAttribute('data-indent') ?? '', 10);
  return value > 0 ? Math.min(value, MAX_INDENT) : 0;
}

/*
 * Vendored (patch 0012): a list that starts indented,
 * `<ul data-indent="1"><li>a</li></ul>`.
 */
export const EnrichedListIndent = Extension.create({
  name: 'listIndent',

  addGlobalAttributes() {
    return [
      {
        types: [...LIST_NAMES],
        attributes: {
          indent: {
            default: 0,
            parseHTML: listIndentOf,
            renderHTML: ({ indent }) =>
              indent > 0 ? { 'data-indent': String(indent) } : {},
          },
        },
      },
    ];
  },
});
