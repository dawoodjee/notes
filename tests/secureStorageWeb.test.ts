import { describe, it, expect } from './harness';

/**
 * The web key store, against a pretend browser database that can refuse.
 *
 * The rule under test: "the browser wouldn't let me look" must never be
 * reported as "there is nothing there". The app wipes local notes when their
 * key is truly gone, so mixing the two up deletes notes.
 */
type Store = Map<string, unknown>;

function pretendBrowser() {
  const stores: Record<string, Store> = { items: new Map(), keys: new Map() };
  const trouble = {
    /** Throw on the next N uses of the key's own store. */
    refuseKeys: 0,
    /** The record is there, but reads come back empty: Safari, keychain shut. */
    hideKey: false,
    /** Another tab saves its key just before we save ours. */
    otherTabFirst: null as unknown,
  };

  const objectStore = (name: string) => {
    const data = stores[name];
    const request = (work: () => unknown) => {
      if (name === 'keys' && trouble.refuseKeys > 0) {
        trouble.refuseKeys--;
        throw new DOMException('The object can not be cloned.', 'DataCloneError');
      }
      const r: any = {};
      queueMicrotask(() => {
        try {
          r.result = work();
          r.onsuccess?.();
        } catch (err) {
          r.error = err;
          r.onerror?.();
        }
      });
      return r;
    };
    return {
      get: (k: string) => request(() => (name === 'keys' && trouble.hideKey ? null : data.get(k))),
      count: (k: string) => request(() => (data.has(k) ? 1 : 0)),
      put: (v: unknown, k: string) => request(() => void data.set(k, v)),
      add: (v: unknown, k: string) =>
        request(() => {
          if (name === 'keys' && trouble.otherTabFirst) {
            data.set(k, trouble.otherTabFirst);
            trouble.otherTabFirst = null;
          }
          if (data.has(k)) throw new DOMException('Key already exists', 'ConstraintError');
          data.set(k, v);
        }),
      delete: (k: string) => request(() => void data.delete(k)),
      clear: () => request(() => data.clear()),
    };
  };

  (globalThis as any).indexedDB = {
    open: () => {
      const r: any = {
        result: {
          close() {},
          transaction: () => {
            const tx: any = { objectStore };
            setTimeout(() => tx.oncomplete?.(), 0);
            return tx;
          },
        },
      };
      queueMicrotask(() => r.onsuccess?.());
      return r;
    },
  };
  return { stores, trouble };
}

type KeyStore = typeof import('../lib/crypto/secureStorage.web');

/** A freshly opened page: same browser storage, nothing remembered. */
async function openPage(): Promise<KeyStore> {
  const file = require.resolve('../lib/crypto/secureStorage.web.ts');
  delete require.cache[file];
  return require('../lib/crypto/secureStorage.web.ts');
}

const outcome = (p: Promise<unknown>) => p.then((v) => v, () => 'REFUSED');

describe('web key store: refused is not missing', () => {
  it('a value survives into the next page', async () => {
    pretendBrowser();
    await (await openPage()).setItemAsync('a', 'one');
    expect(await (await openPage()).getItemAsync('a')).toBe('one');
  });

  it('a short refusal while making the first key is ridden out', async () => {
    const { trouble } = pretendBrowser();
    trouble.refuseKeys = 1;
    const page = await openPage();
    await page.setItemAsync('a', 'one');
    expect(await page.getItemAsync('a')).toBe('one');
  });

  it('a lasting refusal is an error, never "nothing stored"', async () => {
    const { trouble } = pretendBrowser();
    await (await openPage()).setItemAsync('a', 'one');
    trouble.refuseKeys = Infinity;
    expect(await outcome((await openPage()).getItemAsync('a'))).toBe('REFUSED');
  });

  it('the same page can try again once the browser allows it', async () => {
    const { trouble } = pretendBrowser();
    await (await openPage()).setItemAsync('a', 'one');
    trouble.refuseKeys = Infinity;
    const page = await openPage();
    await outcome(page.getItemAsync('a'));
    trouble.refuseKeys = 0;
    expect(await outcome(page.getItemAsync('a'))).toBe('one');
  });

  it('a key that is there but reads as empty is never replaced', async () => {
    const { stores, trouble } = pretendBrowser();
    await (await openPage()).setItemAsync('a', 'one');
    const before = stores.keys.get('kek.v1');
    trouble.hideKey = true;
    expect(await outcome((await openPage()).setItemAsync('b', 'two'))).toBe('REFUSED');
    expect(stores.keys.get('kek.v1') === before).toBe(true);
    trouble.hideKey = false;
    expect(await (await openPage()).getItemAsync('a')).toBe('one');
  });

  it('two tabs opening first at once agree on one key', async () => {
    const { trouble } = pretendBrowser();
    trouble.otherTabFirst = await crypto.subtle.generateKey({ name: 'AES-GCM', length: 256 }, false, [
      'encrypt',
      'decrypt',
    ]);
    await (await openPage()).setItemAsync('a', 'one');
    expect(await (await openPage()).getItemAsync('a')).toBe('one');
  });

  it('a value under a lost key: a setting reads as unset, a key as an error', async () => {
    const { stores } = pretendBrowser();
    await (await openPage()).setItemAsync('a', 'one');
    stores.keys.clear();
    const page = await openPage();
    expect(await page.getItemAsync('a')).toBe(null);
    expect(await outcome(page.getKeyItemAsync('a'))).toBe('REFUSED');
  });

  it('starting over works even when the old key can never be read', async () => {
    const { trouble } = pretendBrowser();
    await (await openPage()).setItemAsync('a', 'one');
    trouble.hideKey = true;
    const page = await openPage();
    await page.discardIfUnreadable();
    trouble.hideKey = false;
    await page.setItemAsync('a', 'new');
    expect(await page.getItemAsync('a')).toBe('new');
  });

  it('starting over leaves a readable store alone', async () => {
    pretendBrowser();
    await (await openPage()).setItemAsync('a', 'one');
    const page = await openPage();
    await page.discardIfUnreadable();
    expect(await page.getItemAsync('a')).toBe('one');
  });
});
