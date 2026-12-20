import { GROUP_GAP, SURFACE, groupWidth } from './chromeMetrics';

/** The iPad bar's own padding, each side. */
export const PAD_PADDING = 16;
const GAP_TIGHT = 12;
/** Maximise, New note, undo, redo. */
const LEFT = groupWidth(4);

const right = (gap: number) => 3 * SURFACE + 2 * gap; // Share, more, search

/** Every control at full size, with `shown` formats beside Aa. */
export const padBarWidth = (shown: number, gap: number) =>
  2 * PAD_PADDING + LEFT + gap + groupWidth(1 + shown) + gap + right(gap);

/**
 * How many of your two formats fit beside Aa, and the gap between surfaces. The
 * gaps tighten first; then a format goes, as each is still in the Aa panel.
 */
export function padBarLayout(width: number | null): { shown: number; gap: number } {
  if (width === null || width >= padBarWidth(2, GROUP_GAP)) return { shown: 2, gap: GROUP_GAP };
  for (const shown of [2, 1]) {
    if (width >= padBarWidth(shown, GAP_TIGHT)) return { shown, gap: GAP_TIGHT };
  }
  return { shown: 0, gap: GAP_TIGHT };
}
