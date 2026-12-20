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
  it('leaves room for its margin in the bullet column on every device', () => {
    const fits = Object.values(TYPE_SCALE).every((t) => 28 - 8 - checkboxSize(t.bodyLineHeight) >= 0);
    expect(fits).toBe(true);
  });
});
