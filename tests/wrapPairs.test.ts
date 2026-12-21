import { describe, expect, it } from './harness';
import { wrapPairFor } from '../vendor/react-native-enriched-html/src/web/formats/wrapPairs';

describe('wrapping a selection in a pair', () => {
  it('an opening or closing half gives the same pair', () => {
    expect(wrapPairFor('(', 3)).toEqual(['(', ')']);
    expect(wrapPairFor(')', 3)).toEqual(['(', ')']);
    expect(wrapPairFor(']', 1)).toEqual(['[', ']']);
    expect(wrapPairFor('{', 1)).toEqual(['{', '}']);
  });
  it('straight and curly quotes wrap in their own kind', () => {
    expect(wrapPairFor('"', 2)).toEqual(['"', '"']);
    expect(wrapPairFor("'", 2)).toEqual(["'", "'"]);
    expect(wrapPairFor('\u201D', 2)).toEqual(['\u201C', '\u201D']);
    expect(wrapPairFor('\u2018', 2)).toEqual(['\u2018', '\u2019']);
  });
  it('nothing selected types normally', () => {
    expect(wrapPairFor('(', 0)).toBe(null);
  });
  it('other characters and pasted runs replace the selection', () => {
    expect(wrapPairFor('a', 3)).toBe(null);
    expect(wrapPairFor('<', 3)).toBe(null);
    expect(wrapPairFor('()', 3)).toBe(null);
  });
});
