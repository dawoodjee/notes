import { describe, expect, it } from './harness';
import { defaults, nightKey, evaluate, showMoon } from '../lib/theme/midnight';

describe('Midnight', () => {
  it('groups 21 through 05 by the local evening', () => {
    for (let h = 0; h < 24; h++) {
      expect(nightKey(new Date(2027, 0, 1, h))).toBe(h < 6 ? '2026-12-31' : h >= 21 ? '2027-01-01' : null);
    }
  });
  it('respects dismissal, restores the underlying theme and leaves manual daytime choices alone', () => {
    const auto = { ...defaults, auto: true };
    const night = evaluate(auto, 'today');
    expect(night.active).toBe(true);
    expect(evaluate({ ...auto, dismissed: 'today' }, 'today').active).toBe(false);
    expect(evaluate(night, null).active).toBe(false);
    expect(evaluate({ ...auto, active: true }, null).active).toBe(true);
    expect(showMoon(defaults, null)).toBe(false);
    expect(showMoon(defaults, 'today')).toBe(true);
    expect(showMoon(night, null)).toBe(true);
    expect(showMoon({ ...night, icon: false }, 'today')).toBe(false);
  });
});
