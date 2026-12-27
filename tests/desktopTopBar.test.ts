import { describe, it, expect } from './harness';
import {
  MIN_BAR_WIDTH,
  SEARCH_FOCUSED,
  SEARCH_FULL,
  SEARCH_MIN,
  FORMAT_SHOWN_MAX,
  fixedWidth,
  topBarLayout,
} from '../lib/layout/desktopTopBar';
import { SLOT, SURFACE } from '../lib/layout/chromeMetrics';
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

describe('topBarLayout — a focused field grows by taking formatting room, never Aa', () => {
  const at = (w: number) => topBarLayout(w, true);

  it('room to spare: double width, every icon stays', () => {
    const w = fixedWidth(false, FORMAT_SHOWN_MAX) + SEARCH_FOCUSED;
    expect(at(w).searchWidth).toBe(SEARCH_FOCUSED);
    expect(at(w).formatShown).toBe(FORMAT_SHOWN_MAX);
  });

  it('a little short: the rightmost icon goes first', () => {
    const w = fixedWidth(false, FORMAT_SHOWN_MAX) + SEARCH_FOCUSED - 1;
    expect(at(w).searchWidth).toBe(SEARCH_FOCUSED);
    expect(at(w).formatShown).toBe(FORMAT_SHOWN_MAX - 1);
  });

  it('never fewer than one icon beside Aa; then the field takes what is left', () => {
    const w = fixedWidth(false, 1) + SEARCH_FOCUSED - 50;
    expect(at(w).formatShown).toBe(1);
    expect(at(w).searchWidth).toBe(SEARCH_FOCUSED - 50);
  });

  it('never narrower than at rest, and the button forms do not grow', () => {
    for (let w = MIN_BAR_WIDTH; w <= 1600; w++) {
      const rest = topBarLayout(w);
      const focused = at(w);
      if (focused.searchWidth < rest.searchWidth) throw new Error(`shrank at ${w}`);
      if (rest.form === 'button' || rest.form === 'compact') {
        if (focused.searchWidth !== rest.searchWidth) throw new Error(`button grew at ${w}`);
      }
    }
    expect(true).toBe(true);
  });

  it('focused, it still FITS', () => {
    for (let w = MIN_BAR_WIDTH; w <= 1600; w++) {
      const { form: f, searchWidth, formatShown } = at(w);
      if (f === 'button' || f === 'compact') continue;
      if (fixedWidth(false, formatShown) + searchWidth > w) throw new Error(`overflow at ${w}`);
    }
    expect(true).toBe(true);
  });
});

describe('topBarLayout: with a microphone', () => {
  it('everything still fits, at every width', () => {
    for (let w = MIN_BAR_WIDTH; w < 1200; w += 7) {
      const { form: f, searchWidth, formatShown } = topBarLayout(w, false, true);
      expect(fixedWidth(f === 'compact', formatShown) + SLOT + searchWidth <= w).toBe(true);
    }
  });
});
