/**
 * Double tap a note in the list to open it maximised (iPad and web).
 *
 * The first tap opens the note at once, as it always did; only the SECOND tap
 * is special. The usual way to detect a double tap waits ~300 ms after the
 * first to see whether a second follows, which would make every single tap
 * that much slower. Here nothing waits: a second tap simply adds "and
 * maximise" to a note that is already open.
 *
 * A mouse double-click on the web arrives as two presses, so it needs nothing
 * of its own.
 */
export type LastTap = { id: string; at: number } | null;

export const DOUBLE_TAP_MS = 300;

export function isSecondTap(last: LastTap, id: string, at: number, windowMs = DOUBLE_TAP_MS): boolean {
  if (!last || last.id !== id) return false;
  const gap = at - last.at;
  return gap >= 0 && gap <= windowMs;
}
