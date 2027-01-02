import { readFileSync } from 'node:fs';
import { describe, it, expect } from './harness';
import { encrypt, decrypt } from '../lib/crypto/envelope';
import { moveToKey } from '../lib/crypto/reEncrypt';
import { coalesceCrud } from '../lib/sync/coalesceCrud';
import { newImageKey, openImage, sealImage } from '../lib/images/imageFile';
import { fitInside, keepPng, isTooBig, MAX_FILE, MAX_INPUT } from '../lib/images/imageSize';
import { imageIdsIn, imageTag } from '../lib/images/imageTag';
import { planImages, KEEP_UNUSED_MS, type ImageRow, type ImagePlanInput, lostBySigningOut } from '../lib/images/plan';
import { presign } from '../supabase/functions/images/sigv4';
import { handleImage, type ImageServer } from '../supabase/functions/images/rules';

const ID = '3f0c9a52-6a1e-4c0b-9a57-0d6a1a2b3c4d';
const OTHER = 'b1c2d3e4-0000-4000-8000-000000000001';
const bytes = new Uint8Array([1, 2, 3, 250, 0, 9]);
const fails = (run: () => unknown) => {
  try {
    run();
    return false;
  } catch {
    return true;
  }
};

describe('an encrypted image file', () => {
  it('opens to the same picture and type', () => {
    const key = newImageKey();
    for (const type of ['image/webp', 'image/jpeg', 'image/png'] as const) {
      const out = openImage(sealImage({ type, bytes }, ID, key), ID, key);
      expect(out.type).toBe(type);
      expect([...out.bytes]).toEqual([...bytes]);
    }
  });

  it('is refused when cut off, changed, renamed or opened with another key', () => {
    const key = newImageKey();
    const file = sealImage({ type: 'image/webp', bytes }, ID, key);
    expect(fails(() => openImage(file.slice(0, -1), ID, key))).toBe(true);
    expect(fails(() => openImage(file.slice(0, 10), ID, key))).toBe(true);
    expect(fails(() => openImage(file, OTHER, key))).toBe(true);
    expect(fails(() => openImage(file, ID, newImageKey()))).toBe(true);
    for (let i = 0; i < file.length; i++) {
      const bad = file.slice();
      bad[i] ^= 1;
      expect(fails(() => openImage(bad, ID, key))).toBe(true);
    }
  });

  it('never makes the same file twice, and does not show the type', () => {
    const key = newImageKey();
    const a = sealImage({ type: 'image/webp', bytes }, ID, key);
    const b = sealImage({ type: 'image/webp', bytes }, ID, key);
    expect(Buffer.from(a).equals(Buffer.from(b))).toBe(false);
    expect(Buffer.from(a).includes('webp')).toBe(false);
  });

  it('opens the shared samples, which Android opens too', () => {
    const samples = JSON.parse(readFileSync('tests/fixtures/imageFiles.json', 'utf8'));
    for (const s of samples) {
      const out = openImage(Buffer.from(s.file, 'base64'), s.id, Buffer.from(s.key, 'base64'));
      expect(out.type).toBe(s.type);
      expect(Buffer.from(out.bytes).toString('base64')).toBe(s.bytes);
    }
    expect(samples.length > 0).toBe(true);
  });
});

describe('image size', () => {
  it('fits 2048 and never enlarges', () => {
    expect(fitInside(4032, 3024)).toEqual({ width: 2048, height: 1536 });
    expect(fitInside(3024, 4032)).toEqual({ width: 1536, height: 2048 });
    expect(fitInside(800, 600)).toEqual({ width: 800, height: 600 });
    expect(fitInside(20000, 3)).toEqual({ width: 2048, height: 1 });
  });
  it('keeps a PNG when it is smaller, or when the other kind would lose see-through parts', () => {
    expect(keepPng({ png: 100, other: 200, otherType: 'image/webp', seeThrough: false })).toBe(true);
    expect(keepPng({ png: 200, other: 100, otherType: 'image/webp', seeThrough: true })).toBe(false);
    expect(keepPng({ png: 200, other: 100, otherType: 'image/jpeg', seeThrough: true })).toBe(true);
    expect(keepPng({ png: 200, other: 100, otherType: 'image/jpeg', seeThrough: false })).toBe(false);
  });
  it('refuses files over the limits', () => {
    expect(isTooBig(MAX_INPUT, MAX_FILE)).toBe(false);
    expect(isTooBig(MAX_INPUT + 1, 10)).toBe(true);
    expect(isTooBig(10, MAX_FILE + 1)).toBe(true);
  });
});

describe('images in a note', () => {
  it('writes the tag every editor keeps', () => {
    expect(imageTag({ id: ID, alt: 'A "cat" & <dog>', width: 20, height: 10 })).toBe(
      `<img src="notes-image:${ID}" alt="A &quot;cat&quot; &amp; &lt;dog&gt;" width="20" height="10"/>`
    );
  });
  it('finds each image once, and only real ones', () => {
    const html = `<p>notes-image:${OTHER}</p><p><img alt="" src="notes-image:${ID.toUpperCase()}" width="1"/></p>
      <img src='notes-image:${ID}'><img src="https://x.org/notes-image:${OTHER}"><img src="notes-image:nope">`;
    expect(imageIdsIn(html)).toEqual([ID]);
  });
});

describe('what a device does about each image', () => {
  const now = Date.parse('2027-01-20T00:00:00Z');
  const day = 86400000;
  const row = (over: Partial<ImageRow> = {}): ImageRow => ({ id: ID, sent_at: null, wanted_at: null, ...over });
  const input = (over: Partial<ImagePlanInput>): ImagePlanInput => ({
    rows: [row()],
    held: new Map(),
    used: new Set([ID]),
    now,
    ...over,
  });
  const held = new Map([[ID, null]]);
  const nothing = { send: [], fetch: [], ask: [], nowUnused: [], usedAgain: [], remove: [] };
  const ago = (ms: number) => new Date(now - ms).toISOString();

  it('sends what it holds and nobody has sent, or someone asked for', () => {
    expect(planImages(input({ held }))).toEqual({ ...nothing, send: [ID] });
    expect(planImages(input({ held, rows: [row({ sent_at: ago(day) })] }))).toEqual(nothing);
    expect(planImages(input({ held, rows: [row({ sent_at: ago(9 * day), wanted_at: ago(1) })] }))).toEqual({ ...nothing, send: [ID] });
  });
  it('fetches what is waiting, and asks when the 7 days are over', () => {
    expect(planImages(input({}))).toEqual(nothing);
    expect(planImages(input({ rows: [row({ sent_at: ago(day) })] }))).toEqual({ ...nothing, fetch: [ID] });
    expect(planImages(input({ rows: [row({ sent_at: ago(7 * day) })] }))).toEqual({ ...nothing, ask: [ID] });
    expect(planImages(input({ rows: [row({ sent_at: ago(8 * day), wanted_at: ago(1) })] }))).toEqual(nothing);
  });
  it('fetches nothing no note here uses', () => {
    expect(planImages(input({ used: new Set(), rows: [row({ sent_at: ago(day) })] }))).toEqual(nothing);
  });
  it('removes a file 30 days after the last note stopped using it', () => {
    const sent = [row({ sent_at: ago(day) })];
    const none = new Set<string>();
    expect(planImages(input({ rows: sent, used: none, held }))).toEqual({ ...nothing, nowUnused: [ID] });
    expect(planImages(input({ rows: sent, used: none, held: new Map([[ID, now - KEEP_UNUSED_MS + 1]]) }))).toEqual(nothing);
    expect(planImages(input({ rows: sent, used: none, held: new Map([[ID, now - KEEP_UNUSED_MS]]) }))).toEqual({ ...nothing, remove: [ID] });
    expect(planImages(input({ rows: sent, held: new Map([[ID, 5]]) }))).toEqual({ ...nothing, usedAgain: [ID] });
  });
  it('a clock that was wrong never removes a file early', () => {
    const none = new Set<string>();
    const rows = [row({ sent_at: ago(day) })];
    expect(planImages(input({ rows, used: none, held: new Map([[ID, now + day]]) }))).toEqual({ ...nothing, nowUnused: [ID] });
  });
  it('removes and fetches nothing while it cannot tell which images are used', () => {
    expect(planImages(input({ used: null, held: new Map([[ID, 0]]), rows: [row({ sent_at: ago(day) })] }))).toEqual(nothing);
    expect(planImages(input({ used: null, rows: [row({ sent_at: ago(day) })] }))).toEqual(nothing);
  });
});

describe('images among the other synced rows', () => {
  it('upload before the notes that show them', () => {
    const c = (table: string, op: string, id: string) => ({ table, op, id });
    const out = coalesceCrud([c('notes', 'PUT', 'n'), c('images', 'PUT', 'i'), c('folders', 'PUT', 'f'), c('images', 'PATCH', 'i')]);
    expect(out.map((e) => `${e.table}:${e.id}`)).toEqual(['folders:f', 'images:i', 'notes:n']);
  });

  it('move to the account key with the notes', async () => {
    const oldKey = new Uint8Array(32).fill(1);
    const newKey = new Uint8Array(32).fill(2);
    const images = [{ id: ID, key: encrypt('secret', oldKey) }];
    const db: any = {
      writeTransaction: (run: any) =>
        run({
          getAll: async (sql: string) => (sql.includes('FROM images') ? images.map((r) => ({ ...r })) : []),
          execute: async (_: string, [key]: string[]) => void (images[0].key = key),
        }),
    };
    await moveToKey(db, oldKey, newKey, async () => {});
    expect(decrypt(images[0].key, newKey)).toBe('secret');
  });
});

describe('links to the image store', () => {
  it("matches Amazon's published example", async () => {
    const url = await presign({
      method: 'GET',
      url: 'https://examplebucket.s3.amazonaws.com/test.txt',
      region: 'us-east-1',
      accessKey: 'AKIAIOSFODNN7EXAMPLE',
      secretKey: 'wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY',
      seconds: 86400,
      now: new Date('2013-05-24T00:00:00Z'),
    });
    expect(new URL(url).searchParams.get('X-Amz-Signature')).toBe(
      'aeeed9bbccd4d02ee5c0109b86d86835f995330da4c265957d157751f604d404'
    );
  });
  it('signs the size, so a link for one size is not a link for another', async () => {
    const make = (size: number) =>
      presign({
        method: 'PUT',
        url: 'https://x.example/b/k',
        region: 'auto',
        accessKey: 'a',
        secretKey: 'b',
        seconds: 600,
        now: new Date(0),
        headers: { 'content-length': String(size), 'content-type': 'application/octet-stream' },
      });
    const url = new URL(await make(5));
    expect(url.searchParams.get('X-Amz-SignedHeaders')).toBe('content-length;content-type;host');
    expect((await make(5)) === (await make(6))).toBe(false);
  });
});

describe('the image function', () => {
  type Saved = { user: string; sent: string | null };
  function server(over: Partial<ImageServer> = {}) {
    const rows = new Map<string, Saved>([[ID, { user: 'me', sent: null }]]);
    const calls: string[] = [];
    const s: ImageServer = {
      ready: true,
      row: async (user, id) => {
        const r = rows.get(id);
        return r && r.user === user ? { sent_at: r.sent } : null;
      },
      reserve: async (user, id, size) => (calls.push(`reserve ${user} ${id} ${size}`), 'ok'),
      reserved: async () => 100,
      markSent: async (user, id) => void (calls.push(`sent ${user}`), (rows.get(id)!.sent = 'now')),
      link: async (method, path, size) => `${method} ${path}${size ? ` ${size}` : ''}`,
      sizeOf: async () => 100,
      remove: async (path) => void calls.push(`remove ${path}`),
      ...over,
    };
    return { s, calls, rows };
  }
  const ask = (s: ImageServer, user: string, body: unknown) => handleImage(s, user, body);

  it('gives the owner a link to send and to fetch, in their own folder', async () => {
    const { s, rows, calls } = server();
    expect(await ask(s, 'me', { action: 'send', id: ID, size: 100 })).toEqual({ status: 200, body: { url: `PUT me/${ID} 100` } });
    expect(await ask(s, 'me', { action: 'fetch', id: ID })).toEqual({ status: 404, body: { error: 'not waiting' } });
    expect((await ask(s, 'me', { action: 'sent', id: ID })).status).toBe(200);
    expect(rows.get(ID)!.sent).toBe('now');
    expect(await ask(s, 'me', { action: 'fetch', id: ID })).toEqual({ status: 200, body: { url: `GET me/${ID}` } });
    expect(calls).toEqual([`reserve me ${ID} 100`, 'sent me']);
  });
  it('gives another account nothing', async () => {
    const { s, calls } = server();
    for (const action of ['send', 'sent', 'fetch'])
      expect((await ask(s, 'you', { action, id: ID, size: 5 })).status).toBe(404);
    expect(calls).toEqual([]);
  });
  it('believes the store, not the app, about a file having arrived', async () => {
    const missing = server({ sizeOf: async () => null });
    expect((await ask(missing.s, 'me', { action: 'sent', id: ID })).status).toBe(409);
    const wrong = server({ sizeOf: async () => 101 });
    expect((await ask(wrong.s, 'me', { action: 'sent', id: ID })).status).toBe(409);
    expect(wrong.calls).toEqual([`remove me/${ID}`]);
    const never = server({ reserved: async () => null });
    expect((await ask(never.s, 'me', { action: 'sent', id: ID })).status).toBe(409);
  });
  it('says when it is full, too big, not set up or asked nonsense', async () => {
    expect(await ask(server({ reserve: async () => 'account full' }).s, 'me', { action: 'send', id: ID, size: 5 })).toEqual({
      status: 507,
      body: { error: 'account full' },
    });
    expect((await ask(server({ ready: false }).s, 'me', { action: 'send', id: ID, size: 5 })).body).toEqual({ error: 'not set up' });
    for (const size of [0, -1, 1.5, 5 * 1024 * 1024 + 1, '5', undefined])
      expect((await ask(server().s, 'me', { action: 'send', id: ID, size })).status).toBe(400);
    for (const body of [null, {}, { action: 'send' }, { action: 'send', id: '../x', size: 5 }, { action: 'nope', id: ID }])
      expect((await ask(server().s, 'me', body)).status).toBe(400);
  });
});

describe('logging out with images', () => {
  const rows = [
    { id: 'a', sent_at: null, saved_at: null },
    { id: 'b', sent_at: '2027-01-01', saved_at: null },
    { id: 'c', sent_at: '2027-01-01', saved_at: '2027-01-01' },
    { id: 'gone', sent_at: null, saved_at: null },
  ];
  const used = new Set(['a', 'b', 'c']);
  it('warns on the web about those no phone or tablet has', () => {
    expect(lostBySigningOut(rows, used, false)).toBe(2);
  });
  it('warns on a phone or tablet about all in use: it cannot tell who else has them', () => {
    expect(lostBySigningOut(rows, used, true)).toBe(3);
  });
  it('counts every image when it cannot tell which are used', () => {
    expect(lostBySigningOut(rows, null, true)).toBe(4);
  });
  it('is quiet without images', () => {
    expect(lostBySigningOut([], used, true)).toBe(0);
  });
});
