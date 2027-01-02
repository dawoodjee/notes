/** What an image is made into before it is kept. Measured in dev-docs/parity-plan.md, stage 4b. */

export const LONGEST_SIDE = 2048;
export const WEBP_QUALITY = 0.85;
/** Where the browser can show WebP but not make it (Safari). */
export const JPEG_QUALITY = 0.7;
/** What is accepted to begin with, and what an image may be once made smaller and encrypted. */
export const MAX_INPUT = 50 * 1024 * 1024;
export const MAX_FILE = 5 * 1024 * 1024;

export function fitInside(width: number, height: number, longest = LONGEST_SIDE): { width: number; height: number } {
  const scale = Math.min(1, longest / Math.max(width, height));
  return { width: Math.max(1, Math.round(width * scale)), height: Math.max(1, Math.round(height * scale)) };
}

/**
 * Screenshots are often smaller as PNG, and stay sharp. JPEG has no see-through
 * parts, so there a picture with them stays PNG whatever its size.
 */
export function keepPng(sizes: { png: number; other: number; otherType: string; seeThrough: boolean }): boolean {
  return sizes.png <= sizes.other || (sizes.seeThrough && sizes.otherType === 'image/jpeg');
}

export const isTooBig = (input: number, file: number) => input > MAX_INPUT || file > MAX_FILE;
