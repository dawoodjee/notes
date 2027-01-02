import { describe, it, expect } from './harness';
import { newImageKey, openImage, sealImage } from '../lib/images/imageFile';
import { moveImages, type ImageFiles, type ImageApi, type MoveInput } from '../lib/images/transfer';

const A = 'aaaaaaaa-0000-4000-8000-000000000001';
const B = 'bbbbbbbb-0000-4000-8000-000000000002';
const now = Date.parse('2027-01-20T00:00:00Z');
const key = newImageKey();
const file = (id: string) => sealImage({ type: 'image/webp', bytes: new Uint8Array([1, 2, 3]) }, id, key);

function device(ids: string[] = []) {
  const kept = new Map(ids.map((id) => [id, { bytes: file(id), unused: null as number | null }]));
  const files: ImageFiles = {
    list: async () => new Map([...kept].map(([id, f]) => [id, f.unused])),
    read: async (id) => kept.get(id)?.bytes ?? null,
    write: async (id, bytes) => void kept.set(id, { bytes, unused: null }),
    setUnused: async (id, since) => void (kept.get(id)!.unused = since),
    remove: async (id) => void kept.delete(id),
  };
  return { kept, files };
}

/** A store and function that behave like the real ones. */
function cloud(over: Partial<ImageApi> = {}) {
  const store = new Map<string, Uint8Array>();
  const calls: string[] = [];
  const api: ImageApi = {
    ask: async (action, id) => (calls.push(`${action} ${id[0]}`), { ok: true, url: `${action}:${id}` }),
    put: async (url, bytes) => void store.set(url.split(':')[1], bytes),
    get: async (url) => store.get(url.split(':')[1]) ?? null,
    ...over,
  };
  return { store, calls, api };
}

const input = (over: Partial<MoveInput> & Pick<MoveInput, 'files' | 'api'>): MoveInput => ({
  rows: [{ id: A, sent_at: null, wanted_at: null }],
  used: new Set([A]),
  now,
  keyOf: () => key,
  askAgain: async () => {},
  session: { asked: new Set(), off: false },
  ...over,
});
const sent = new Date(now - 1000).toISOString();

describe('moving image files between devices', () => {
  it('sends, tells the server only afterwards, and another device opens it', async () => {
    const c = cloud();
    expect(await moveImages(input({ files: device([A]).files, api: c.api }))).toEqual({ sent: [A], got: [], waiting: null });
    expect(c.calls).toEqual(['send a', 'sent a']);

    const other = device();
    const out = await moveImages(input({ files: other.files, api: c.api, rows: [{ id: A, sent_at: sent, wanted_at: null }] }));
    expect(out.got).toEqual([A]);
    expect([...openImage(other.kept.get(A)!.bytes, A, key).bytes]).toEqual([1, 2, 3]);
  });

  it('fetches what a note is waiting for before it sends, however slow sending is', async () => {
    const c = cloud();
    c.store.set(B, file(B));
    await moveImages(input({
      files: device([A]).files, api: c.api, used: new Set([A, B]),
      rows: [{ id: A, sent_at: null, wanted_at: null }, { id: B, sent_at: sent, wanted_at: null }],
    }));
    expect(c.calls).toEqual(['fetch b', 'send a', 'sent a']);
  });

  it('does not send what no note uses, unless another device asks or it cannot be told', async () => {
    const calls = async (over: Partial<MoveInput>) => {
      const c = cloud();
      await moveImages(input({ files: device([A]).files, api: c.api, ...over }));
      return c.calls.length;
    };
    expect(await calls({ used: new Set() })).toBe(0);
    expect(await calls({ used: new Set(), rows: [{ id: A, sent_at: null, wanted_at: sent }] })).toBe(2);
    expect(await calls({ used: null })).toBe(2);
  });

  it('never keeps a cut-off or wrong file, and asks for it again once', async () => {
    const c = cloud();
    c.store.set(A, file(A).slice(0, -3));
    const d = device();
    const asked: string[] = [];
    const again = input({
      files: d.files,
      api: c.api,
      rows: [{ id: A, sent_at: sent, wanted_at: null }],
      askAgain: async (id) => void asked.push(id),
    });
    await moveImages(again);
    await moveImages(again);
    expect(d.kept.size).toBe(0);
    expect(asked).toEqual([A]);
  });

  it('asks again when the store no longer has the file, or after 7 days', async () => {
    for (const sent_at of [sent, '2027-01-01T00:00:00Z']) {
      const asked: string[] = [];
      await moveImages(
        input({ files: device().files, api: cloud().api, rows: [{ id: A, sent_at, wanted_at: null }], askAgain: async (id) => void asked.push(id) })
      );
      expect(asked).toEqual([A]);
    }
  });

  it('keeps one failure from stopping the rest', async () => {
    const c = cloud();
    const put = c.api.put;
    c.api.put = async (url, bytes) => {
      if (url.includes(A)) throw new Error('connection lost');
      return put(url, bytes);
    };
    const rows = [A, B].map((id) => ({ id, sent_at: null, wanted_at: null }));
    const out = await moveImages(input({ files: device([A, B]).files, api: c.api, rows, used: new Set([A, B]) }));
    expect(out).toEqual({ sent: [B], got: [], waiting: 'connection' });
    expect(c.calls).toEqual(['send a', 'send b', 'sent b']);
  });

  it('stops asking a server with no store, but keeps looking after its own files', async () => {
    const c = cloud({ ask: async () => ({ ok: false, error: 'not set up' }) });
    let asks = 0;
    const ask = c.api.ask;
    c.api.ask = (...args) => (asks++, ask(...args));
    const d = device([A, B]);
    d.kept.get(B)!.unused = now - 31 * 86400000;
    const again = input({ files: d.files, api: c.api });
    expect((await moveImages(again)).waiting).toBe('not set up');
    expect((await moveImages(again)).waiting).toBe('not set up');
    expect(asks).toBe(1);
    expect([...d.kept.keys()]).toEqual([A]);
  });

  it('sends no more when full, but still fetches', async () => {
    const c = cloud();
    c.store.set(B, file(B));
    const ask = c.api.ask;
    c.api.ask = async (action, id, size) => (action === 'send' ? { ok: false, error: 'account full' } : ask(action, id, size));
    const rows = [
      { id: A, sent_at: null, wanted_at: null },
      { id: B, sent_at: sent, wanted_at: null },
    ];
    const out = await moveImages(input({ files: device([A]).files, api: c.api, rows, used: new Set([A, B]) }));
    expect(out).toEqual({ sent: [], got: [B], waiting: 'full' });
  });

  it('notes when an image falls out of use and comes back', async () => {
    const d = device([A]);
    const rows = [{ id: A, sent_at: sent, wanted_at: null }];
    await moveImages(input({ files: d.files, api: cloud().api, rows, used: new Set() }));
    expect(d.kept.get(A)!.unused).toBe(now);
    await moveImages(input({ files: d.files, api: cloud().api, rows }));
    expect(d.kept.get(A)!.unused).toBe(null);
  });
});

describe('asking after a local write failure', () => {
  it('a failed wanted_at write does not count as a delivered request', async () => {
    let attempts = 0;
    const run = input({
      files: device().files, api: cloud().api,
      rows: [{ id: A, sent_at: sent, wanted_at: null }],
      askAgain: async () => { if (++attempts === 1) throw new Error('busy'); },
    });
    await moveImages(run);
    await moveImages(run);
    expect(attempts).toBe(2);
  });
});

describe('phone and tablet receipts', () => {
  it('marks a verified download only after storage, and recovers a missed receipt on restart', async () => {
    const d = device([A]);
    const c = cloud();
    c.store.set(B, file(B));
    const saved: string[] = [];
    const rows = [A, B].map(id => ({ id, sent_at: sent, wanted_at: null, saved_at: null as string | null }));
    const pass: MoveInput = input({
      files: d.files, api: c.api, rows, used: new Set([A, B]),
      saved: async id => {
        expect(d.kept.has(id)).toBe(true);
        saved.push(id);
        rows.find(row => row.id === id)!.saved_at = sent;
      },
    });
    await moveImages(pass);
    await moveImages(pass);
    expect(saved).toEqual([A, B]);
  });

  it('never marks a corrupt or unwritable download', async () => {
    const d = device();
    const c = cloud();
    c.store.set(A, file(B));
    c.store.set(B, file(B));
    d.files.write = async () => { throw new Error('disk full'); };
    const saved: string[] = [];
    await moveImages(input({ files: d.files, api: c.api, used: new Set([A, B]),
      rows: [A, B].map(id => ({ id, sent_at: sent, wanted_at: null, saved_at: null })),
      saved: async id => { saved.push(id); },
    }));
    expect(saved).toEqual([]);
  });
});
