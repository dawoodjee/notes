/** The longest a line of a note gets. Past about this, the eye loses its place. */
export const READING_WIDTH = 720;
const SIDE = 16;

/**
 * Padding on the right of the note. The left edge stays put, in line with the
 * buttons above it, so opening or closing a pane doesn't move the text.
 */
export function readingPadding(paneWidth: number): number {
  return Math.max(SIDE, Math.round(paneWidth - SIDE - READING_WIDTH));
}

/** A checkbox is two thirds of the line it sits on: 16 on a phone. */
export function checkboxSize(lineHeight: number): number {
  return Math.round((lineHeight * 2) / 3);
}
