import { describe, expect, it } from './harness';
import { SAYINGS, formatSaying, nextSayingIndex, sayingSearchUrl } from '../lib/notes/sayings';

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

  it('searches for its words and a known source, never "unknown author"', () => {
    const q = (s: (typeof SAYINGS)[number]) => new URL(sayingSearchUrl(s)).searchParams.get('q');
    expect(q({ text: 'Every day is a good day.', from: 'after Yunmen' })).toBe('Every day is a good day. Yunmen meaning');
    expect(q({ text: 'Tea first; & then?', from: 'unknown author' })).toBe('Tea first; & then? meaning');
    for (const s of SAYINGS) expect(q(s)!.startsWith(s.text) && !q(s)!.includes('unknown')).toBe(true);
  });

  it('the extremes of the random source stay in range', () => {
    expect(nextSayingIndex(null, () => 0)).toBe(0);
    expect(nextSayingIndex(null, () => 0.9999999)).toBe(SAYINGS.length - 1);
    expect(nextSayingIndex(0, () => 0)).toBe(1);
    expect(nextSayingIndex(SAYINGS.length - 1, () => 0.9999999)).toBe(SAYINGS.length - 2);
  });
});
