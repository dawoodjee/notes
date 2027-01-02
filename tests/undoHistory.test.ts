import { describe, it, expect } from './harness';
import {
  adoptRendition,
  canRedo,
  canUndo,
  markBoundary,
  recordEdit,
  recordLinkChange,
  recordSelection,
  redo,
  resetTo,
  undo,
  createHistory,
  resumeOrReset,
  takeVersion,
  UNDO_IDLE_MS,
} from '../lib/notes/undoHistory';
import {
  clearUndoStore,
  getStoredHistory,
  storeHistory,
  UNDO_STORE_LIMIT,
} from '../lib/notes/undoStore';

const T = 1_000_000;
const base = () => resetTo(createHistory(), '<p>a</p>');

describe('undoHistory — what one step is', () => {
  it('one link action between typing bursts, including its delayed preview', () => {
    let h = recordEdit(base(), 'typed', T);
    h = recordLinkChange(h, 'card', T + 1, 'link');
    h = recordLinkChange(h, 'card with title', T + 2, 'preview');
    h = recordEdit(h, 'more', T + 3);
    const before = undo(h)!;
    expect(before.apply.html).toBe('card with title');
    expect(undo(before.history)!.apply.html).toBe('typed');
    expect(redo(before.history)!.apply.html).toBe('more');
  });

  it('a burst of typing is one step, back to before the burst', () => {
    let h = base();
    h = recordEdit(h, '<p>ab</p>', T);
    h = recordEdit(h, '<p>abc</p>', T + 100);
    h = recordEdit(h, '<p>abcd</p>', T + 200);
    const r = undo(h)!;
    expect(r.apply.html).toBe('<p>a</p>');
    expect(canUndo(r.history)).toBe(false);
  });

  it('dashes that become a divider are a step: undo brings the dashes back', () => {
    let h = base();
    h = recordEdit(h, '<p>a</p><p>---</p>', T);
    h = recordEdit(h, '<p>a</p><hr><br>', T + 100);
    const r = undo(h)!;
    expect(r.apply.html).toBe('<p>a</p><p>---</p>');
    expect(undo(r.history)!.apply.html).toBe('<p>a</p>');
  });

  it('a pause longer than the idle gap starts a new step', () => {
    let h = base();
    h = recordEdit(h, '<p>ab</p>', T);
    h = recordEdit(h, '<p>abc</p>', T + UNDO_IDLE_MS + 1);
    expect(undo(h)!.apply.html).toBe('<p>ab</p>');
  });

  it('a toolbar action starts a step; typing straight after it joins that step', () => {
    let h = base();
    h = recordEdit(h, '<p>ab</p>', T);
    h = markBoundary(h);
    h = recordEdit(h, '<p><b>ab</b></p>', T + 50);
    h = recordEdit(h, '<p><b>ab</b>c</p>', T + 100);
    // One undo removes the bold AND the "c" typed within the idle gap after
    // it. Pinned because it is a visible choice (Apple splits these).
    expect(undo(h)!.apply.html).toBe('<p>ab</p>');
  });
});

describe('undoHistory — redo', () => {
  it('undo then redo returns to where you were', () => {
    let h = base();
    h = recordEdit(h, '<p>ab</p>', T);
    const u = undo(h)!;
    const r = redo(u.history)!;
    expect(r.apply.html).toBe('<p>ab</p>');
    expect(canRedo(r.history)).toBe(false);
    expect(canUndo(r.history)).toBe(true);
  });

  it('a new edit after undo throws the redo away', () => {
    let h = base();
    h = recordEdit(h, '<p>ab</p>', T);
    const u = undo(h)!;
    expect(canRedo(u.history)).toBe(true);
    const typed = recordEdit(u.history, '<p>ax</p>', T + 5000);
    expect(canRedo(typed)).toBe(false);
  });

  it('the editor re-serialising a restored version is not a new edit', () => {
    let h = base();
    h = recordEdit(h, '<p>ab</p>', T);
    const u = undo(h)!;
    const adopted = adoptRendition(u.history, '<p>a</p>\n');
    expect(canRedo(adopted)).toBe(true);
    expect(adopted.current!.html).toBe('<p>a</p>\n');
  });
});

describe('undoHistory — the caret', () => {
  it('undo restores the caret where it was when that version was current', () => {
    let h = base();
    h = recordSelection(h, 1, 1);
    h = recordEdit(h, '<p>ab</p>', T);
    h = recordSelection(h, 2, 2);
    const u = undo(h)!;
    expect([u.apply.start, u.apply.end]).toEqual([1, 1]);
    expect([redo(u.history)!.apply.start, redo(u.history)!.apply.end]).toEqual([2, 2]);
  });

  it('iPhone and iPad report the caret before the text: undo still puts it where typing began', () => {
    let h = base();
    h = recordSelection(h, 1, 1, T - 5000);
    // One key press: the caret (reported twice), then the text.
    h = recordSelection(h, 2, 2, T);
    h = recordSelection(h, 2, 2, T + 3);
    h = recordEdit(h, '<p>ab</p>', T + 5);
    // The rest of the word.
    h = recordSelection(h, 3, 3, T + 200);
    h = recordEdit(h, '<p>abc</p>', T + 205);
    const u = undo(h)!;
    expect([u.apply.start, u.apply.end]).toEqual([1, 1]);
    expect([redo(u.history)!.apply.start, redo(u.history)!.apply.end]).toEqual([3, 3]);
  });

  it('a caret the person moved themself, well before typing, is where undo goes', () => {
    let h = base();
    h = recordSelection(h, 0, 0, T - 5000);
    h = recordSelection(h, 1, 1, T - 400);
    h = recordEdit(h, '<p>ab</p>', T);
    expect(undo(h)!.apply.start).toBe(1);
  });

  it('nothing to undo on a freshly opened note', () => {
    expect(undo(base())).toBe(null);
    expect(redo(base())).toBe(null);
  });
});

describe('undoHistory — reopening a note (kept until the app closes)', () => {
  it('picks the history back up when the note is unchanged', () => {
    let h = base();
    h = recordEdit(h, '<p>ab</p>', T);
    const reopened = resumeOrReset(h, ['<p>ab</p>']);
    expect(undo(reopened)!.apply.html).toBe('<p>a</p>');
  });

  it('keeps the history when the note changed while away: their edit is the newest step', () => {
    let h = base();
    h = recordEdit(h, '<p>ab</p>', T);
    const reopened = resumeOrReset(h, ['<p>ab and theirs</p>']);
    expect(reopened.current!.html).toBe('<p>ab and theirs</p>');
    const back = undo(reopened)!;
    expect(back.apply.html).toBe('<p>ab</p>');
    expect(undo(back.history)!.apply.html).toBe('<p>a</p>');
    expect(redo(back.history)!.apply.html).toBe('<p>ab and theirs</p>');
  });

  it('the same words in another spelling are not a step', () => {
    let h = base();
    h = recordEdit(h, '<p>ab</p>', T);
    const reopened = resumeOrReset(h, ['<html><p>ab</p>\n</html>'], () => true);
    expect(reopened.past.length).toBe(1);
    expect(reopened.current!.html).toBe('<html><p>ab</p>\n</html>');
  });

  it('matches either form of the opening body (stored or migrated)', () => {
    let h = base();
    h = recordEdit(h, '<html><p>ab</p></html>', T);
    expect(canUndo(resumeOrReset(h, ['<p>ab</p>', '<html><p>ab</p></html>']))).toBe(true);
  });

  it('the first edit after reopening is its own step', () => {
    let h = base();
    h = recordEdit(h, '<p>ab</p>', T);
    let r = resumeOrReset(h, ['<p>ab</p>']);
    r = recordEdit(r, '<p>abc</p>', T + 10); // within the idle gap of the last edit
    expect(undo(r)!.apply.html).toBe('<p>ab</p>');
  });

  it('a first visit starts with nothing to undo', () => {
    expect(canUndo(resumeOrReset(undefined, ['<p>x</p>']))).toBe(false);
  });
});

describe('undoStore — per note, most recent kept', () => {
  it('stores and returns each note separately', () => {
    clearUndoStore();
    storeHistory('a', resetTo(createHistory(), '<p>a</p>'));
    storeHistory('b', resetTo(createHistory(), '<p>b</p>'));
    expect(getStoredHistory('a')!.current!.html).toBe('<p>a</p>');
    expect(getStoredHistory('b')!.current!.html).toBe('<p>b</p>');
  });

  it('drops the least recently touched note past the limit', () => {
    clearUndoStore();
    for (let i = 0; i <= UNDO_STORE_LIMIT; i++) storeHistory(`n${i}`, createHistory());
    expect(getStoredHistory('n0')).toBe(undefined);
    expect(getStoredHistory(`n${UNDO_STORE_LIMIT}`) !== undefined).toBe(true);
  });

  it('touching a note keeps it from being dropped', () => {
    clearUndoStore();
    for (let i = 0; i < UNDO_STORE_LIMIT; i++) storeHistory(`n${i}`, createHistory());
    storeHistory('n0', createHistory()); // n0 is now the newest
    storeHistory('extra', createHistory());
    expect(getStoredHistory('n0') !== undefined).toBe(true);
    expect(getStoredHistory('n1')).toBe(undefined);
  });
});

describe('undoHistory — another device edits while the note is open', () => {
  it("their version is a step: Undo goes past it, Redo brings it back", () => {
    let h = base();
    h = recordEdit(h, '<p>ab</p>', T);
    h = takeVersion(h, '<p>ab theirs</p>', false);
    const u1 = undo(h)!;
    expect(u1.apply.html).toBe('<p>ab</p>');
    const u2 = undo(u1.history)!;
    expect(u2.apply.html).toBe('<p>a</p>');
    expect(redo(redo(u2.history)!.history)!.apply.html).toBe('<p>ab theirs</p>');
  });

  it('clears what was undone before their edit arrived', () => {
    let h = base();
    h = recordEdit(h, '<p>ab</p>', T);
    h = undo(h)!.history;
    expect(canRedo(h)).toBe(true);
    h = takeVersion(h, '<p>a theirs</p>', false);
    expect(canRedo(h)).toBe(false);
  });

  it('a redraw of the same words only changes the spelling', () => {
    let h = recordEdit(base(), '<p>ab</p>', T);
    h = takeVersion(h, '<p>ab</p>\n', true);
    expect(h.past.length).toBe(1);
    expect(h.current!.html).toBe('<p>ab</p>\n');
  });
});
