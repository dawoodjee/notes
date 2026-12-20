import { describe, it, expect } from './harness';
import { checkboxSize, readingPadding, READING_WIDTH } from '../lib/layout/readingWidth';
import { TYPE_SCALE } from '../lib/theme/typeScale';

describe('readingPadding: lines stay readable on a wide screen', () => {
  it('uses the whole of a phone or a narrow pane', () => {
    expect(readingPadding(390)).toBe(16);
    expect(readingPadding(0)).toBe(16);
  });
  it('stops the text at the reading width', () => {
    expect(1400 - 16 - readingPadding(1400)).toBe(READING_WIDTH);
  });
});

describe('checkboxSize', () => {
  it('is two thirds of the line, whole points', () => {
    expect([24, 22, 20].map(checkboxSize)).toEqual([16, 15, 13]);
  });
  it('leaves at least 8 between the circle and its text on every device', () => {
    const fits = Object.values(TYPE_SCALE).every((t) => 28 - checkboxSize(t.bodyLineHeight) >= 8);
    expect(fits).toBe(true);
  });
});
