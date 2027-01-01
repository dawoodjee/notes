/**
 * The web keychain: IndexedDB, with every value encrypted under a key that
 * script cannot read.
 *
 * ── WHAT THIS REPLACED, AND WHY IT WAS RIGHT AT THE TIME ──────────────────
 *
 * Until Stage 13a this was an in-memory `Map` that died with the tab. That was
 * deliberate, not a shortcut: the items stored here are the device key and the
 * wrapped vault -- the keys that make every note readable -- and the only
 * places to put them on web (`localStorage`, plain IndexedDB) are readable by
 * any script on the origin. Keeping them in memory made "web is session-only" a
 * STRUCTURAL fact rather than a promise, so the at-rest question could not be
 * pre-empted before Stage 13's spike answered it.
 *
 * The spike answered it (`dev-docs/web-at-rest-findings.md`), so the trade the
 * Map existed to avoid can now be made properly.
 *
 * ── THE DESIGN: A NON-EXTRACTABLE KEY, ONE LEVEL UP ───────────────────────
 *
 * WebCrypto can generate a key with `extractable: false` and hand back a
 * `CryptoKey` HANDLE. Structured clone stores that handle in IndexedDB and
 * brings it back across reloads -- but `crypto.subtle.exportKey()` on it throws
 * `InvalidAccessError`, so the raw bytes are never available to JavaScript, not
 * even to this file. The browser holds the material; the page only gets to
 * point at it.
 *
 * The spike proposed this for the database key specifically. It is applied here
 * instead, one level up, so that EVERY value crossing the seam is encrypted and
 * nothing above it has to know or opt in. That is why this file encrypts a
 * theme preference with the same care as the device key: a seam with exceptions
 * is a seam someone forgets to use.
 *
 * The Supabase session token (`lib/supabase/client.ts`) and the plaintext
 * endpoint tokens (`lib/plaintext/endpoints.ts`) come along for free, and both
 * are things the old Map never had to think about because it never wrote them
 * down.
 *
 * ── WHAT IT DOES AND DOES NOT DEFEND ──────────────────────────────────────
 *
 * Defeats disk inspection and key exfiltration: someone copying the browser
 * profile gets ciphertext and a handle that is useless outside this browser.
 *
 * Does NOT defeat script running on the origin. An XSS can simply CALL
 * `getItemAsync` -- non-extractable means "cannot read the bytes", not "cannot
 * use the key". That is web's residual gap versus native and it is stated
 * plainly in the findings doc rather than papered over here.
 */
import { askAgain } from '@/lib/pwa/askAgain';

export type SecureStorageOptions = {
  /** Accepted and ignored: there is no keychain here to be picky about. */
  keychainAccessible?: unknown;
};

export const WHEN_UNLOCKED_THIS_DEVICE_ONLY = undefined as unknown as number;

/**
 * False now. Web outlives the tab, so the UI must stop saying otherwise -- see
 * `components/SyncRecoverySection.tsx`, which reads this to decide between
 * "This session only" and "Encrypted on this device".
 */
export const isSessionOnly = false;

const DB_NAME = 'notes-secure-store';
const DB_VERSION = 1;
/** Values, keyed by the caller's key. */
const ITEMS = 'items';
/** Exactly one record: the non-extractable key handle. */
const KEYS = 'keys';
const KEK_ID = 'kek.v1';

/** AES-GCM's standard nonce length. Never reused -- fresh per write. */
const IV_BYTES = 12;

function openStore(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, DB_VERSION);
    request.onupgradeneeded = () => {
      const db = request.result;
      if (!db.objectStoreNames.contains(ITEMS)) db.createObjectStore(ITEMS);
      if (!db.objectStoreNames.contains(KEYS)) db.createObjectStore(KEYS);
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error);
  });
}

function run<T>(store: string, mode: IDBTransactionMode, body: (s: IDBObjectStore) => IDBRequest): Promise<T> {
  return askAgain(() => openStore().then(
    (db) =>
      new Promise<T>((resolve, reject) => {
        const tx = db.transaction(store, mode);
        tx.oncomplete = () => db.close();
        tx.onabort = () => {
          db.close();
          reject(tx.error);
        };
        const request = body(tx.objectStore(store));
        request.onsuccess = () => resolve(request.result as T);
        request.onerror = () => reject(request.error);
      })
  ));
}

/**
 * The key-encrypting key, created once per browser profile and never exported.
 *
 * Memoised because every read and write needs it and an IndexedDB round trip
 * per call would put one on the critical path of every settings read at boot.
 * The in-flight promise is memoised rather than the resolved key, so two
 * concurrent first-callers cannot both generate a key and have one silently
 * overwrite the other -- which would leave every value written by the loser
 * permanently undecryptable.
 *
 * A FAILURE is not remembered, or "Try again" would only ever get the same one
 * back until the page was reloaded.
 */
let kekPromise: Promise<CryptoKey> | null = null;

function getKek(): Promise<CryptoKey> {
  if (kekPromise) return kekPromise;
  const attempt = loadKek();
  kekPromise = attempt;
  attempt.catch(() => {
    if (kekPromise === attempt) kekPromise = null;
  });
  return attempt;
}

/**
 * Wait this long before asking the browser again.
 *
 * Seen on fresh Macs at GitHub (2026-12-24): Safari's engine locks stored keys
 * with a master key in the Mac's keychain. Two windows creating that master key
 * at once leaves one refused ("The object can not be cloned"), and a moment
 * later it works.
 */
const RETRY_AFTER_MS = [150, 600];

async function loadKek(): Promise<CryptoKey> {
  for (const delay of RETRY_AFTER_MS) {
    try {
      return await findOrMakeKek();
    } catch {
      await new Promise((resolve) => setTimeout(resolve, delay));
    }
  }
  return findOrMakeKek();
}

async function findOrMakeKek(): Promise<CryptoKey> {
  const existing = await run<CryptoKey | null | undefined>(KEYS, 'readonly', (s) => s.get(KEK_ID));
  if (existing) return existing;

  // There, but handed back empty: Safari can do this when the keychain won't
  // open. Making a new key here would lock away everything under the old one.
  if ((await run<number>(KEYS, 'readonly', (s) => s.count(KEK_ID))) > 0) {
    throw new Error("The browser wouldn't unlock the key for this device's notes.");
  }

  const created = await crypto.subtle.generateKey({ name: 'AES-GCM', length: 256 }, false, [
    'encrypt',
    'decrypt',
  ]);
  // `add`, not `put`: it fails if another tab saved one since we looked, and
  // the next attempt then finds that one.
  await run(KEYS, 'readwrite', (s) => s.add(created, KEK_ID));
  return created;
}

/**
 * `{iv, data}` rather than a concatenated buffer: IndexedDB stores structured
 * clones, so there is nothing to gain from packing it by hand and a real risk
 * of getting the offsets wrong.
 *
 * Both are plain `ArrayBuffer`s. A `Uint8Array` would round-trip through
 * IndexedDB just as happily, but it comes back typed `Uint8Array<ArrayBufferLike>`
 * -- which TypeScript will not accept as a `BufferSource`, because
 * `ArrayBufferLike` admits `SharedArrayBuffer`. Storing the buffer sidesteps a
 * cast at the one call site where a wrong type would mean a silent decrypt
 * failure rather than a compile error.
 */
interface Envelope {
  iv: ArrayBuffer;
  data: ArrayBuffer;
}

/**
 * Null means one thing: nothing is stored. A browser that won't let us look
 * throws, as the phones' keychain does, because the app wipes local notes when
 * their key is truly gone (`loadKeys` in contexts/VaultContext.tsx). Until
 * 2026-12-24 a refusal came back as null too, and one of them deleted every
 * note on the device.
 *
 * `undecryptable` is for a value that is there but no longer opens, because the
 * key changed under it. For a setting or a session "unset" is the kind answer.
 * For the keys to the notes it isn't: see getKeyItemAsync.
 */
async function read(key: string, undecryptable: 'null' | 'throw'): Promise<string | null> {
  const stored = await run<Envelope | undefined>(ITEMS, 'readonly', (s) => s.get(key));
  if (!stored) return null;

  const kek = await getKek();
  try {
    const plain = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: stored.iv }, kek, stored.data);
    return new TextDecoder().decode(plain);
  } catch {
    if (undecryptable === 'null') return null;
    throw new Error(`The keys to this device's notes are damaged (${key}).`);
  }
}

export function getItemAsync(key: string): Promise<string | null> {
  return read(key, 'null');
}

/** For the keys to the notes: a damaged one is an error, never "none". */
export function getKeyItemAsync(key: string): Promise<string | null> {
  return read(key, 'throw');
}

/**
 * Only for someone who has chosen "Delete local data and restart". If the
 * browser will never give up the old key, clear it out so a new one can be made.
 */
export async function discardIfUnreadable(): Promise<void> {
  try {
    await getKek();
  } catch {
    await run(ITEMS, 'readwrite', (s) => s.clear());
    await run(KEYS, 'readwrite', (s) => s.clear());
  }
}

export async function setItemAsync(key: string, value: string): Promise<void> {
  const iv = crypto.getRandomValues(new Uint8Array(IV_BYTES));
  const data = await crypto.subtle.encrypt(
    { name: 'AES-GCM', iv },
    await getKek(),
    new TextEncoder().encode(value)
  );
  await run(ITEMS, 'readwrite', (s) => s.put({ iv: iv.buffer, data } satisfies Envelope, key));
}

export async function deleteItemAsync(key: string): Promise<void> {
  await run(ITEMS, 'readwrite', (s) => s.delete(key));
}
