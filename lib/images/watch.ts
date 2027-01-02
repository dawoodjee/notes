import { getCurrentUserId } from '@/lib/auth/currentUser';
import { getPowerSync, listAllNotes } from '@/lib/powersync/db';
import { supabase } from '@/lib/supabase/client';
import { usedImages } from './checks';
import { imageFiles, infoOf, updateInfo, withFiles } from './files';
import { MAX_FILE } from './imageSize';
import { readKey } from './key';
import { imageText } from './strings';
import { moveImages, type ImageApi, type ImageCarrier } from './transfer';
import type { ImageRow } from './plan';

/** Long, for 5 MB over a slow connection. `stop` cuts it short. */
const TRANSFER_MS = 180_000;
/** After a failure. Otherwise rows, notes and the connection coming back start a pass. */
const RETRY_MS = 60_000;

function limited(stop: AbortSignal) {
  const limit = new AbortController();
  const end = () => limit.abort();
  if (stop.aborted) end();
  stop.addEventListener('abort', end);
  const timer = setTimeout(end, TRANSFER_MS);
  return { signal: limit.signal, done: () => { clearTimeout(timer); stop.removeEventListener('abort', end); } };
}

const imageApi = (stop: AbortSignal): ImageApi => ({
  async ask(action, id, size) {
    const { data, error } = await supabase.functions.invoke('images', { body: { action, id, size } });
    if (!error) return { ok: true, url: data.url };
    if (error.context instanceof Response) return { ok: false, error: (await error.context.json()).error };
    throw error;
  },
  async put(url, bytes) {
    const { signal, done } = limited(stop);
    try {
      const res = await fetch(url, { method: 'PUT', headers: { 'Content-Type': 'application/octet-stream' }, body: bytes.slice(), signal });
      if (!res.ok) throw new Error('Upload failed');
    } finally { done(); }
  },
  async get(url) {
    const { signal, done } = limited(stop);
    try {
      const res = await fetch(url, { signal });
      if (res.status === 404) return null;
      if (!res.ok || Number(res.headers.get('content-length')) > MAX_FILE) throw new Error('Download failed');
      return new Uint8Array(await res.arrayBuffer());
    } finally { done(); }
  },
});

type Row = ImageRow & { key: string; saved_at: string | null; user_id: string | null };

// Acknowledgement can arrive before PowerSync reflects sent_at in another
// tab. Remember which request was satisfied, under the same cross-tab lock.
const request = (r: Row) => JSON.stringify([r.user_id, r.sent_at, r.wanted_at]);

interface Environment {
  durable: boolean;
  carrier?: ImageCarrier;
  exclusive(pass: () => Promise<void>): Promise<void>;
  refresh(): void;
  notify(message: string): void;
  connect(schedule: () => void, stop: () => void): { broadcast(): void; close(): void };
}

export function watch(user: string | null, env: Environment) {
  const db = getPowerSync();
  const session = { off: false, asked: new Set<string>() };
  const abort = new AbortController();
  const { refresh, notify } = env;
  let waiting = '';
  const api = imageApi(abort.signal);
  const active = () => !abort.signal.aborted && getCurrentUserId() === user;
  async function pass() {
    if (!active()) return;
    const rows = await db.getAll<Row>('SELECT * FROM images');
    if (!rows.length) return;
    const complete = !user || db.currentStatus.hasSynced === true;
    const used = complete ? usedImages(true, await listAllNotes()) : null;
    if (!active()) return;
    const byId = new Map(rows.map(row => [row.id, row]));
    const eligible: Row[] = [];
    for (const row of rows) {
      if (!user || row.user_id !== user) continue;
      if ((!row.sent_at || row.wanted_at) && (await infoOf(row.id))?.sentFor === request(row)) continue;
      eligible.push(row);
    }
    const result = await moveImages({
      api, files: imageFiles, carrier: env.carrier, rows: eligible, used, session, now: Date.now(),
      saved: env.durable ? async id => {
        if (active()) await db.execute('UPDATE images SET saved_at=? WHERE id=? AND saved_at IS NULL',
          [new Date().toISOString(), id]);
      } : undefined,
      keyOf: id => readKey(byId.get(id)!.key),
      askAgain: async id => {
        await db.execute('UPDATE images SET wanted_at=? WHERE id=? AND wanted_at IS NULL', [new Date().toISOString(), id]);
      },
    });
    for (const id of result.sent) await updateInfo(id, { sentFor: request(byId.get(id)!) });
    if (result.got.length) { refresh(); events.broadcast(); }
    if (result.waiting && waiting !== result.waiting && result.waiting !== 'connection')
      notify(result.waiting === 'full' ? imageText.full : imageText.unavailable);
    waiting = result.waiting ?? '';
  }
  let timer: ReturnType<typeof setTimeout>;
  let retry: ReturnType<typeof setTimeout>;
  let running = false;
  let again = false;
  const schedule = () => {
    clearTimeout(timer);
    timer = setTimeout(async () => {
      if (running) { again = true; return; }
      running = true;
      let failed = false;
      try { await env.exclusive(() => withFiles(pass)); } catch { failed = true; }
      finally {
        running = false;
        clearTimeout(retry);
        if (active() && (failed || waiting === 'connection' || waiting === 'full')) retry = setTimeout(schedule, RETRY_MS);
        if (again && active()) { again = false; schedule(); }
      }
    }, 250);
  };
  db.watch('SELECT * FROM images', [], { onResult: () => { refresh(); schedule(); } }, { signal: abort.signal });
  db.watch('SELECT id, updated_at FROM notes', [], { onResult: schedule }, { signal: abort.signal });
  const events = env.connect(schedule, stop);
  return stop;

  function stop() {
    abort.abort();
    session.off = true;
    events.close();
    clearTimeout(timer);
    clearTimeout(retry);
  }
}
