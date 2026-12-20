import { describe, it, expect } from './harness';
import { checkboxSize } from '../lib/layout/noteMargin';
import { textColumn } from '../lib/layout/listMetrics';
import { TYPE_SCALE } from '../lib/theme/typeScale';

describe('checkboxSize', () => {
  it('is two thirds of the line, whole points', () => {
    expect([26, 24, 18].map(checkboxSize)).toEqual([17, 16, 12]);
  });
  it('leaves 8 between the circle and its text on every device', () => {
    const gaps = Object.values(TYPE_SCALE).map(
      (t) => textColumn(t.bodyLineHeight) - checkboxSize(t.bodyLineHeight)
    );
    expect(gaps).toEqual(gaps.map(() => 8));
  });
});
