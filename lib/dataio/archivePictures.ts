import { picturesModule } from '../images/files';
import { encode, picture, writer } from '../images/pictures';
import { MAX_INPUT } from '../images/imageSize';
import { imageText } from '../images/strings';

export type Stored = { id: string; width: number; height: number };
export const supportsPictures = !!picturesModule;

// React Native's Blob does not support constructing from a typed array.
export async function loadPicture(id: string) {
  const data = await picture(id);
  return data && { type: data.type, arrayBuffer: async () => data.bytes.slice().buffer };
}

export async function restorePicture(id: string, bytes: Uint8Array, _type: string): Promise<Stored> {
  if (!bytes.length || bytes.length > MAX_INPUT) throw new Error(imageText.unsupportedDevice);
  const store = writer();
  const existing = await picture(id).catch(() => null);
  const reuse = existing?.bytes.length === bytes.length && existing.bytes.every((b, i) => b === bytes[i]);
  const result = await picturesModule.prepare(encode(bytes), !!reuse);
  if (reuse) return { id, width: result.width, height: result.height };
  return store(result);
}
