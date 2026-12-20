/**
 * The Apple Notes editing rules. Each case is a document the editor really
 * reports -- the round-trip harness (app/dev-roundtrip.tsx) is where these
 * shapes come from.
 */
import { describe, it, expect } from './harness';
import { LIST_SHORTCUTS, needsTitle, restoresTitleAfterDelete } from '../lib/notes/editingRules';

describe('needsTitle', () => {
  it('Android: an empty note that lost its <h1> seed gets one', () => {
    // What Android's parser hands back for the `<html>\n<h1></h1>\n</html>` seed.
    expect(needsTitle('<html>\n</html>')).toBe(true);
    expect(needsTitle('<html></html>')).toBe(true);
    expect(needsTitle('')).toBe(true);
  });

  it('a blank body line or a zero-width anchor is still empty', () => {
    expect(needsTitle('<html>\n<p></p>\n</html>')).toBe(true);
    expect(needsTitle('<html>\n<p>​</p>\n</html>')).toBe(true);
    expect(needsTitle('<html><br></html>')).toBe(true);
  });

  it('NEVER when the heading survived — toggling would turn it off', () => {
    // iOS and web keep the seed.
    expect(needsTitle('<html>\n<h1></h1>\n</html>')).toBe(false);
    expect(needsTitle('<html><h1></h1></html>')).toBe(false);
    expect(needsTitle('<html><h1>​</h1></html>')).toBe(false);
  });

  it('NEVER when there is text, whatever style it is in', () => {
    expect(needsTitle('<html>\n<p>Body first, on purpose</p>\n</html>')).toBe(false);
    expect(needsTitle('<html>\n<ul>\n<li>Milk</li>\n</ul>\n</html>')).toBe(false);
    expect(needsTitle('<html>\n<h1>Groceries</h1>\n</html>')).toBe(false);
  });
});

describe('LIST_SHORTCUTS', () => {
  it("covers Apple's three list starters", () => {
    const triggers = LIST_SHORTCUTS.map((s) => s.trigger).sort();
    expect(triggers).toEqual(['* ', '- ', '1. ']);
  });
  it("maps them as Apple does: `- ` dashes, `* ` dots, `1. ` numbers", () => {
    const style = (t: string) => LIST_SHORTCUTS.find((s) => s.trigger === t)?.style;
    expect(style('- ')).toBe('dashed_list');
    expect(style('* ')).toBe('unordered_list');
    expect(style('1. ')).toBe('ordered_list');
  });
});

describe('restoresTitleAfterDelete', () => {
  it('a new note keeps its Title', () => {
    expect(restoresTitleAfterDelete('<html>\n<p></p>\n</html>')).toBe(true);
    expect(restoresTitleAfterDelete('<html>\n<br>\n</html>')).toBe(true);
    expect(restoresTitleAfterDelete('')).toBe(true);
  });
  it('a title with words in it keeps its style, text below or not', () => {
    expect(restoresTitleAfterDelete('<html><p>Groceries</p></html>')).toBe(true);
    expect(restoresTitleAfterDelete('<html><p><b>Groceries</b></p><p>Milk</p></html>')).toBe(true);
  });
  it('an empty title above other text can go', () => {
    expect(restoresTitleAfterDelete('<html><p></p><p>Milk</p></html>')).toBe(false);
    expect(restoresTitleAfterDelete('<html><p>\u200B</p><p>Milk</p></html>')).toBe(false);
    expect(restoresTitleAfterDelete('<html>\n<br>\n<p>Milk</p>\n</html>')).toBe(false);
  });
  it('NEVER when the first line is still a heading: the toggle would remove it', () => {
    expect(restoresTitleAfterDelete('<html><h1></h1></html>')).toBe(false);
    expect(restoresTitleAfterDelete('<html><h1>Hi</h1></html>')).toBe(false);
  });
});
