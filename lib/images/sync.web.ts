import { getCurrentUserId } from '@/lib/auth/currentUser';
import { getPowerSync, listAllNotes } from '@/lib/powersync/db';
import { supabase } from '@/lib/supabase/client';
import { usedImages } from './checks';
import { imageFiles, infoOf, updateInfo, withFiles } from './files.web';
import { MAX_FILE } from './imageSize';
import { changes, notify, readKey } from './pictures.web';
import { imageText } from './strings';
import { moveImages, type ImageApi } from './transfer';
import type { ImageRow } from './plan';

const api: ImageApi = {
  async ask(action, id, size) {
    const { data, error } = await supabase.functions.invoke('images', { body: { action, id, size } });
    if (!error) return { ok: true, url: data.url };
    if (error.context instanceof Response) return { ok: false, error: (await error.context.json()).error };
    throw error;
  },
  async put(url, bytes) {
    const res = await fetch(url, { method: 'PUT', headers: { 'Content-Type': 'application/octet-stream' },
      body: bytes.slice(), signal: AbortSignal.timeout(30000) });
    if (!res.ok) throw new Error('Upload failed');
  },
  async get(url) {
    const res = await fetch(url, { signal: AbortSignal.timeout(30000) });
    if (res.status === 404) return null;
    if (!res.ok || Number(res.headers.get('content-length')) > MAX_FILE) throw new Error('Download failed');
    return new Uint8Array(await res.arrayBuffer());
  },
};

type Row = ImageRow & { key: string; user_id: string | null };

// Acknowledgement can arrive before PowerSync reflects sent_at in another
// tab. Remember which request was satisfied, under the same cross-tab lock.
const request = (r: Row) => JSON.stringify([r.user_id, r.sent_at, r.wanted_at]);

export function watchImages(user: string | null) {
  const db = getPowerSync();
  const session = { off: false, asked: new Set<string>() };
  const abort = new AbortController();
  const channel = new BroadcastChannel('notes-images');
  const refresh = () => changes.dispatchEvent(new Event('refresh'));
  channel.onmessage = refresh;
  let waiting = '';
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
      api, files: imageFiles, rows: eligible, used, session, now: Date.now(),
      keyOf: id => readKey(byId.get(id)!.key),
      askAgain: async id => {
        await db.execute('UPDATE images SET wanted_at=? WHERE id=? AND wanted_at IS NULL', [new Date().toISOString(), id]);
      },
    });
    for (const id of result.sent) await updateInfo(id, { sentFor: request(byId.get(id)!) });
    if (result.got.length) { refresh(); channel.postMessage('refresh'); }
    if (result.waiting && waiting !== result.waiting && result.waiting !== 'connection')
      notify(result.waiting === 'full' ? imageText.full : imageText.unavailable);
    waiting = result.waiting ?? '';
  }
  let timer: ReturnType<typeof setTimeout>;
  let running = false;
  let again = false;
  const schedule = () => {
    clearTimeout(timer);
    timer = setTimeout(async () => {
      if (running) { again = true; return; }
      running = true;
      try { await navigator.locks.request('notes-image-transfer', () => withFiles(pass)); } catch { /* Offline or locked. Next tick retries. */ }
      finally {
        running = false;
        if (again && active()) { again = false; schedule(); }
      }
    }, 250);
  };
  db.watch('SELECT * FROM images', [], { onResult: () => { refresh(); schedule(); } }, { signal: abort.signal });
  db.watch('SELECT id, updated_at FROM notes', [], { onResult: schedule }, { signal: abort.signal });
  window.addEventListener('online', schedule);
  const interval = setInterval(schedule, 10000);
  return () => {
    abort.abort();
    session.off = true;
    channel.close();
    clearTimeout(timer);
    clearInterval(interval);
    window.removeEventListener('online', schedule);
  };
}
