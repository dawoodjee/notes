import { openImage } from './imageFile';
import { planImages, type ImageRow } from './plan';

/**
 * One pass over this device's images: clean up, send, fetch, ask again.
 *
 * Where files live and how requests are made is passed in, so web and iPad
 * share this and tests run it without either. Call it when the rows or the
 * notes change, and when the connection comes back. One pass at a time.
 */

/** Encrypted files on this device. */
export interface ImageFiles {
  /** Every file here, and since when no note has used each (null: in use). */
  list(): Promise<Map<string, number | null>>;
  read(id: string): Promise<Uint8Array | null>;
  /** Must be whole or not there at all, whatever interrupts it. */
  write(id: string, bytes: Uint8Array): Promise<void>;
  setUnused(id: string, since: number | null): Promise<void>;
  remove(id: string): Promise<void>;
}

export interface ImageApi {
  /** The `images` function. Throws only when it can't be reached. */
  ask(action: 'send' | 'sent' | 'fetch', id: string, size?: number): Promise<{ ok: true; url?: string } | { ok: false; error: string }>;
  /** Throws unless the store accepted the whole file. */
  put(url: string, bytes: Uint8Array): Promise<void>;
  /** Null when the store doesn't have it. Throws on any other failure. */
  get(url: string): Promise<Uint8Array | null>;
}

export interface MoveInput {
  files: ImageFiles;
  api: ImageApi;
  rows: (ImageRow & { saved_at?: string | null })[];
  /** Durable devices only. Also repair a crash between rename and UPDATE. */
  saved?(id: string): Promise<void>;
  used: ReadonlySet<string> | null;
  now: number;
  /** The image's own key, or null when its row can't be decrypted yet. */
  keyOf(id: string): Uint8Array | null;
  /** Write `wanted_at`, so a device that has the file sends it again. */
  askAgain(id: string): Promise<void>;
  /** Kept while the app is open; a new one after signing in to another account. */
  session: { asked: Set<string>; off: boolean };
}

/** Why something is still waiting, for the one line the app shows about it. */
export type Waiting = 'connection' | 'full' | 'not set up' | null;

export async function moveImages(input: MoveInput): Promise<{ sent: string[]; got: string[]; waiting: Waiting }> {
  const { files, api, session, now } = input;
  const held = await files.list();
  const plan = planImages({ rows: input.rows, held, used: input.used, now });
  const out = { sent: [] as string[], got: [] as string[], waiting: null as Waiting };

  for (const id of plan.nowUnused) await files.setUnused(id, now);
  for (const id of plan.usedAgain) await files.setUnused(id, null);
  for (const id of plan.remove) await files.remove(id);

  const receipts = new Set(input.saved ? input.rows.filter(r => r.saved_at === null).map(r => r.id) : []);
  for (const id of receipts) {
    if (held.has(id) && !plan.remove.includes(id)) await input.saved!(id);
  }

  const askAgain = async (id: string) => {
    // Once while the app is open: a file that is bad where it came from would
    // otherwise be sent and refused forever.
    if (session.asked.has(id)) return;
    await input.askAgain(id);
    session.asked.add(id);
  };
  for (const id of plan.ask) await askAgain(id);

  let full = false;
  const each = async (ids: string[], move: (id: string) => Promise<void>) => {
    for (const id of ids) {
      if (session.off) break;
      try {
        await move(id);
      } catch {
        out.waiting ??= 'connection';
      }
    }
  };
  /** The link, or null after noting why there is none. */
  const link = async (action: 'send' | 'fetch', id: string, size?: number) => {
    const answer = await api.ask(action, id, size);
    if (answer.ok) return answer.url ?? null;
    if (answer.error === 'not set up') session.off = true;
    else if (answer.error === 'account full' || answer.error === 'store full') full = true;
    return null;
  };

  await each(plan.send, async (id) => {
    if (full) return;
    const bytes = await files.read(id);
    const url = bytes && (await link('send', id, bytes.length));
    if (!bytes || !url) return;
    await api.put(url, bytes);
    if ((await api.ask('sent', id)).ok) out.sent.push(id);
  });

  await each(plan.fetch, async (id) => {
    const key = input.keyOf(id);
    if (!key) return;
    const url = await link('fetch', id);
    if (!url) return;
    const bytes = await api.get(url);
    if (!bytes || !opens(bytes, id, key)) return askAgain(id);
    await files.write(id, bytes);
    out.got.push(id);
    if (receipts.has(id)) await input.saved!(id);
  });

  if (session.off) out.waiting = 'not set up';
  else if (full) out.waiting = 'full';
  return out;
}

function opens(bytes: Uint8Array, id: string, key: Uint8Array): boolean {
  try {
    openImage(bytes, id, key);
    return true;
  } catch {
    return false;
  }
}
