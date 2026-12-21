/**
 * Vendored (patch 0023): typing an opening or closing quote or bracket while
 * text is selected wraps the selection in the pair, instead of replacing it.
 * Pure, so the rule is tested without an editor (tests/wrapPairs.test.ts in the
 * app); `EnrichedTypingExtras` applies it.
 */

/** Either half of a pair, mapped to the pair. Curly quotes are included: a Mac
 *  or iPad with smart quotes on types those. */
const PAIRS: Record<string, readonly [string, string]> = {};
for (const [open, close] of [
  ['"', '"'],
  ["'", "'"],
  ['(', ')'],
  ['[', ']'],
  ['{', '}'],
  ['\u201C', '\u201D'],
  ['\u2018', '\u2019'],
] as const) {
  PAIRS[open] = [open, close];
  PAIRS[close] = [open, close];
}

/** The pair to wrap with, or null: only one typed character, over a selection
 *  that isn't empty. */
export function wrapPairFor(typed: string, selectionLength: number): readonly [string, string] | null {
  if (selectionLength <= 0 || typed.length !== 1) return null;
  return PAIRS[typed] ?? null;
}
