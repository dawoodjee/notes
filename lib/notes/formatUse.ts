import type { ToolKey } from './toolbarContext';

/**
 * Which two formatting buttons sit beside Aa on iPad and web: the two you use
 * most (Adam, 2026-12-20). Kept as plain counts in one synced setting, so both
 * bars show the same two.
 */

/** What can earn a place. The checklist can't: it was asked off the bar. */
export const COUNTED = [
  'bold',
  'italic',
  'underline',
  'strikethrough',
  'highlight',
  'bulletList',
  'dashedList',
  'numberedList',
  'blockquote',
] as const satisfies readonly ToolKey[];

export type CountedTool = (typeof COUNTED)[number];
export type FormatPair = readonly [CountedTool, CountedTool];
export interface FormatUse {
  counts: Partial<Record<CountedTool, number>>;
  pair: FormatPair;
}

export const FIRST_USE: FormatUse = { counts: {}, pair: ['bold', 'highlight'] };

/** How far ahead a tool has to be to take a place. Two tools used about equally
 *  would otherwise swap back and forth. */
const LEAD = 5;
/** Past this many uses, every count is halved: habits change, and what you did
 *  last year shouldn't outvote this month. */
const REMEMBERED = 200;

const isCounted = (key: unknown): key is CountedTool => COUNTED.includes(key as CountedTool);

/** One more use. Returns the same object for a tool that isn't counted. */
export function countUse(use: FormatUse, key: ToolKey): FormatUse {
  if (!isCounted(key)) return use;
  const counts = { ...use.counts, [key]: (use.counts[key] ?? 0) + 1 };
  const total = Object.values(counts).reduce((sum, n) => sum + n, 0);
  if (total > REMEMBERED) {
    for (const tool of COUNTED) if (counts[tool]) counts[tool] = Math.floor(counts[tool] / 2);
  }
  return { ...use, counts };
}

/** The pair to show from now on. A newcomer takes the less used one's place, so
 *  the button that stays doesn't move. */
export function updatePair(use: FormatUse): FormatUse {
  const count = (key: CountedTool) => use.counts[key] ?? 0;
  let pair = use.pair;
  for (let i = 0; i < 2; i++) {
    const weak = count(pair[0]) < count(pair[1]) ? 0 : 1;
    const rival = COUNTED.filter((key) => !pair.includes(key)).sort((a, b) => count(b) - count(a))[0];
    if (count(rival) < count(pair[weak]) + LEAD) break;
    pair = weak === 0 ? [rival, pair[1]] : [pair[0], rival];
  }
  return pair === use.pair ? use : { ...use, pair };
}

/** A stored value, or a fresh start if it isn't one (a newer app may write more). */
export function readFormatUse(stored: unknown): FormatUse {
  const value = stored as Partial<FormatUse> | null;
  if (!value || typeof value !== 'object') return FIRST_USE;
  const counts: FormatUse['counts'] = {};
  for (const key of COUNTED) {
    const n = value.counts?.[key];
    if (typeof n === 'number' && n > 0 && Number.isFinite(n)) counts[key] = n;
  }
  const [a, b] = Array.isArray(value.pair) ? value.pair : [];
  const pair: FormatPair = isCounted(a) && isCounted(b) && a !== b ? [a, b] : FIRST_USE.pair;
  return { counts, pair };
}
