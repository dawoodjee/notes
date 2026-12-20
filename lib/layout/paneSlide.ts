/**
 * Sliding the side panes when they open or close.
 *
 * The layout itself changes ONCE, at the start, so a long note re-wraps once
 * instead of on every frame. What moves is only where things are drawn: each
 * pane is pushed back to where it was and then let go.
 */
export interface Panes {
  folders: boolean;
  list: boolean;
}

export interface PaneSlide {
  direction: 'opening' | 'closing';
  /** Which panes are coming or going. */
  moving: Panes;
  /** Their width together: how far everything travels. */
  distance: number;
}

/** What to animate between two states, or null when nothing should slide. */
export function paneSlide(from: Panes, to: Panes, widths: { folders: number; list: number }): PaneSlide | null {
  const moving = { folders: from.folders !== to.folders, list: from.list !== to.list };
  if (!moving.folders && !moving.list) return null;
  // One pane coming while another goes: no single direction, so just switch.
  if (moving.folders && moving.list && to.folders !== to.list) return null;
  const distance = (moving.folders ? widths.folders : 0) + (moving.list ? widths.list : 0);
  if (distance === 0) return null;
  return { direction: (moving.folders ? to.folders : to.list) ? 'opening' : 'closing', moving, distance };
}

/**
 * How far a pane is drawn from its place, `progress` (0 to 1) of the way
 * through. A closing pane leaves to the left; everything else arrives.
 */
export function slideOffset(slide: PaneSlide, isMoving: boolean, progress: number): number {
  if (slide.direction === 'opening') return -slide.distance * (1 - progress);
  return isMoving ? -slide.distance * progress : slide.distance * (1 - progress);
}
