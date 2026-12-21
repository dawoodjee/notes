import { describe, it, expect } from './harness';
import {
  lineAt,
  lineKinds,
  lineStart,
  spaceAfterReturn,
  spacedHeadingsBefore,
  type LineKind,
} from '../lib/notes/headingSpacing';

const H: LineKind = 'heading';
const E: LineKind = 'empty';
const T: LineKind = 'text';

describe('headingSpacing — the rule (Adam, 2026-12-21: the line goes after)', () => {
  it('two headings above, each followed by an empty line: space', () => {
    expect(spacedHeadingsBefore([H, E, T, H, E, T, H], 6)).toBe(true);
  });

  it('only the nearest two count', () => {
    expect(spacedHeadingsBefore([H, T, H, E, T, H, E, T, H], 8)).toBe(true);
  });

  it('one of the two not spaced: no space', () => {
    expect(spacedHeadingsBefore([H, E, T, H, T, H], 5)).toBe(false);
    expect(spacedHeadingsBefore([H, T, H, E, T, H], 5)).toBe(false);
  });

  it('fewer than two headings above: no pattern, no space', () => {
    expect(spacedHeadingsBefore([H, E, T, H], 3)).toBe(false);
    expect(spacedHeadingsBefore([T, E, H], 2)).toBe(false);
  });

  it('a heading straight after a heading is not spaced', () => {
    expect(spacedHeadingsBefore([H, H, E, H], 3)).toBe(false);
  });
});

describe('headingSpacing — reading the editor HTML as lines', () => {
  it('headings, paragraphs and empty lines', () => {
    expect(lineKinds('<html>\n<h1>T</h1>\n<br>\n<p>a</p>\n<h2>S</h2>\n</html>')).toEqual([H, E, T, H]);
  });

  it('each list item is a line, nested ones too', () => {
    expect(
      lineKinds('<html><h2>S</h2><ul><li>a<ul data-indent="1"><li>b</li></ul></li><li>c</li></ul><br></html>')
    ).toEqual([H, T, T, T, E]);
  });

  it('a paragraph holding only the anchoring zero-width space is empty', () => {
    expect(lineKinds('<html><p>\u200B</p><p></p></html>')).toEqual([E, E]);
  });

  it('a quote holds its lines without adding one', () => {
    expect(lineKinds('<html><blockquote><p>q</p><p>r</p></blockquote></html>')).toEqual([T, T]);
  });
});

describe('headingSpacing — after a Return on iOS and Android', () => {
  const before = '<html>\n<h1>Title</h1>\n<br>\n<p>intro</p>\n<h2>One</h2>\n<br>\n<p>a</p>\n';
  // The Return at the end of "Two" made the empty line after it.
  const html = `${before}<h2>Two</h2>\n<br>\n<p>b</p>\n</html>`;
  const text = 'Title\n\nintro\nOne\n\na\nTwo\n\nb';

  it('adds the empty line straight after the heading', () => {
    expect(spaceAfterReturn(html, text, 7)).toBe(`${before}<h2>Two</h2><br>\n<br>\n<p>b</p>\n</html>`);
  });

  it('not when the cursor line is not just under a heading', () => {
    expect(spaceAfterReturn(html, text, 8)).toBe(null);
  });

  it('not when an empty line already follows', () => {
    const doubled = `${before}<h2>Two</h2>\n<br>\n<br>\n<p>b</p>\n</html>`;
    expect(spaceAfterReturn(doubled, 'Title\n\nintro\nOne\n\na\nTwo\n\n\nb', 7)).toBe(null);
  });

  it('not when the headings above are not spaced', () => {
    const tight = '<html><h1>Title</h1><p>intro</p><h2>One</h2><p>a</p><h2>Two</h2><br><p>b</p></html>';
    expect(spaceAfterReturn(tight, 'Title\nintro\nOne\na\nTwo\n\nb', 5)).toBe(null);
  });

  it('does nothing when the HTML lines and the text lines disagree', () => {
    expect(spaceAfterReturn(html, `${text}\nextra`, 7)).toBe(null);
  });

  it('a Return at the end of the last line', () => {
    const end = `${before}<h2>Two</h2>\n<br>\n</html>`;
    expect(spaceAfterReturn(end, 'Title\n\nintro\nOne\n\na\nTwo\n', 7)).toBe(`${before}<h2>Two</h2><br>\n<br>\n</html>`);
  });

  it('a Return at the very end of the note, whose empty last line is not written', () => {
    const end = `${before}<h2>Two</h2>\n</html>`;
    expect(spaceAfterReturn(end, 'Title\n\nintro\nOne\n\na\nTwo\n', 7)).toBe(`${before}<h2>Two</h2><br><br>\n</html>`);
  });

  it('line helpers', () => {
    expect(lineAt('ab\ncd\nef', 4)).toBe(1);
    expect(lineStart('ab\ncd\nef', 2)).toBe(6);
    expect(lineStart('ab', 3)).toBe(2);
  });
});
