import { GROUP_GAP, SLOT, SURFACE, groupWidth } from './chromeMetrics';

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
 * FOCUSED. A focused Search field asks for twice its designed width, growing
 * leftwards (it is right-aligned). It gives way rather than covers: the
 * formatting icons beside Aa drop out from the right to make room (down to one; never Aa
 * itself), and if even that is not enough the field takes what there is.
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
/** What a focused Search field asks for. */
export const SEARCH_FOCUSED = 2 * SEARCH_FULL;
/** Formatting icons shown beside Aa at most, and at the least while focused. */
export const FORMAT_SHOWN_MAX = 3;
const FORMAT_SHOWN_MIN = 1;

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
  /** Formatting icons beside Aa (Aa itself always shows). */
  formatShown: number;
}

/** Everything in the bar except Search, with a gap between each surface. */
export function fixedWidth(compact = false, formatShown?: number): number {
  const gap = compact ? GAP_COMPACT : GROUP_GAP;
  const formatCount =
    formatShown !== undefined ? 1 + formatShown : compact ? FORMAT_COUNT_COMPACT : FORMAT_COUNT;
  return (
    2 * BAR_PADDING +
    groupWidth(LEFT_COUNT) +
    groupWidth(formatCount) +
    groupWidth(NOTE_ACTION_COUNT) +
    3 * gap
  );
}

/** The narrowest bar that still shows every control without overlap. */
export const MIN_BAR_WIDTH = fixedWidth(true) + SURFACE;

/**
 * `voice`: a microphone sits beside Aa and takes one button's room. In the
 * narrowest bar the last format makes way for it; that one is in the Aa panel.
 */
export function topBarLayout(width: number | null, searchFocused = false, voice = false): TopBarLayout {
  const barWidth = width !== null && voice ? width - SLOT : width;
  const layout = layoutFor(barWidth, searchFocused);
  return voice && layout.form === 'compact' && barWidth! < MIN_BAR_WIDTH ? { ...layout, formatShown: 0 } : layout;
}

function layoutFor(barWidth: number | null, searchFocused: boolean): TopBarLayout {
  const rest = restingLayout(barWidth);
  // Only a visible field grows; the button forms open Search in the centre.
  if (!searchFocused || barWidth === null || (rest.form !== 'full' && rest.form !== 'narrow')) {
    return rest;
  }
  for (let shown = FORMAT_SHOWN_MAX; shown >= FORMAT_SHOWN_MIN; shown--) {
    const room = barWidth - fixedWidth(false, shown);
    if (room >= SEARCH_FOCUSED) return { ...rest, searchWidth: SEARCH_FOCUSED, formatShown: shown };
  }
  // Not even at the fewest icons: take what there is, never less than at rest.
  const room = Math.floor(barWidth - fixedWidth(false, FORMAT_SHOWN_MIN));
  return { ...rest, searchWidth: Math.max(rest.searchWidth, room), formatShown: FORMAT_SHOWN_MIN };
}

function restingLayout(barWidth: number | null): TopBarLayout {
  const full = { form: 'full' as const, searchWidth: SEARCH_FULL, gap: GROUP_GAP, formatShown: FORMAT_SHOWN_MAX };
  // Not measured yet: draw the designed form. Most windows are wide, and one
  // frame of the wrong form beats collapsing Search on every first paint.
  if (barWidth === null) return full;

  const room = barWidth - fixedWidth();
  if (room >= SEARCH_FULL) return full;
  if (room >= SEARCH_MIN) return { ...full, form: 'narrow', searchWidth: Math.floor(room) };
  if (room >= SURFACE) return { ...full, form: 'button', searchWidth: SURFACE };
  return { form: 'compact', searchWidth: SURFACE, gap: GAP_COMPACT, formatShown: 1 };
}
