/**
 * One thing open at a time (Adam, 2026-12-20).
 *
 * Menus, the format panel, the Find bar and the sheets each kept their own
 * "am I open", so two could be up at once. Now each one claims the single slot
 * here when it opens, and whatever held it is told to close.
 *
 * A plain module rather than a React context: the claimers live in different
 * overlay roots (a sheet, a portal), and nothing needs to re-render when the
 * slot changes hands.
 *
 * NOT for a dialog raised from inside a sheet (a passcode step, New Folder in
 * the folder picker). That belongs to its sheet, and claiming the slot would
 * close the sheet underneath it.
 */
interface Claim {
  close: () => void;
}

let current: Claim | null = null;

/** Takes the slot, closing whoever had it. Returns how to give it back. */
export function claimOverlay(close: () => void): () => void {
  const previous = current;
  const claim: Claim = { close };
  current = claim;
  previous?.close();
  return () => {
    if (current === claim) current = null;
  };
}
