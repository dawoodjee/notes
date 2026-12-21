import { describe, expect, it } from './harness';
import {
  COUNTED,
  FIRST_USE,
  countUse,
  readFormatUse,
  noteLast,
  besideAa,
  FIRST_LAST,
  updatePair,
  type FormatUse,
} from '../lib/notes/formatUse';
import type { ToolKey } from '../lib/notes/toolbarContext';

const use = (key: ToolKey, times: number, from: FormatUse = FIRST_USE) =>
  Array.from({ length: times }).reduce<FormatUse>((u) => countUse(u, key), from);

describe('formatUse: the two buttons beside Aa', () => {
  it('starts as bold and highlight', () => {
    expect(updatePair(FIRST_USE).pair.join()).toBe('bold,highlight');
  });

  it('a newcomer needs a clear lead, and takes the less used place', () => {
    const bold = use('bold', 10);
    expect(updatePair(use('italic', 4, bold)).pair.join()).toBe('bold,highlight');
    expect(updatePair(use('italic', 5, bold)).pair.join()).toBe('bold,italic');
  });

  it('two used about equally do not swap back and forth', () => {
    const both = updatePair(use('italic', 10, use('bold', 10)));
    expect(updatePair(use('underline', 12, both)).pair.join()).toBe('bold,italic');
  });

  it('both places can change at once', () => {
    const pair = updatePair(use('underline', 8, use('italic', 9))).pair;
    expect([...pair].sort().join()).toBe('italic,underline');
  });

  it('NEVER the checklist, however much it is used', () => {
    expect(use('checklist', 100)).toBe(FIRST_USE);
    expect((COUNTED as readonly string[]).includes('checklist')).toBe(false);
  });

  it('old habits fade: a new one overtakes a much larger old count', () => {
    const old = updatePair(use('bold', 190));
    const now = updatePair(use('italic', 150, use('highlight', 5, old)));
    expect(now.pair.includes('italic')).toBe(true);
    expect((now.counts.bold ?? 0) < 100).toBe(true);
  });

  it('anything unreadable starts fresh', () => {
    for (const bad of [null, 'x', 3, [], { pair: ['bold', 'bold'] }, { pair: ['checklist', 'bold'] }]) {
      expect(readFormatUse(bad).pair.join()).toBe('bold,highlight');
    }
    const saved = updatePair(use('italic', 9));
    expect(JSON.stringify(readFormatUse(JSON.parse(JSON.stringify(saved))))).toBe(JSON.stringify(saved));
  });
});

describe('formatUse: what you last used, beside Aa (Stage 8b)', () => {
  it('starts as Heading, Bulleted list, Bold', () => {
    expect(besideAa(FIRST_USE.last).join()).toBe('heading2,bulletList,bold');
  });

  it('each kind takes its own slot', () => {
    let u = noteLast(FIRST_USE, 'heading3');
    u = noteLast(u, 'checklist');
    u = noteLast(u, 'italic');
    expect(besideAa(u.last).join()).toBe('heading3,checklist,italic');
  });

  it('indent, outdent, body and the colour are not remembered', () => {
    for (const key of ['indent', 'outdent', 'body', 'textColor', 'codeBlock'] as const) {
      expect(noteLast(FIRST_USE, key)).toBe(FIRST_USE);
    }
  });

  it("an older app's setting, with no record, reads as the defaults", () => {
    expect(readFormatUse({ counts: { bold: 3 }, pair: ['bold', 'italic'] }).last).toEqual(FIRST_LAST);
    const back = readFormatUse({ last: { heading: 'heading', list: 'nope', tool: 'code' } }).last;
    expect(back).toEqual({ heading: 'heading', list: 'bulletList', tool: 'code' });
  });
});
