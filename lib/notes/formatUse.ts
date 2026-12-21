import type { ToolKey } from './toolbarContext';

/**
 * What sits beside Aa.
 *
 * Since Stage 8b (Adam, 2026-12-21): what you LAST used -- a heading, a list
 * type and one other tool (`LastUsed`). The phone bar reads the list type too.
 *
 * Before that, the two you used most (2026-12-20): `counts` and `pair` are
 * still kept and written, because an older app on another device reads them.
 * All of it is one synced setting, so every bar shows the same.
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
export const HEADINGS = ['heading', 'heading2', 'heading3'] as const satisfies readonly ToolKey[];
export const LIST_KINDS = [
  'bulletList',
  'dashedList',
  'numberedList',
  'checklist',
] as const satisfies readonly ToolKey[];
/** The third slot: any other tool you'd reach for again. Not indent, outdent or
 *  Body (they act on where you are, not on how text looks), not Monostyled or
 *  the colour (they live in Aa). */
export const OTHER_TOOLS = [
  'bold',
  'italic',
  'underline',
  'strikethrough',
  'highlight',
  'blockquote',
  'code',
] as const satisfies readonly ToolKey[];

export interface LastUsed {
  heading: (typeof HEADINGS)[number];
  list: (typeof LIST_KINDS)[number];
  tool: (typeof OTHER_TOOLS)[number];
}

export const FIRST_LAST: LastUsed = { heading: 'heading2', list: 'bulletList', tool: 'bold' };

export interface FormatUse {
  counts: Partial<Record<CountedTool, number>>;
  pair: FormatPair;
  last: LastUsed;
}

export const FIRST_USE: FormatUse = {
  counts: {},
  pair: ['bold', 'highlight'],
  last: FIRST_LAST,
};

const isOne = <T extends string>(list: readonly T[], key: unknown): key is T =>
  list.includes(key as T);

/** Remember `key` as the last of its kind. The same object back when it isn't
 *  remembered, or is already the last. */
export function noteLast(use: FormatUse, key: ToolKey): FormatUse {
  const slot = isOne(HEADINGS, key)
    ? 'heading'
    : isOne(LIST_KINDS, key)
      ? 'list'
      : isOne(OTHER_TOOLS, key)
        ? 'tool'
        : null;
  if (slot === null || use.last[slot] === key) return use;
  return { ...use, last: { ...use.last, [slot]: key } };
}

/** The buttons beside Aa, in order. */
export const besideAa = (last: LastUsed): ToolKey[] => [last.heading, last.list, last.tool];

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
  // Written by an older app, or not at all yet: the first-use defaults.
  const l = (value.last ?? {}) as Partial<Record<keyof LastUsed, unknown>>;
  const last: LastUsed = {
    heading: isOne(HEADINGS, l.heading) ? l.heading : FIRST_LAST.heading,
    list: isOne(LIST_KINDS, l.list) ? l.list : FIRST_LAST.list,
    tool: isOne(OTHER_TOOLS, l.tool) ? l.tool : FIRST_LAST.tool,
  };
  return { counts, pair, last };
}
