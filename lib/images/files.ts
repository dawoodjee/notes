import { NativeModules, Platform } from 'react-native';
import { imageIdOf } from './imageTag';
import { bytesToBase64 } from '../crypto/base64';
import type { ImageCarrier, ImageFiles } from './transfer';

type Info = { unused: number | null; sentFor?: string };
export const picturesModule = Platform.OS === 'ios' ? NativeModules.NotesPictures : undefined;

// Foundation supplies Application Support. Keep the default protection and
// backup policy, like notes-v2.db. Expo's document directory is user-visible.
function directory() {
  // eslint-disable-next-line @typescript-eslint/no-require-imports
  const { Directory } = require('expo-file-system') as typeof import('expo-file-system');
  return new Directory(picturesModule.directory);
}
function file(id: string, suffix = '') {
  if (imageIdOf('notes-image:' + id) !== id) throw new Error('Invalid image id');
  // eslint-disable-next-line @typescript-eslint/no-require-imports
  const { File } = require('expo-file-system') as typeof import('expo-file-system');
  return new File(directory(), id + suffix);
}

// A lost or interrupted sidecar write can only cause a resend or restart
// the 30-day grace period. Never treat missing metadata as expired.
export async function infoOf(id: string): Promise<Info> {
  try {
    const sidecar = file(id, '.json');
    if (sidecar.exists) {
      const { unused, sentFor } = JSON.parse(sidecar.textSync());
      return { unused: Number.isFinite(unused) ? unused : null, sentFor };
    }
  } catch { /* Rebuild on the next pass. */ }
  return { unused: null };
}

export async function updateInfo(id: string, change: Partial<Info>) {
  const info = await infoOf(id);
  if (file(id).exists) file(id, '.json').write(JSON.stringify({ ...info, ...change }));
}

/** Natively, straight between the store and the encrypted file. */
export const imageCarrier: ImageCarrier = {
  async size(id) {
    const source = file(id);
    return source.exists ? source.size : null;
  },
  put: (url, id) => picturesModule.upload(id, url),
  async get(url, id, key) {
    const old = file(id, '.json');
    if (old.exists) old.delete();
    return picturesModule.download(id, url, bytesToBase64(key));
  },
};

export const imageFiles: ImageFiles = {
  async list() {
    const held = new Map<string, number | null>();
    const dir = directory();
    if (dir.exists) for (const entry of dir.list()) {
      const id = imageIdOf('notes-image:' + entry.name);
      if (id) held.set(id, (await infoOf(id)).unused);
      else if (entry.name.endsWith('.partial')) entry.delete();
    }
    return held;
  },
  async read(id) {
    const source = file(id);
    return source.exists ? source.bytes() : null;
  },
  async write(id, bytes) {
    const dir = directory();
    dir.create({ intermediates: true, idempotent: true });
    const target = file(id);
    const temp = file(id, '.partial');
    const info = file(id, '.json');
    if (info.exists) info.delete();
    // Synchronous through rename. No other JS writer or cleanup can interleave.
    temp.write(bytes);
    if (temp.size !== bytes.length) throw new Error('Incomplete image');
    temp.move(target);
  },
  setUnused: (id, unused) => updateInfo(id, { unused }),
  async remove(id) {
    for (const entry of [file(id), file(id, '.json')]) if (entry.exists) entry.delete();
  },
};

const pending = new Set<Promise<unknown>>();
let erasing = false;
export let generation = 0;
export const onErase = new Set<() => void>();

export async function withFiles<T>(run: () => Promise<T>): Promise<T> {
  if (erasing) throw new Error('Erasing images');
  const task = run();
  pending.add(task);
  try { return await task; } finally { pending.delete(task); }
}

export async function eraseImages() {
  if (!picturesModule) return;
  erasing = true;
  generation++;
  try {
    for (const stop of onErase) stop();
    await Promise.allSettled([...pending]);
    picturesModule.clear();
    const dir = directory();
    if (dir.exists) dir.delete();
  } finally { erasing = false; }
}
