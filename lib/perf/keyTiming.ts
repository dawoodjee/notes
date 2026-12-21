/**
 * Stage 8 measuring, off unless a build sets EXPO_PUBLIC_KEY_TIMING=1.
 * Lines go to the device log with a KEYTIME tag.
 */
export const KEY_TIMING = process.env.EXPO_PUBLIC_KEY_TIMING === '1';

/** Logs each render of a component, with the time since the last one. */
export function logRender(name: string): void {
  if (!KEY_TIMING) return;
  console.log(`KEYTIME render ${name} ${performance.now().toFixed(1)}`);
}

/** Logs a stall whenever the JavaScript thread could not run a 20 ms timer for 80 ms or more. */
if (KEY_TIMING) {
  let last = performance.now();
  setInterval(() => {
    const now = performance.now();
    const gap = now - last;
    last = now;
    if (gap >= 80) console.log(`KEYTIME jsstall ${gap.toFixed(0)} ms`);
  }, 20);
}

/** Logs how long a piece of work took. */
export function logSpan(name: string, start: number, extra = ''): void {
  if (!KEY_TIMING) return;
  console.log(`KEYTIME span ${name} ${(performance.now() - start).toFixed(1)} ms ${extra}`);
}
