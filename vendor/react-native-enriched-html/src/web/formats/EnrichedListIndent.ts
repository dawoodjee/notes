import { Extension } from '@tiptap/core';

import { MAX_INDENT } from './listLines';
import { LIST_NAMES } from './listNesting';

/**
 * How many levels a list element skips: from the top of the note, or (patch
 * 0019) from the item it is nested in.
 */
export function listIndentOf(element: Element): number {
  const value = Number.parseInt(element.getAttribute('data-indent') ?? '', 10);
  return value > 0 ? Math.min(value, MAX_INDENT) : 0;
}

/*
 * Vendored (patch 0012): a list that starts indented,
 * `<ul data-indent="1"><li>a</li></ul>`. Patch 0019: a nested list too,
 * `<li>b<ul data-indent="1"><li>c</li></ul></li>`, c two levels under b.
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
