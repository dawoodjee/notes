import { describe, expect, it } from './harness';
import { DOUBLE_TAP_MS, isSecondTap } from '../lib/notes/doubleTap';

describe('isSecondTap', () => {
  it('a second tap on the same note in time counts', () => {
    expect(isSecondTap({ id: 'a', at: 1000 }, 'a', 1000 + DOUBLE_TAP_MS)).toBe(true);
    expect(isSecondTap({ id: 'a', at: 1000 }, 'a', 1120)).toBe(true);
  });

  it('too late, another note, or no first tap does not', () => {
    expect(isSecondTap({ id: 'a', at: 1000 }, 'a', 1000 + DOUBLE_TAP_MS + 1)).toBe(false);
    expect(isSecondTap({ id: 'a', at: 1000 }, 'b', 1100)).toBe(false);
    expect(isSecondTap(null, 'a', 1100)).toBe(false);
  });

  it('a clock that went backwards does not count', () => {
    expect(isSecondTap({ id: 'a', at: 1000 }, 'a', 900)).toBe(false);
  });
});
