import { describe, expect, it } from './harness';
import { shouldAnimateList } from '../lib/notes/listMotion';

const list = (ids: string, context = 'all') => ({ context, ids: ids.split('') });

describe('shouldAnimateList', () => {
  it('animates a note added, deleted, or jumping to the top', () => {
    expect(shouldAnimateList(list('abcdef'), list('xabcdef'))).toBe(true);
    expect(shouldAnimateList(list('abcdef'), list('abdef'))).toBe(true);
    expect(shouldAnimateList(list('abcdef'), list('fabcde'))).toBe(true);
  });
  it('stays still when the app opens, or the folder or search changes', () => {
    expect(shouldAnimateList(null, list('abc'))).toBe(false);
    expect(shouldAnimateList(list(''), list('abc'))).toBe(false);
    expect(shouldAnimateList(list('abc'), list('ab', 'work'))).toBe(false);
  });
  it('stays still when sync brings many at once, or nothing changed', () => {
    expect(shouldAnimateList(list('abc'), list('wxyzabc'))).toBe(false);
    expect(shouldAnimateList(list('abcdefgh'), list('hgfedcba'))).toBe(false);
    expect(shouldAnimateList(list('abc'), list('abc'))).toBe(false);
  });
});
