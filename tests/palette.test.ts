import { readFileSync } from 'node:fs';
import { join } from 'node:path';

import { cssChannels, cssVariable, MINIMAL_PALETTE, PALETTE } from '../lib/theme/palette';
import { colorsFor } from '../lib/theme/themes';
import type { AvailableTheme } from '../lib/theme/themeChoice';
import { TINTS } from '../lib/theme/tints';
import { MIN_TEXT, TYPE_SCALE } from '../lib/theme/typeScale';
import { describe, expect, it } from './harness';

const css = readFileSync(join(__dirname, '..', 'global.css'), 'utf8');

/** The declarations of the first block opened by `selector` at/after `from`. */
const block = (selector: string, from = 0) => {
  const start = css.indexOf('{', css.indexOf(selector, from));
  return css.slice(start, css.indexOf('}', start));
};

const lin = (c: number) => {
  const s = c / 255;
  return s <= 0.03928 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4;
};
const lum = (hex: string) => {
  const [r, g, b] = cssChannels(hex).split(' ').map(Number);
  return 0.2126 * lin(r!) + 0.7152 * lin(g!) + 0.0722 * lin(b!);
};
const contrast = (a: string, b: string) => {
  const [lo, hi] = [lum(a), lum(b)].sort((x, y) => x - y);
  return (hi! + 0.05) / (lo! + 0.05);
};

describe('palette — global.css repeats it exactly', () => {
  const blocks = [
    ['light default', 'light', block(':root {')],
    ['system dark', 'dark', block(':root {', css.indexOf('prefers-color-scheme: dark'))],
    ['forced dark', 'dark', block(':root.dark {')],
    ['forced light', 'light', block(':root.light {')],
  ] as const;
  for (const [name, scheme, body] of blocks) {
    it(name, () => {
      const wrong = Object.entries({ ...PALETTE[scheme], ...TINTS.flat[scheme] })
        .filter(([t, hex]) => !body.includes(`${cssVariable(t)}: ${cssChannels(hex)};`))
        .map(([t]) => t);
      expect(wrong).toEqual([]);
    });
  }
});

describe('palette — readable, and never pure', () => {
  for (const [name, scheme, p] of [
    ['moss', 'light', PALETTE.light],
    ['moss', 'dark', PALETTE.dark],
    ['minimal', 'light', MINIMAL_PALETTE.light],
    ['minimal', 'dark', MINIMAL_PALETTE.dark],
  ] as const) {
    it(`${name} ${scheme}: text is at least 4.5:1 on every surface it sits on`, () => {
      const failing: string[] = [];
      for (const surface of ['background', 'secondary', 'card', 'popover'] as const) {
        for (const text of ['foreground', 'mutedForeground', 'destructive'] as const) {
          if (contrast(p[text], p[surface]) < 4.5) failing.push(`${text} on ${surface}`);
        }
      }
      if (contrast(p.foreground, p.muted) < 4.5) failing.push('foreground on muted');
      expect(failing).toEqual([]);
    });
    it(`${name} ${scheme}: no pure white or black`, () => {
      const pure = Object.values(p).filter((h) => h === '#ffffff' || h === '#000000');
      expect(pure).toEqual([]);
    });
  }
});

const over = (top: string, under: string, alpha: number) => {
  const [a, b] = [top, under].map((h) => cssChannels(h).split(' ').map(Number));
  const mixed = a!.map((c, i) => Math.round(c * alpha + b![i]! * (1 - alpha)));
  return '#' + mixed.map((c) => c.toString(16).padStart(2, '0')).join('');
};

describe('tints', () => {
  for (const scheme of ['light', 'dark'] as const) {
    it(`${scheme}: text is readable on every theme's button and selected row`, () => {
      for (const name of Object.keys(TINTS) as AvailableTheme[]) {
        const t = colorsFor(name, scheme);
        const p = t;
        const pairs = [t.tintButton, over(t.tintFill, p.secondary, 0.2), over(t.tintFill, t.tintFade, 0.2)];
        const low = pairs.filter((bg) => contrast(p.foreground, bg) < 4.5);
        if (contrast(p.mutedForeground, t.tintFade) < 4.5) low.push('counts on the folder pane');
        expect([name, ...low]).toEqual([name]);
      }
    });
    it(`${scheme}: Moss and Minimal links are readable on every surface`, () => {
      for (const name of ['flat', 'minimal'] as const) {
        const c = colorsFor(name, scheme);
        const low = [c.background, c.secondary, c.card].filter((bg) => contrast(c.tint, bg) < 4.5);
        // Minimal's selected folder: moss text and a grey count on grey.
        if (name === 'minimal') {
          if (contrast(c.tint, c.muted) < 4.5) low.push('selected folder');
          if (contrast(c.mutedForeground, c.muted) < 4.5) low.push('its count');
        }
        expect([name, ...low]).toEqual([name]);
      }
    });
    it(`${scheme}: struck text is readable, at the strength every editor draws it`, () => {
      const at = join(__dirname, '..', 'vendor', 'react-native-enriched-html');
      const kt = 'android/src/main/java/com/swmansion/enriched/common/spans/EnrichedStrikeThroughSpan.kt';
      const drawn = [
        ['ios/styles/StrikethroughStyle.mm', 'alpha * 0.68]'],
        [kt, '* 0.68f'],
        ['src/web/EnrichedText.css', 'color: color-mix(in srgb, currentColor 68%'],
      ] as const;
      expect(drawn.filter(([file, text]) => !readFileSync(join(at, file), 'utf8').includes(text))).toEqual([]);
      for (const name of Object.keys(TINTS) as AvailableTheme[]) {
        const c = colorsFor(name, scheme);
        expect([name, contrast(over(c.foreground, c.background, 0.68), c.background) >= 4.5]).toEqual([name, true]);
      }
    });
    // A quiet block on purpose: Adam picked the note list's own grey (2026-12-23).
    it(`${scheme}: monospace text is readable, and its block stands out from the note`, () => {
      for (const name of Object.keys(TINTS) as AvailableTheme[]) {
        const c = colorsFor(name, scheme);
        expect([name, contrast(c.foreground, c.code) >= 4.5, contrast(c.code, c.background) >= 1.08]).toEqual([name, true, true]);
        expect(lum(c.code) > lum(c.background)).toBe(scheme === 'dark');
      }
    });
  }
});

describe('typeScale', () => {
  it('nothing is below the minimum', () => {
    const small = Object.values(TYPE_SCALE).flatMap((s) => Object.values(s)).filter((n) => n < MIN_TEXT);
    expect(small).toEqual([]);
  });
  it('note text and list title stay within a point of each other', () => {
    for (const s of Object.values(TYPE_SCALE)) expect(s.body - s.listTitle).toBe(1);
  });
  it('headings step down to the body', () => {
    for (const s of Object.values(TYPE_SCALE)) {
      expect(s.title > s.heading && s.heading > s.subheading && s.subheading > s.body).toBe(true);
    }
  });
});
