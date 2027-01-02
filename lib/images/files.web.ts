import type { ImageFiles } from './transfer';

// Separate metadata so listing files never pulls megabytes into JS. Each
// pair of changes commits together, including in a private browsing session.
type Info = { unused: number | null; sentFor?: string };
const name = 'notes-images';
/** Posted before erasing, so that no tab keeps a transfer going and the erase waiting. */
export const ERASING = 'erasing';
async function transaction<T>(mode: IDBTransactionMode,
  run: (info: IDBObjectStore, files: IDBObjectStore, result: (value: T) => void) => void): Promise<T> {
  return new Promise((resolve, reject) => {
    const open = indexedDB.open(name, 1);
    open.onupgradeneeded = () => {
      open.result.createObjectStore('info');
      open.result.createObjectStore('files');
    };
    open.onerror = () => reject(open.error);
    open.onsuccess = () => {
      const db = open.result;
      const tx = db.transaction(['info', 'files'], mode);
      db.close();
      let value: T;
      tx.oncomplete = () => resolve(value);
      tx.onabort = () => reject(tx.error);
      run(tx.objectStore('info'), tx.objectStore('files'), v => { value = v; });
    };
  });
}

export const infoOf = (id: string) => transaction<Info | undefined>('readonly', (info, _, done) => {
  const req = info.get(id);
  req.onsuccess = () => done(req.result);
});

export const updateInfo = (id: string, change: Partial<Info>) => transaction<void>('readwrite', info => {
  const req = info.get(id);
  req.onsuccess = () => { if (req.result) info.put({ ...req.result, ...change }, id); };
});

export function storeFile(id: string, bytes: Uint8Array) {
  try {
    if (!localStorage.getItem('notes-image-persist')) {
      localStorage.setItem('notes-image-persist', '1');
      void navigator.storage?.persist?.().catch(() => {});
    }
  } catch { /* Storage policy may deny persistence. The file can still be stored. */ }
  return transaction<void>('readwrite', (info, files) => {
    files.put(bytes, id);
    info.put({ unused: null }, id);
  });
}

export const imageFiles: ImageFiles = {
  list: () => transaction('readonly', (info, _, done) => {
    const result = new Map<string, number | null>();
    const req = info.openCursor();
    req.onsuccess = () => {
      const cursor = req.result;
      if (!cursor) return done(result);
      result.set(String(cursor.key), cursor.value.unused);
      cursor.continue();
    };
  }),
  read: id => transaction('readonly', (_, files, done) => {
    const req = files.get(id);
    req.onsuccess = () => done(req.result ?? null);
  }),
  write: storeFile,
  setUnused: (id, unused) => updateInfo(id, { unused }),
  remove: id => transaction('readwrite', (info, files) => { info.delete(id); files.delete(id); }),
};

export function withFiles<T>(run: () => Promise<T>) {
  return navigator.locks.request(name, { mode: 'shared' }, run);
}

export async function eraseImages() {
  const channel = new BroadcastChannel(name);
  channel.postMessage(ERASING);
  channel.close();
  await navigator.locks.request(name, () => transaction<void>('readwrite', (info, files) => { info.clear(); files.clear(); }));
}
