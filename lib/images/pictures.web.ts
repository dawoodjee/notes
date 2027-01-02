import { base64ToBytes, bytesToBase64 } from '../crypto/base64';
import { getCurrentUserId } from '@/lib/auth/currentUser';
import { encryptField, tryDecryptField } from '@/lib/crypto/noteCrypto';
import { getPowerSync } from '@/lib/powersync/db';
import { imageFiles, storeFile, withFiles } from './files.web';
import { newImageKey, openImage, sealImage } from './imageFile';
import { resize } from './resize.web';
import { imageText } from './strings';

export const changes = new EventTarget();
export const notify = (message: string) => changes.dispatchEvent(new CustomEvent('message', { detail: message }));

export function readKey(value: string) {
  const key = tryDecryptField(value);
  // The same 32-byte key spelling as tests/fixtures/imageFiles.json.
  return key.ok && /^[A-Za-z0-9+/]{43}=$/.test(key.text) ? base64ToBytes(key.text) : null;
}

/** True until a phone or tablet has the image: a browser may clear its storage. */
export async function onlyInBrowsers(id: string) {
  const row = await getPowerSync().getOptional<{ saved_at: string | null }>('SELECT saved_at FROM images WHERE id = ?', [id]);
  return !row?.saved_at;
}

export async function picture(id: string) {
  const [row, file] = await Promise.all([
    getPowerSync().getOptional<{ key: string }>('SELECT key FROM images WHERE id = ?', [id]),
    imageFiles.read(id),
  ]);
  const key = row && readKey(row.key);
  if (!file || !key) return null;
  const { type, bytes } = openImage(file, id, key);
  return new Blob([bytes.slice()], { type });
}

export async function addPicture(file: Blob) {
  const db = getPowerSync();
  const user = getCurrentUserId();
  const result = await resize(file).catch(() => { throw new Error(imageText.unsupported); });
  return withFiles(async () => {
    if (db !== getPowerSync() || user !== getCurrentUserId()) throw new Error(imageText.failed);
    const id = crypto.randomUUID();
    const key = newImageKey();
    const sealed = sealImage(result, id, key);
    const envelope = encryptField(bytesToBase64(key));
    await storeFile(id, sealed);
    await db.execute('INSERT INTO images (id,user_id,key,bytes,created_at) VALUES (?,?,?,?,?)',
      [id, user, envelope, sealed.length, new Date().toISOString()]);
    try {
      if (!localStorage.getItem('notes-image-notice')) {
        notify(imageText.first);
        localStorage.setItem('notes-image-notice', '1');
      }
    } catch { notify(imageText.first); }
    return { id, width: result.width, height: result.height };
  });
}
