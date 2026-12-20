import { describe, it, expect } from './harness';
import {
  MIN_BAR_WIDTH,
  SEARCH_FULL,
  SEARCH_MIN,
  fixedWidth,
  topBarLayout,
} from '../lib/layout/desktopTopBar';
import { SURFACE } from '../lib/layout/chromeMetrics';
import { WIDE_LAYOUT_MIN_WIDTH } from '../lib/layout/editorChrome';

const form = (w: number | null) => topBarLayout(w).form;

describe('topBarLayout — each step starts exactly where it fits', () => {
  const fixed = fixedWidth();
  it('full, narrow, button, compact', () => {
    expect(form(fixed + SEARCH_FULL)).toBe('full');
    expect(form(fixed + SEARCH_FULL - 1)).toBe('narrow');
    expect(form(fixed + SEARCH_MIN)).toBe('narrow');
    expect(form(fixed + SEARCH_MIN - 1)).toBe('button');
    expect(form(fixed + SURFACE)).toBe('button');
    expect(form(fixed + SURFACE - 1)).toBe('compact');
  });

  it('narrow gives the field exactly what is left', () => {
    expect(topBarLayout(fixed + 150).searchWidth).toBe(150);
  });

  it('not measured yet: the designed form, not a collapsed one', () => {
    expect(topBarLayout(null).searchWidth).toBe(SEARCH_FULL);
  });
});

describe('topBarLayout — whatever it returns FITS', () => {
  it('fixed parts plus Search never exceed the bar, from the minimum up', () => {
    for (let w = MIN_BAR_WIDTH; w <= 1600; w++) {
      const { form: f, searchWidth } = topBarLayout(w);
      if (fixedWidth(f === 'compact') + searchWidth > w) throw new Error(`overflow at ${w}`);
    }
    expect(true).toBe(true);
  });

  it('the narrowest wide window, with the note list open, still has room', () => {
    // 320 list + 2 borders. Below 768 the phone bar takes over.
    expect(WIDE_LAYOUT_MIN_WIDTH - 322 >= MIN_BAR_WIDTH).toBe(true);
  });
});
