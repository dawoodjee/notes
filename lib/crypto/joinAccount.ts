import type { CommonPowerSyncDatabase } from '@powersync/common';
import { recordWrittenHere } from '@/lib/notes/writtenHere';
import { clearNoteCryptoCache } from './noteCrypto';
import { moveToKey } from './reEncrypt';
import { adoptAccountDataKey, getDataKey } from './vault';

/**
 * This device takes over the account's key, notes and all (reEncrypt.ts says
 * in which order, and why). In lib/crypto because it is the one moment the old
 * key is held outside the vault: for this function, and wiped at the end of it.
 */
export async function joinAccountKey(
  db: Pick<CommonPowerSyncDatabase, 'writeTransaction'>,
  accountKey: Uint8Array,
  ...account: DropFirst<Parameters<typeof adoptAccountDataKey>>
): Promise<void> {
  // A copy: the vault lets go of its own when the key is replaced.
  const previousKey = getDataKey().slice();
  try {
    await moveToKey(
      db,
      previousKey,
      accountKey,
      () => adoptAccountDataKey(accountKey, ...account),
      recordWrittenHere
    );
  } finally {
    previousKey.fill(0);
    // Keyed by ciphertext, and every ciphertext just changed.
    clearNoteCryptoCache();
  }
}

type DropFirst<T extends unknown[]> = T extends [unknown, ...infer Rest] ? Rest : never;
