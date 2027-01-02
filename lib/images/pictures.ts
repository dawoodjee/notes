import AsyncStorage from '@react-native-async-storage/async-storage';
import { randomUUID } from 'expo-crypto';
import { Alert, NativeEventEmitter } from 'react-native';
import { getCurrentUserId } from '@/lib/auth/currentUser';
import { bytesToBase64 } from '@/lib/crypto/base64';
import { encryptField } from '@/lib/crypto/noteCrypto';
import { getPowerSync } from '@/lib/powersync/db';
import { generation, picturesModule, withFiles } from './files';
import { newImageKey } from './imageFile';
import { readKey } from './key';
import { imageText } from './strings';

// The native side holds the pictures, encrypts them and keeps the files: in
// JavaScript a megabyte takes a second, with the whole app standing still.
// What belongs to the account stays here: ids, keys and rows.

/** A picture made smaller, waiting natively under `picture`. */
type Prepared = { picture: string; width: number; height: number };
type Request = { token: string } & ({ id: string } | Prepared | { error: boolean });

/** The image's own key, as the native side reads it. */
export async function keyOf(id: string) {
  const row = await getPowerSync().getOptional<{ key: string }>('SELECT key FROM images WHERE id = ?', [id]);
  const key = row && readKey(row.key);
  return key && bytesToBase64(key);
}

async function firstPicture() {
  const name = 'notes-image-notice';
  if (await AsyncStorage.getItem(name).catch(() => null)) return;
  Alert.alert(imageText.image, imageText.first);
  await AsyncStorage.setItem(name, '1').catch(() => {});
}

// Capture the vault before asking ImageIO to do asynchronous work.
export function writer() {
  const db = getPowerSync();
  const user = getCurrentUserId();
  const epoch = generation;
  return ({ picture, width, height }: Prepared) => withFiles(async () => {
    if (epoch !== generation || db !== getPowerSync() || user !== getCurrentUserId()) throw new Error(imageText.failed);
    const id = randomUUID().toLowerCase();
    const key = bytesToBase64(newImageKey());
    const envelope = encryptField(key);
    const bytes: number = await picturesModule.store(picture, id, key);
    const now = new Date().toISOString();
    await db.execute('INSERT INTO images (id,user_id,key,bytes,created_at,saved_at) VALUES (?,?,?,?,?,?)',
      [id, user, envelope, bytes, now, now]);
    void firstPicture();
    return { id, width, height };
  });
}

// Two screens of the app can be mounted at once, each watching. The newest
// answers, or every picture would be stored twice.
const listeners: object[] = [];

export function listenForPictures() {
  const me = {};
  listeners.push(me);
  const store = writer();
  const emitter = new NativeEventEmitter(picturesModule);
  const listener = emitter.addListener('NotesPicture', async (request: Request) => {
    if (listeners.at(-1) !== me) return;
    let reply;
    try {
      if ('id' in request) {
        const key = await keyOf(request.id);
        if (key) reply = { key };
      } else if ('error' in request) {
        Alert.alert(imageText.image, imageText.unsupportedDevice);
      } else {
        reply = await store(request);
      }
    } catch {
      if (!('id' in request)) Alert.alert(imageText.image, imageText.failed);
    } finally {
      picturesModule.reply(request.token, reply ?? {});
    }
  });
  picturesModule.configure(imageText);
  return {
    remove() {
      const at = listeners.indexOf(me);
      if (at < 0) return;
      listener.remove();
      listeners.splice(at, 1);
      if (!listeners.length) picturesModule.clear();
    },
  };
}
