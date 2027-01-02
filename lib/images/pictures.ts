import AsyncStorage from '@react-native-async-storage/async-storage';
import { randomUUID } from 'expo-crypto';
import { Alert, NativeEventEmitter } from 'react-native';
import { getCurrentUserId } from '@/lib/auth/currentUser';
import { base64ToBytes, bytesToBase64 } from '@/lib/crypto/base64';
import { encryptField } from '@/lib/crypto/noteCrypto';
import { getPowerSync } from '@/lib/powersync/db';
import { generation, imageFiles, picturesModule, withFiles } from './files';
import { newImageKey, openImage, sealImage, type ImageType } from './imageFile';
import { MAX_FILE } from './imageSize';
import { readKey } from './key';
import { imageText } from './strings';

type Prepared = { encoded: string; type: ImageType; width: number; height: number };
type Request = { token: string } & ({ id: string } | Prepared | { error: boolean });

// Keep the existing base64 codec, without a chain of millions of small strings.
export function encode(bytes: Uint8Array) {
  const parts = [];
  for (let i = 0; i < bytes.length; i += 12288) parts.push(bytesToBase64(bytes.subarray(i, i + 12288)));
  return parts.join('');
}

export async function picture(id: string) {
  const [row, file] = await Promise.all([
    getPowerSync().getOptional<{ key: string }>('SELECT key FROM images WHERE id = ?', [id]),
    imageFiles.read(id),
  ]);
  const key = row && readKey(row.key);
  return file && key ? openImage(file, id, key) : null;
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
  return (image: Prepared) => withFiles(async () => {
    if (epoch !== generation || db !== getPowerSync() || user !== getCurrentUserId()) throw new Error(imageText.failed);
    const { type, width, height } = image;
    const id = randomUUID().toLowerCase();
    const key = newImageKey();
    const sealed = sealImage({ type, bytes: base64ToBytes(image.encoded) }, id, key);
    if (sealed.length > MAX_FILE) throw new Error(imageText.failed);
    const envelope = encryptField(bytesToBase64(key));
    await imageFiles.write(id, sealed);
    const now = new Date().toISOString();
    await db.execute('INSERT INTO images (id,user_id,key,bytes,created_at,saved_at) VALUES (?,?,?,?,?,?)',
      [id, user, envelope, sealed.length, now, now]);
    void firstPicture();
    return { id, width, height };
  });
}

export function listenForPictures() {
  const store = writer();
  const emitter = new NativeEventEmitter(picturesModule);
  const listener = emitter.addListener('NotesPicture', async (request: Request) => {
    let reply;
    try {
      if ('id' in request) {
        const data = await picture(request.id);
        if (data) reply = { encoded: encode(data.bytes), type: data.type };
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
  return listener;
}
