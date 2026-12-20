/**
 * Sizes of the format panel, and where it goes. Measured from Adam's recording
 * of Apple Notes on a 390-wide iPhone (iteration 4 plan, Stage 3).
 */
export interface Rect {
  x: number;
  y: number;
  width: number;
  height: number;
}

/** A row of styles or a capsule of buttons. */
export const ROW_HEIGHT = 43;
/** Between rows, on the phone. */
export const ROW_GAP = 14;

/** The phone's bar above the keyboard. */
export const BAR = { height: 48, side: 12, aboveKeyboard: 13, pitch: 54, circle: 40 } as const;
/** The phone's panel in the keyboard's place. */
export const DOCK = { side: 8, radius: 36 } as const;

const WIDTH = 336;
/** The list that web opens with a mouse. */
export const LIST_WIDTH = 280;
const EDGE = 8;
const GAP = 8;

/**
 * Centred under the button, pushed in from the window's edges, and never taller
 * than the room below it: a short window scrolls the panel, not the page.
 */
export function placeUnder(
  anchor: Rect,
  window: { width: number; height: number },
  wanted = WIDTH
) {
  const width = Math.min(wanted, window.width - EDGE * 2);
  const centred = anchor.x + anchor.width / 2 - width / 2;
  const left = Math.max(EDGE, Math.min(centred, window.width - width - EDGE));
  const top = anchor.y + anchor.height + GAP;
  return { left, top, width, maxHeight: Math.max(ROW_HEIGHT * 2, window.height - top - EDGE) };
}
