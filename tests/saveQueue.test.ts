import { describe, it, expect } from './harness';
import { createSaveQueue, shownBody, type Shown } from '../lib/notes/saveQueue';
import { resolveEditorWrite, type KnownVersion } from '../lib/notes/editorWrite';

/** Timers that only move when told to. */
function clock() {
  let now = 0;
  let next = 1;
  const due = new Map<number, { at: number; run: () => void }>();
  return {
    set: (run: () => void, ms: number) => {
      due.set(next, { at: now + ms, run });
      return next++;
    },
    clear: (id: number) => void due.delete(id),
    async pass(ms: number) {
      const until = now + ms;
      for (;;) {
        const first = [...due].filter(([, t]) => t.at <= until).sort((a, b) => a[1].at - b[1].at)[0];
        if (!first) break;
        due.delete(first[0]);
        now = first[1].at;
        first[1].run();
        await settle();
      }
      now = until;
      await settle();
    },
    waiting: () => due.size,
  };
}
const settle = () => new Promise<void>((r) => setTimeout(r, 0));

/** A notes table that can refuse, saving by the app's real merge rules. */
function rig(rows: Record<string, string> = {}) {
  const time = clock();
  const store = {
    rows: { ...rows } as Record<string, string>,
    refusing: false,
    tries: 0,
    gate: null as Promise<void> | null,
  };
  const queue = createSaveQueue({
    timers: time,
    async save(id: string, html: string, known?: KnownVersion, lastWritten?: string) {
      store.tries++;
      if (store.gate) await store.gate;
      if (store.refusing) throw new Error('disk full');
      store.rows[id] = resolveEditorWrite({ row: store.rows[id] ?? null, html, known, lastWritten }).body;
    },
  });
  return { time, store, queue };
}

describe('saveQueue: normal saving', () => {
  it('waits for a pause, then saves the newest text once', async () => {
    const { time, store, queue } = rig({ a: '' });
    queue.put('a', '<p>H</p>');
    await time.pass(200);
    queue.put('a', '<p>Hi</p>');
    await time.pass(200);
    expect(store.tries).toBe(0);
    await time.pass(100);
    expect(store.tries).toBe(1);
    expect(store.rows.a).toBe('<p>Hi</p>');
    expect(queue.holds('a')).toBe(false);
  });

  it('flush saves at once, and says nothing to the screen', async () => {
    const { store, queue } = rig({ a: '' });
    let told = 0;
    queue.subscribe(() => told++);
    queue.put('a', '<p>Hi</p>');
    await queue.flush();
    expect(store.rows.a).toBe('<p>Hi</p>');
    expect(told).toBe(0);
  });

  it('two notes waiting are both saved', async () => {
    const { store, queue } = rig({ a: '', b: '' });
    queue.put('a', '<p>A</p>');
    queue.put('b', '<p>B</p>');
    await queue.flush();
    expect(store.rows).toEqual({ a: '<p>A</p>', b: '<p>B</p>' });
  });
});

describe('saveQueue: when saving fails', () => {
  it('keeps the words and saves them once storage works, with no typing', async () => {
    const { time, store, queue } = rig({ a: '' });
    store.refusing = true;
    queue.put('a', '<p>Keep me</p>');
    await queue.flush();
    expect(queue.holds('a')).toBe(true);
    expect(queue.failing().get('a')?.html).toBe('<p>Keep me</p>');
    await time.pass(60_000);
    store.refusing = false;
    await time.pass(15_000);
    expect(store.rows.a).toBe('<p>Keep me</p>');
    expect(queue.failing().size).toBe(0);
    expect(time.waiting()).toBe(0);
  });

  it('waits longer between tries, but never gives up', async () => {
    const { time, store, queue } = rig({ a: '' });
    store.refusing = true;
    queue.put('a', '<p>x</p>');
    await queue.flush();
    await time.pass(7_000);
    expect(store.tries).toBe(4); // at 0, 1, 3 and 7 seconds
    await time.pass(60 * 60_000);
    const before = store.tries;
    await time.pass(15_000);
    expect(store.tries).toBe(before + 1);
  });

  it('a hiccup shows nothing; four seconds of failing shows the line', async () => {
    const { time, store, queue } = rig({ a: '' });
    store.refusing = true;
    queue.put('a', '<p>x</p>');
    await queue.flush();
    expect(queue.failing().get('a')?.late).toBe(false);
    await time.pass(3_900);
    expect(queue.failing().get('a')?.late).toBe(false);
    await time.pass(200);
    expect(queue.failing().get('a')?.late).toBe(true);
    store.refusing = false;
    await time.pass(15_000);
    expect(queue.failing().has('a')).toBe(false);
  });

  it('typing on keeps the newest words', async () => {
    const { time, store, queue } = rig({ a: '' });
    store.refusing = true;
    queue.put('a', '<p>one</p>');
    await queue.flush();
    queue.put('a', '<p>one two</p>');
    await time.pass(300);
    expect(queue.unsaved('a')).toBe('<p>one two</p>');
    store.refusing = false;
    await time.pass(15_000);
    expect(store.rows.a).toBe('<p>one two</p>');
  });

  it('one note failing does not hold up another', async () => {
    const time = clock();
    const saved: string[] = [];
    const queue = createSaveQueue({
      timers: time,
      async save(id: string) {
        if (id === 'bad') throw new Error('unreadable');
        saved.push(id);
      },
    });
    queue.put('bad', '<p>x</p>');
    queue.put('good', '<p>y</p>');
    await queue.flush();
    expect(saved).toEqual(['good']);
    expect(queue.holds('bad')).toBe(true);
    expect(queue.holds('good')).toBe(false);
  });

  it('a throwing save (not just a rejected one) is a failure too', async () => {
    const queue = createSaveQueue({
      timers: clock(),
      save() {
        throw new Error('not open yet');
      },
    });
    queue.put('a', '<p>x</p>');
    await queue.flush();
    expect(queue.holds('a')).toBe(true);
  });

  it('clear forgets everything, for signing out', async () => {
    const { time, store, queue } = rig({ a: '' });
    store.refusing = true;
    queue.put('a', '<p>x</p>');
    await queue.flush();
    queue.clear();
    store.refusing = false;
    await time.pass(60_000);
    expect(store.rows.a).toBe('');
    expect(queue.failing().size).toBe(0);
    expect(time.waiting()).toBe(0);
  });
});

describe('saveQueue: another device meanwhile', () => {
  const base = '<p>Milk</p>';
  const known = { raw: base, rendition: base };

  it('words typed during a save that then fails are not merged away', async () => {
    const { time, store, queue } = rig({ a: base });
    queue.adopted('a', known);
    let open = () => {};
    store.gate = new Promise((r) => (open = r));
    store.refusing = true;
    queue.put('a', '<p>Milk eggs</p>');
    const first = queue.flush();
    await settle();
    queue.put('a', '<p>Milk eggs bread</p>');
    open();
    await first;
    store.gate = null;
    store.refusing = false;
    await time.pass(15_000);
    expect(store.rows.a).toBe('<p>Milk eggs bread</p>');
  });

  it('a retry keeps what the other device wrote in the meantime', async () => {
    const { time, store, queue } = rig({ a: '<p>Milk</p><p>Tea</p>' });
    queue.adopted('a', { raw: store.rows.a, rendition: store.rows.a });
    store.refusing = true;
    queue.put('a', '<p>Milk now</p><p>Tea</p>');
    await queue.flush();
    store.rows.a = '<p>Milk</p><p>Tea please</p>';
    store.refusing = false;
    await time.pass(15_000);
    expect(store.rows.a.replace(/\n|<\/?html>/g, '')).toBe('<p>Milk now</p><p>Tea please</p>');
  });

  it('reopening on the unsaved words does not make them the merge base', async () => {
    const { time, store, queue } = rig({ a: '<p>Milk</p><p>Tea</p>' });
    queue.adopted('a', { raw: store.rows.a, rendition: store.rows.a });
    store.refusing = true;
    const mine = '<p>Milk now</p><p>Tea</p>';
    queue.put('a', mine);
    await queue.flush();
    // The editor opens on the held text and reports it as "the version I show".
    queue.adopted('a', { raw: mine, rendition: mine });
    queue.put('a', '<p>Milk now ok</p><p>Tea</p>');
    store.refusing = false;
    await time.pass(15_000);
    expect(store.rows.a).toBe('<p>Milk now ok</p><p>Tea</p>');
  });
});

describe('shownBody: what the open editor is handed', () => {
  const note = (body: string, bodyRev: string | null = 'r1') => ({ id: 'a', body, bodyRev });

  it('is the stored note, when nothing is unsaved', () => {
    const first = shownBody(null, note('old'), undefined);
    expect(first.body).toBe('old');
    expect(shownBody(first, note('new', 'r2'), undefined).body).toBe('new');
  });

  it('opens on the unsaved words, and stays on them until the save lands', () => {
    let shown: Shown = shownBody(null, note('old'), 'mine');
    expect(shown.body).toBe('mine');
    // Saved, but the list has not been read again yet: never flash the old text.
    shown = shownBody(shown, note('old'), undefined);
    expect(shown.body).toBe('mine');
    shown = shownBody(shown, note('mine', 'r2'), undefined);
    expect(shown.body).toBe('mine');
    expect(shown.rev).toBe('r2');
  });

  it('an open note that starts failing is not touched', () => {
    const open = shownBody(null, note('old'), undefined);
    expect(shownBody(open, note('old'), 'mine').body).toBe('old');
  });

  it('holds another device back while words are unsaved, then shows the result', () => {
    const open = shownBody(null, note('old'), undefined);
    const held = shownBody(open, note('theirs', 'r2'), 'mine');
    expect(held.body).toBe('old');
    // Saved and merged, but not read again yet: not their text alone.
    expect(shownBody(held, note('theirs', 'r2'), undefined).body).toBe('old');
    expect(shownBody(held, note('both', 'r3'), undefined).body).toBe('both');
  });

  it('another note starts afresh', () => {
    const open = shownBody(null, note('old'), 'mine');
    expect(shownBody(open, { id: 'b', body: 'other', bodyRev: null }, undefined).body).toBe('other');
  });
});
