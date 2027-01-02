import { base64ToBytes, bytesToBase64 } from '../crypto/base64';
import { picturesModule } from '../images/files';
import { keyOf, writer } from '../images/pictures';
import { MAX_INPUT } from '../images/imageSize';
import { imageText } from '../images/strings';

export type Stored = { id: string; width: number; height: number };
export const supportsPictures = !!picturesModule;

// React Native's Blob does not support constructing from a typed array.
export async function loadPicture(id: string) {
  const key = await keyOf(id);
  const data = key && await picturesModule.read(id, key);
  return data ? { type: data.type as string, arrayBuffer: async () => base64ToBytes(data.encoded).buffer as ArrayBuffer } : null;
}

// Keep the existing base64 codec, without a chain of millions of small strings.
function encode(bytes: Uint8Array) {
  const parts = [];
  for (let i = 0; i < bytes.length; i += 12288) parts.push(bytesToBase64(bytes.subarray(i, i + 12288)));
  return parts.join('');
}

export async function restorePicture(id: string, bytes: Uint8Array, _type: string): Promise<Stored> {
  if (!bytes.length || bytes.length > MAX_INPUT) throw new Error(imageText.unsupportedDevice);
  const store = writer();
  const key = await keyOf(id).catch(() => null);
  const result = await picturesModule.prepare(encode(bytes), id, key ?? '');
  if (result.same) return { id, width: result.width, height: result.height };
  return store(result);
}
