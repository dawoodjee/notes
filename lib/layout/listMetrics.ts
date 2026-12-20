import { checkboxSize } from './noteMargin';

/**
 * Where list markers and list text sit.
 *
 * Two lines, shared by every kind of list at every level, so a note that mixes
 * them still reads as one column:
 *
 *   text     textColumn() in from the text of the line above it
 *   markers  centred on the checkbox, which is flush with that text
 *
 * The editor takes a margin and a gap per list kind and reads them differently
 * on each platform: iOS measures to the marker's CENTRE, Android and web to its
 * left edge. That difference lives here and nowhere else.
 */
/** Between a checkbox and its text. A dash ends up 10 from its own, as Apple's
 *  does (8.5); at the old 18 the two looked unrelated. */
const GAP = 8;
export const BULLET_SIZE = 5;

export const textColumn = (bodyLineHeight: number) => checkboxSize(bodyLineHeight) + GAP;

export function listMetrics(bodyLineHeight: number, platform: string) {
  const boxSize = checkboxSize(bodyLineHeight);
  const column = textColumn(bodyLineHeight);
  const centre = boxSize / 2;
  const dot = platform === 'ios' ? { left: centre, width: 0 } : { left: centre - BULLET_SIZE / 2, width: BULLET_SIZE };
  return {
    centre,
    ul: { bulletSize: BULLET_SIZE, marginLeft: dot.left, gapWidth: column - dot.left - dot.width },
    // Every platform centres a one-digit number on the margin.
    ol: { marginLeft: centre, gapWidth: column - centre },
    ulCheckbox: { boxSize, marginLeft: 0, gapWidth: column - boxSize },
  };
}
