/**
 * Settings > Writing, as stored. Pure, so it can be tested; the hook beside it
 * (useWriting.ts) reads and saves it.
 */
export interface WritingSettings {
  /** Draw a little space under headings and lists (Adam, 2026-12-23). */
  blockSpacing: boolean;
}

export const WRITING_DEFAULTS: WritingSettings = { blockSpacing: true };

/** Anything missing or unreadable counts as the default. */
export function readWriting(raw: unknown): WritingSettings {
  const saved = raw && typeof raw === 'object' ? (raw as Partial<WritingSettings>) : {};
  return {
    blockSpacing:
      typeof saved.blockSpacing === 'boolean' ? saved.blockSpacing : WRITING_DEFAULTS.blockSpacing,
  };
}

/** How much, in points. A finger's screen is read from further away and has a
 *  taller line, so it takes a little more than a desktop. */
const SPACE = { desktop: 6, pad: 7, phone: 8 } as const;

export const blockSpace = (on: boolean, chrome: keyof typeof SPACE): number =>
  on ? SPACE[chrome] : 0;
