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
