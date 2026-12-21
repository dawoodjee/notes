import { describe, it, expect } from './harness';
import {
  classRules,
  isHighlightPair,
  keepOnlyHighlights,
} from '../vendor/react-native-enriched-html/src/web/normalization/pastedStyles';

/*
 * Pasting keeps the app's highlight and drops other apps' fonts, sizes and
 * colours (Stage 8 item 5). The inputs are what the normalizer writes, so the
 * same strings are the fixtures for the C copy of the rule (patch 0022).
 */
export const PASTED_STYLE_CASES: [name: string, input: string, expected: string][] = [
  [
    'Google Docs runs lose their font, size and black text',
    '<p><span style="color: #000000; font-size: 11pt; font-family: Arial,sans-serif"><b>Bold</b></span> plain</p>',
    '<p><b>Bold</b> plain</p>',
  ],
  [
    'a red word from a web page loses its colour',
    '<p>a <span style="color: #ff0000; font-size: 11pt">red</span> word</p>',
    '<p>a red word</p>',
  ],
  [
    "the app's own highlight is kept",
    '<p>a <span style="color: #00817B; background-color: #00817B33">mint</span> b</p>',
    '<p>a <span style="color: #00817B; background-color: #00817B33">mint</span> b</p>',
  ],
  [
    'a highlight keeps its colours but loses a font size riding along',
    '<p><span style="color: #A740DB; background-color: #A740DB33; font-size: 14px">x</span></p>',
    '<p><span style="color: #A740DB; background-color: #A740DB33">x</span></p>',
  ],
  [
    "another app's yellow marker is dropped",
    '<p><span style="background-color: yellow">hi</span></p>',
    '<p>hi</p>',
  ],
  [
    'nested: a dropped outer span keeps the kept inner one',
    '<p><span style="font-family: Arial"><span style="color: #006EE7; background-color: rgba(0, 110, 231, 0.2)">in</span> out</span></p>',
    '<p><span style="color: #006EE7; background-color: rgba(0, 110, 231, 0.2)">in</span> out</p>',
  ],
  [
    'spans without a style are left alone',
    '<p><span>plain span</span></p>',
    '<p><span>plain span</span></p>',
  ],
];

describe('pasted styles', () => {
  for (const [name, input, expected] of PASTED_STYLE_CASES) {
    it(name, () => {
      expect(keepOnlyHighlights(input)).toBe(expected);
    });
  }
});

describe('highlight pair', () => {
  it('matches the highlighter, in hex or rgba', () => {
    expect(isHighlightPair('#00817B', '#00817B33')).toBe(true);
    expect(isHighlightPair('rgb(0, 129, 123)', 'rgba(0, 129, 123, 0.2)')).toBe(true);
    expect(isHighlightPair('#abc', '#abc8')).toBe(true);
  });
  it('rejects anything else', () => {
    expect(isHighlightPair('#00817B', undefined)).toBe(false);
    expect(isHighlightPair('#00817B', '#00817B')).toBe(false);
    expect(isHighlightPair('#00817B', '#00817C33')).toBe(false);
    expect(isHighlightPair('#00817B', '#00817B00')).toBe(false);
    expect(isHighlightPair('black', 'yellow')).toBe(false);
  });
});

describe('class rules from a <style> block', () => {
  it("reads Apple's Cocoa HTML Writer rules", () => {
    const css = `p.p1 {margin: 0.0px; font: 21.3px Arial}
span.s2 {font-family: 'Arial-BoldMT'; font-weight: bold}
.loose, li.li3 {color: red}
@media print { span.s9 {display: none} }
div > span.x {color: blue}`;
    expect(classRules(css)).toEqual([
      { tag: 'p', cls: 'p1', decls: 'margin: 0.0px; font: 21.3px Arial' },
      { tag: 'span', cls: 's2', decls: "font-family: 'Arial-BoldMT'; font-weight: bold" },
      { tag: '', cls: 'loose', decls: 'color: red' },
      { tag: 'li', cls: 'li3', decls: 'color: red' },
    ]);
  });
});
