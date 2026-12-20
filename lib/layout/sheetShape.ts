/**
 * The shape every sheet takes: the whole screen on a phone, a centred card on
 * iPad and web. Nothing readable shows behind either (Adam, 2026-12-20: a
 * dimmed note list behind Settings was "visually overstimulating").
 */

/** Settings, Sync & Devices, the folder picker. */
export const SHEET_WIDTH = 560;
/** Sign-in and the key screens: one column, one thing to do. */
export const SIGN_IN_WIDTH = 420;

/** Behind a card: the app's own background colour, fully solid (Adam, 2026-12-20). */
export const BACKDROP_OPACITY = 1;

/** Clear space kept around a card. */
const MARGIN = 24;

export type SheetShape =
  | { kind: 'cover' }
  | { kind: 'card'; width: number; height: number };

export function sheetShape({
  phone,
  window,
  insets = { top: 0, bottom: 0 },
  width,
  height,
}: {
  phone: boolean;
  window: { width: number; height: number };
  insets?: { top: number; bottom: number };
  width: number;
  height: number;
}): SheetShape {
  if (phone) return { kind: 'cover' };
  return {
    kind: 'card',
    width: Math.min(width, window.width - MARGIN * 2),
    height: Math.min(height, window.height - insets.top - insets.bottom - MARGIN * 2),
  };
}

/** `#rrggbb` as rgba, for a native prop that takes one colour string. */
export function backdropColour(hex: string, opacity = BACKDROP_OPACITY): string {
  const n = parseInt(hex.slice(1), 16);
  return `rgba(${n >> 16}, ${(n >> 8) & 255}, ${n & 255}, ${opacity})`;
}
