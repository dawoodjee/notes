import type { CommonPowerSyncDatabase } from '@powersync/common';
import { decrypt, encrypt, isEncrypted } from './envelope';

/**
 * Re-encrypt every local note from one data key to another.
 *
 * Needed exactly once per device, when it signs into an account whose notes
 * are encrypted under a different key than the one this device generated at
 * PIN setup. The notes sitting here locally -- written before sign-in, and
 * just claimed by the account -- are under the OLD key; everything arriving
 * from the server is under the NEW one. Without this pass the device would
 * hold two mutually unreadable halves.
 *
 * Runs BEFORE connectPowerSync(), for the same reason claimUnownedNotes does:
 * once sync is live these rows start uploading, and uploading a note still
 * encrypted under the old key would publish content the account cannot read.
 *
 * ALL OR NOTHING, and it runs before the vault's key is replaced
 * (AuthContext's adoptWithKey). It used to run after, one note at a time, and
 * a note whose write failed -- a full disk -- was counted as unreadable. The
 * old key was then wiped, and nothing could ever open that note again.
 *
 * Deliberately writes through raw SQL rather than updateNoteInDB(): that
 * function encrypts with the CURRENT key and refuses to overwrite anything it
 * can't decrypt, both of which are exactly wrong here. It also must not touch
 * updated_at -- this is a change of representation, not an edit, and bumping
 * the timestamp would make every note look newly modified to every other
 * device.
 */
export async function reEncryptLocalNotes(
  db: Pick<CommonPowerSyncDatabase, 'writeTransaction'>,
  oldKey: Uint8Array,
  newKey: Uint8Array,
  /** Told about every body written, so the editor knows it as this device's own (writtenHere). */
  wroteBody: (envelope: string) => void = () => {}
): Promise<{ converted: number; skipped: number }> {
  return db.writeTransaction(async (tx) => {
    let converted = 0;
    let skipped = 0;

    // Only reading may be forgiven. Already under the new key, or under
    // neither: left alone, because a note we cannot read is not a note we
    // should rewrite. A failed WRITE leaves this function and undoes it all.
    const read = (fields: string[]): string[] | null => {
      try {
        // Pre-Stage-6 plaintext passes through, so legacy rows are upgraded too.
        return fields.map((field) => (isEncrypted(field) ? decrypt(field, oldKey) : field));
      } catch {
        skipped++;
        return null;
      }
    };

    const rows = await tx.getAll<{ id: string; body: string; title: string }>('SELECT id, body, title FROM notes');
    for (const row of rows) {
      const plain = read([row.body ?? '', row.title ?? '']);
      if (!plain) continue;
      const body = encrypt(plain[0], newKey);
      wroteBody(body);
      await tx.execute('UPDATE notes SET body = ?, title = ? WHERE id = ?', [body, encrypt(plain[1], newKey), row.id]);
      converted++;
    }

    // Folder names are encrypted with the same key (lib/powersync/folders.ts).
    // Left under the old one, every other device would see folders it could not
    // name. Same rules as notes.
    const folders = await tx.getAll<{ id: string; name: string }>('SELECT id, name FROM folders');
    for (const folder of folders) {
      if (!isEncrypted(folder.name ?? '')) continue;
      const plain = read([folder.name]);
      if (!plain) continue;
      await tx.execute('UPDATE folders SET name = ? WHERE id = ?', [encrypt(plain[0], newKey), folder.id]);
      converted++;
    }

    // Each image's own key, which is all that is under the account's key: the
    // files themselves don't change (lib/images/imageFile.ts).
    const images = await tx.getAll<{ id: string; key: string }>('SELECT id, key FROM images');
    for (const image of images) {
      if (!isEncrypted(image.key ?? '')) continue;
      const plain = read([image.key]);
      if (!plain) continue;
      await tx.execute('UPDATE images SET key = ? WHERE id = ?', [encrypt(plain[0], newKey), image.id]);
      converted++;
    }

    return { converted, skipped };
  });
}

/**
 * Move this device from its own key to the account's, so that at every step the
 * notes and the stored key belong together or can be brought back together.
 *
 * 1. Convert the notes. If that fails nothing has changed, and it can be tried again.
 * 2. Replace the stored key. If that fails, the notes go back to the old key.
 * 3. Convert once more: a save that was under way during 1 and 2 still used the
 *    old key, and this is the last moment anyone has it.
 *
 * Closed between 1 and 2? The device still has its old key, so it asks to join
 * again, and step 1 leaves the already converted notes alone.
 */
export async function moveToKey(
  db: Pick<CommonPowerSyncDatabase, 'writeTransaction'>,
  oldKey: Uint8Array,
  newKey: Uint8Array,
  replaceStoredKey: () => Promise<unknown>,
  wroteBody?: (envelope: string) => void
): Promise<void> {
  await reEncryptLocalNotes(db, oldKey, newKey, wroteBody);
  try {
    await replaceStoredKey();
  } catch (err) {
    await reEncryptLocalNotes(db, newKey, oldKey, wroteBody);
    throw err;
  }
  await reEncryptLocalNotes(db, oldKey, newKey, wroteBody);
}
