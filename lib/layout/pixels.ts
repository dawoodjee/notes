import { PixelRatio } from 'react-native';

/**
 * Why the notes list cares about parts of a pixel.
 *
 * Android rounds every edge to a pixel by where it lands on the screen. Rows
 * 162.5 pixels tall come out 162 or 163 depending on where they start, and
 * neighbours can disagree about the edge they share: a one-pixel gap draws a
 * line across the whole card, a one-pixel overlap hides the separator.
 *
 * Two things together stop it, and neither is enough alone: rows a whole number
 * of pixels tall, and a list that doesn't start on exactly half a pixel, where
 * the smallest error decides which way an edge goes.
 */
export const wholePixels = (size: number) => PixelRatio.roundToNearestPixel(size);

/** A fiftieth of a pixel: too small to see, enough to be off the exact half. */
export const OFF_THE_HALF_PIXEL = 0.02 / PixelRatio.get();
