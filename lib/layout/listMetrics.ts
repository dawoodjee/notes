import { checkboxSize } from './readingWidth';

/**
 * Where list markers and list text sit.
 *
 * Two lines, shared by every kind of list at every level, so a note that mixes
 * them still reads as one column:
 *
 *   text     TEXT_COLUMN in from the text of the line above it
 *   markers  centred on the checkbox, which is flush with that text
 *
 * The editor takes a margin and a gap per list kind and reads them differently
 * on each platform: iOS measures to the marker's CENTRE, Android and web to its
 * left edge. That difference lives here and nowhere else.
 */
export const TEXT_COLUMN = 28;
export const BULLET_SIZE = 5;

export function listMetrics(bodyLineHeight: number, platform: string) {
  const boxSize = checkboxSize(bodyLineHeight);
  const centre = boxSize / 2;
  const dot = platform === 'ios' ? { left: centre, width: 0 } : { left: centre - BULLET_SIZE / 2, width: BULLET_SIZE };
  return {
    centre,
    ul: { bulletSize: BULLET_SIZE, marginLeft: dot.left, gapWidth: TEXT_COLUMN - dot.left - dot.width },
    // Every platform centres a one-digit number on the margin.
    ol: { marginLeft: centre, gapWidth: TEXT_COLUMN - centre },
    ulCheckbox: { boxSize, marginLeft: 0, gapWidth: TEXT_COLUMN - boxSize },
  };
}
