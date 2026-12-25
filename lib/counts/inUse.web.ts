/**
 * A tab left open all day isn't use. On the web it takes the window in front
 * AND a key, a click or a scroll in the last two minutes.
 */
const STILL_HERE_MS = 2 * 60_000;
let lastTouch = Date.now();

if (typeof window !== 'undefined') {
  for (const event of ['keydown', 'pointerdown', 'wheel', 'touchmove']) {
    window.addEventListener(event, () => (lastTouch = Date.now()), { capture: true, passive: true });
  }
}

export const inUse = (): boolean =>
  document.visibilityState === 'visible' && document.hasFocus() && Date.now() - lastTouch < STILL_HERE_MS;
