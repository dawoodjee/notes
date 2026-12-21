import { describe, it, expect } from './harness';
import {
  createHistory,
  recordEdit,
  resetTo,
  undo,
  type UndoHistory,
} from '../lib/notes/undoHistory';
import { packHistory, unpackHistory } from '../lib/notes/undoPersist';

/* Undo history packed for the device's database (Stage 8 item 6). */

function typed(words: string[]): UndoHistory {
  let h = resetTo(createHistory(), '<p></p>');
  let t = 1_000;
  let text = '';
  for (const w of words) {
    text += w;
    t += 5_000; // a pause between words: each is its own step
    h = recordEdit(h, `<p>${text}</p>`, t);
  }
  return h;
}

const same = (a: UndoHistory | undefined, b: UndoHistory) => {
  expect(a?.past).toEqual(b.past);
  expect(a?.future).toEqual(b.future);
  expect(a?.current).toEqual(b.current);
};

describe('undo history packing', () => {
  it('comes back exactly: past, current and future, with carets', () => {
    let h = typed(['one ', 'two ', 'three']);
    h = { ...h, past: h.past.map((s, i) => ({ ...s, start: i, end: i + 1 })) };
    h = undo(h)!.history;
    same(unpackHistory(packHistory(h)), h);
  });

  it('stores each step as only what changed, not the whole note', () => {
    const long = 'x'.repeat(20_000);
    let h = resetTo(createHistory(), `<p>${long}</p>`);
    for (let i = 0; i < 100; i++) h = recordEdit(h, `<p>${long}${i}</p>`, 10_000 * (i + 1));
    const packed = packHistory(h)!;
    expect(packed.length < 25_000).toBe(true); // 100 whole copies would be 2 MB
    same(unpackHistory(packed), h);
  });

  it('drops the oldest steps when it would be too big', () => {
    const h = typed(Array.from({ length: 50 }, (_, i) => `word${i} `));
    const packed = packHistory(h, 900)!;
    expect(packed.length <= 900).toBe(true);
    const back = unpackHistory(packed)!;
    expect(back.past.length < h.past.length).toBe(true);
    expect(back.past[back.past.length - 1]).toEqual(h.past[h.past.length - 1]);
    expect(back.current).toEqual(h.current);
  });

  it('handles steps that share text at both ends, and non-Latin text', () => {
    let h = resetTo(createHistory(), '<p>héllo wörld 👋</p>');
    h = recordEdit(h, '<p>héllo 新しい wörld 👋</p>', 10_000);
    h = recordEdit(h, '<p>wörld 👋</p>', 20_000);
    same(unpackHistory(packHistory(h)), h);
  });

  it('ignores what it does not recognise', () => {
    expect(unpackHistory(null)).toBe(undefined);
    expect(unpackHistory('not json')).toBe(undefined);
    expect(unpackHistory('{"v":2}')).toBe(undefined);
    expect(unpackHistory('{"v":1,"current":{"html":"x"},"past":[[1]],"future":[]}')).toBe(undefined);
    expect(packHistory(createHistory())).toBe(null);
  });
});

/* The store's database side, against a stand-in for the undo_history table. */

import {
  clearUndoStore,
  flushUndoSaves,
  loadSavedHistory,
  setUndoBackend,
  storeHistory,
} from '../lib/notes/undoStore';

function fakeTable() {
  const rows = new Map<string, { history: string; usedAt: string }>();
  let clock = 0;
  return {
    rows,
    async load(id: string) {
      return rows.get(id)?.history ?? null;
    },
    async save(id: string, history: string, _usedAt: string, keep: number) {
      rows.set(id, { history, usedAt: String(++clock).padStart(6, '0') });
      const newest = [...rows.entries()].sort((a, b) => (a[1].usedAt < b[1].usedAt ? 1 : -1));
      for (const [old] of newest.slice(keep)) rows.delete(old);
    },
    async remove(id: string) {
      rows.delete(id);
    },
  };
}

describe('undo history kept on the device', () => {
  it('a note with something to undo is written, and read back after a relaunch', async () => {
    clearUndoStore();
    const table = fakeTable();
    setUndoBackend(table);
    const h = typed(['one ', 'two']);
    storeHistory('n1', h);
    storeHistory('read-only', resetTo(createHistory(), '<p>just read</p>'));
    await flushUndoSaves();
    expect([...table.rows.keys()]).toEqual(['n1']); // reading a note writes nothing
    clearUndoStore(); // the app was closed: memory is gone
    same(await loadSavedHistory('n1'), h);
    setUndoBackend(null);
  });

  it('keeps only the 50 most recently used notes', async () => {
    clearUndoStore();
    const table = fakeTable();
    setUndoBackend(table);
    for (let i = 0; i <= 50; i++) {
      storeHistory(`n${i}`, typed(['a', 'b']));
      await flushUndoSaves();
    }
    expect(table.rows.size).toBe(50);
    expect(table.rows.has('n0')).toBe(false);
    setUndoBackend(null);
  });

  it('signing out drops a write that was still waiting', async () => {
    clearUndoStore();
    const table = fakeTable();
    setUndoBackend(table);
    storeHistory('n1', typed(['a', 'b']));
    clearUndoStore();
    await flushUndoSaves();
    expect(table.rows.size).toBe(0);
    setUndoBackend(null);
  });

  it('a database that fails costs the history, never the editor', async () => {
    clearUndoStore();
    setUndoBackend({
      load: async () => {
        throw new Error('closed');
      },
      save: async () => {
        throw new Error('closed');
      },
      remove: async () => {},
    });
    storeHistory('n1', typed(['a', 'b']));
    await flushUndoSaves();
    expect(await loadSavedHistory('n1')).toBe(undefined);
    setUndoBackend(null);
  });
});
