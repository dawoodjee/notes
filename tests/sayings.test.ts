import { describe, expect, it } from './harness';
import { SAYINGS, formatSaying, nextSayingIndex } from '../lib/notes/sayings';

describe('sayings', () => {
  it('there are 100, all different', () => {
    expect(SAYINGS.length).toBe(100);
    expect(new Set(SAYINGS.map((s) => s.text)).size).toBe(100);
  });

  // iOS shows the saying alone on one line: 52 characters fit an iPhone SE.
  // Android wraps, so the attribution fits there.
  it('each fits one line on the smallest iPhone, two with its source', () => {
    for (const s of SAYINGS) {
      expect(s.text.length <= 52).toBe(true);
      expect(formatSaying(s).length <= 90).toBe(true);
      expect(s.text.includes('\n')).toBe(false);
      expect(s.from.length > 0).toBe(true);
    }
  });

  it('the next is always in range and never the one just shown', () => {
    let prev: number | null = null;
    for (let i = 0; i < 2000; i++) {
      const next = nextSayingIndex(prev);
      expect(next >= 0 && next < SAYINGS.length).toBe(true);
      expect(next === prev).toBe(false);
      prev = next;
    }
  });

  it('the extremes of the random source stay in range', () => {
    expect(nextSayingIndex(null, () => 0)).toBe(0);
    expect(nextSayingIndex(null, () => 0.9999999)).toBe(SAYINGS.length - 1);
    expect(nextSayingIndex(0, () => 0)).toBe(1);
    expect(nextSayingIndex(SAYINGS.length - 1, () => 0.9999999)).toBe(SAYINGS.length - 2);
  });
});
