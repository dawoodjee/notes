/**
 * The installed web app without its title strip ("window controls overlay",
 * Chrome and Edge). The page then starts at the very top of the window and the
 * window's own buttons float over it: top left on a Mac, top right on Windows.
 * These are the sums for staying clear of them.
 */
export interface WindowStrip {
  /** How much of each side the window's buttons take, and how tall they are. */
  left: number;
  right: number;
  height: number;
}

export const NO_STRIP: WindowStrip = { left: 0, right: 0, height: 0 };

/** From what the browser reports: the part of the strip the buttons leave free. */
export function stripFrom(
  free: { x: number; width: number; height: number },
  windowWidth: number
): WindowStrip {
  if (free.height <= 0) return NO_STRIP;
  return {
    left: Math.max(0, free.x),
    right: Math.max(0, windowWidth - free.x - free.width),
    height: free.height,
  };
}

export type Pane = 'folders' | 'list' | 'editor';

/** Which sides of the window a pane touches. The editor always has the right. */
export function windowEdges(pane: Pane, open: { folders: boolean; list: boolean }) {
  const leftmost: Pane = open.folders ? 'folders' : open.list ? 'list' : 'editor';
  return { left: pane === leftmost, right: pane === 'editor' };
}

/** A bar's padding on a side: its own, or enough to clear the buttons. */
export const clearOf = (buttons: number, own: number) =>
  buttons > 0 ? Math.max(own, buttons + 8) : own;
