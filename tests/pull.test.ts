import { describe, expect, it } from './harness';
import { dragFor, pullDistance, staysOpen } from '../lib/notes/pull';

describe('pulling the list down', () => {
  it('follows the finger, always less than it and less and less', () => {
    let last = 0;
    let lastStep = Infinity;
    for (let d = 20; d <= 1000; d += 20) {
      const now = pullDistance(d);
      expect(now > last && now < d).toBe(true);
      expect(now - last < lastStep).toBe(true);
      lastStep = now - last;
      last = now;
    }
    expect(pullDistance(1e9) <= 400).toBe(true);
  });
  it('never goes above the top', () => {
    expect(pullDistance(-50)).toBe(0);
    expect(dragFor(0)).toBe(0);
  });
  it('picks up where it was caught', () => {
    for (const d of [1, 30, 64, 150, 390]) expect(Math.abs(pullDistance(dragFor(d)) - d) < 0.001).toBe(true);
  });
  it('stays open only when most of the saying shows', () => {
    expect(staysOpen(44, 64)).toBe(false);
    expect(staysOpen(45, 64)).toBe(true);
    expect(staysOpen(10, 0)).toBe(false);
  });
});
