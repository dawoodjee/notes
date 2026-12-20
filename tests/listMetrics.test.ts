import { describe, expect, it } from './harness';
import { listMetrics, textColumn } from '../lib/layout/listMetrics';
import { TYPE_SCALE } from '../lib/theme/typeScale';

const cases = Object.values(TYPE_SCALE).flatMap((t) =>
  ['ios', 'android', 'web'].map((p) => ({ p, column: textColumn(t.bodyLineHeight), m: listMetrics(t.bodyLineHeight, p) }))
);

describe('listMetrics', () => {
  it('starts the text of every kind in the same column', () => {
    for (const { p, m, column } of cases) {
      // iOS leaves the dot's own width out of the indent.
      expect(m.ul.marginLeft + m.ul.gapWidth + (p === 'ios' ? 0 : m.ul.bulletSize)).toBe(column);
      expect(m.ol.marginLeft + m.ol.gapWidth).toBe(column);
      expect(m.ulCheckbox.marginLeft + m.ulCheckbox.boxSize + m.ulCheckbox.gapWidth).toBe(column);
    }
  });
  it('centres every marker on the checkbox', () => {
    for (const { p, m } of cases) {
      const box = m.ulCheckbox.marginLeft + m.ulCheckbox.boxSize / 2;
      expect(m.ul.marginLeft + (p === 'ios' ? 0 : m.ul.bulletSize / 2)).toBe(box);
      expect(m.ol.marginLeft).toBe(box);
    }
  });
});
