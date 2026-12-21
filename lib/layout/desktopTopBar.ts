import { GROUP_GAP, SURFACE, groupWidth } from './chromeMetrics';

/**
 * Which form the web editor's top bar takes, from its own measured width.
 *
 * WHY THIS EXISTS. The bar is one row: maximise, New note | formatting | Share, More | Search. It once assumed it had room, and in a
 * narrow pane the centre icons slid UNDER the right-hand group: clicking
 * "Checklist" clicked "Share this note". So the bar picks a form that fits, and
 * things give way in this order:
 *
 *   full     Search field at its designed width
 *   narrow   Search field takes what is left, down to SEARCH_MIN
 *   button   Search is a round button that opens the field in the centre
 *   compact  also drops one of the two formatting buttons beside Aa, and
 *            tightens the gaps
 *
 * Keyed on the BAR's width, not the window's: the room depends on which panes
 * are open and how wide the list has been dragged.
 */

/** The bar's own horizontal padding, each side. */
export const BAR_PADDING = 16;
/** Search at its designed width. */
export const SEARCH_FULL = 200;
/** Narrower than this a search FIELD stops being usable; it becomes a button. */
export const SEARCH_MIN = 120;

/** Maximise, New note. A mouse comes with a keyboard, so undo is Cmd/Ctrl-Z. */
const LEFT_COUNT = 2;
/** Aa and what you last used: a heading, a list type, a tool. */
const FORMAT_COUNT = 4;
const FORMAT_COUNT_COMPACT = 2;
const GAP_COMPACT = 12;
/** Share and More. */
const NOTE_ACTION_COUNT = 2;

export type TopBarForm = 'full' | 'narrow' | 'button' | 'compact';

export interface TopBarLayout {
  form: TopBarForm;
  /** Width of the Search surface: the field, or the round button. */
  searchWidth: number;
  /** Between two surfaces. */
  gap: number;
}

/** Everything in the bar except Search, with a gap between each surface. */
export function fixedWidth(compact = false): number {
  const gap = compact ? GAP_COMPACT : GROUP_GAP;
  return (
    2 * BAR_PADDING +
    groupWidth(LEFT_COUNT) +
    groupWidth(compact ? FORMAT_COUNT_COMPACT : FORMAT_COUNT) +
    groupWidth(NOTE_ACTION_COUNT) +
    3 * gap
  );
}

/** The narrowest bar that still shows every control without overlap. */
export const MIN_BAR_WIDTH = fixedWidth(true) + SURFACE;

export function topBarLayout(barWidth: number | null): TopBarLayout {
  // Not measured yet: draw the designed form. Most windows are wide, and one
  // frame of the wrong form beats collapsing Search on every first paint.
  if (barWidth === null) return { form: 'full', searchWidth: SEARCH_FULL, gap: GROUP_GAP };

  const room = barWidth - fixedWidth();
  if (room >= SEARCH_FULL) return { form: 'full', searchWidth: SEARCH_FULL, gap: GROUP_GAP };
  if (room >= SEARCH_MIN) return { form: 'narrow', searchWidth: Math.floor(room), gap: GROUP_GAP };
  if (room >= SURFACE) return { form: 'button', searchWidth: SURFACE, gap: GROUP_GAP };
  return { form: 'compact', searchWidth: SURFACE, gap: GAP_COMPACT };
}
