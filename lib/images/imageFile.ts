import { xchacha20poly1305 } from '@noble/ciphers/chacha.js';
import { randomBytes, utf8ToBytes } from '@noble/ciphers/utils.js';

/**
 * An image as it is stored and sent:
 *
 *     "NIM1" | nonce (24 bytes) | encrypted ( type (1 byte) | picture ) + tag
 *
 * The type is inside the encrypted part, so whoever stores the file learns only
 * its size. The image's id is bound in, so one file can't stand in for another.
 *
 * Each image has its own random key, kept in its database row under the
 * account's key. Moving to another account key then changes a short string per
 * image, not every file on every device.
 *
 * XChaCha20 and not the notes' AES-GCM: without hardware help in JavaScript it
 * is several times faster on megabytes, and Android can do it too.
 *
 * Android reads and writes the same format: tests/fixtures/imageFiles.json.
 */

export type ImageType = 'image/webp' | 'image/jpeg' | 'image/png';
export interface Picture {
  type: ImageType;
  bytes: Uint8Array;
}

const MAGIC = utf8ToBytes('NIM1');
const NONCE = 24;
const START = MAGIC.length + NONCE;
// The position is the stored number. Add at the end, never reorder.
const TYPES: ImageType[] = ['image/webp', 'image/jpeg', 'image/png'];

const boundTo = (id: string) => utf8ToBytes(`notes-image:v1:${id.toLowerCase()}`);

export const newImageKey = (): Uint8Array => randomBytes(32);

export function sealImage(picture: Picture, id: string, key: Uint8Array): Uint8Array {
  const type = TYPES.indexOf(picture.type);
  if (type < 0) throw new Error(`Cannot store ${picture.type}`);
  const plain = new Uint8Array(1 + picture.bytes.length);
  plain[0] = type;
  plain.set(picture.bytes, 1);
  const nonce = randomBytes(NONCE);
  const sealed = xchacha20poly1305(key, nonce, boundTo(id)).encrypt(plain);
  const file = new Uint8Array(START + sealed.length);
  file.set(MAGIC);
  file.set(nonce, MAGIC.length);
  file.set(sealed, START);
  return file;
}

/** Throws when the file is cut off, changed, for another image, or under another key. */
export function openImage(file: Uint8Array, id: string, key: Uint8Array): Picture {
  if (file.length <= START || MAGIC.some((byte, i) => file[i] !== byte)) throw new Error('Not an image file');
  const plain = xchacha20poly1305(key, file.subarray(MAGIC.length, START), boundTo(id)).decrypt(file.subarray(START));
  const type = TYPES[plain[0]];
  if (!type) throw new Error('An image type this version does not know');
  return { type, bytes: plain.subarray(1) };
}
