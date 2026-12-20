/**
 * Space on each side of a note's text. Apple Notes leaves 23 on a Mac and 26 on
 * an iPhone. Lines run the pane's full width between them, as Apple's do
 * (Adam, 2026-12-20: text wrapped too soon under a 720 limit).
 */
export const NOTE_MARGIN = 24;

/** A checkbox is two thirds of the line it sits on: 17 on a phone. */
export function checkboxSize(lineHeight: number): number {
  return Math.round((lineHeight * 2) / 3);
}
