import type { ImageType } from './imageFile';

/** Only for fresh canvas output. WebKit adds an APP1 EXIF block even when
 * the original is gone. Keep the JPEG scan untouched and only critical PNG
 * chunks (plus transparency). Canvas WebP has no source metadata. */
export function stripMetadata(bytes: Uint8Array, type: ImageType): Uint8Array {
  if (type === 'image/webp') return bytes;
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const jpeg = type === 'image/jpeg';
  let read = jpeg ? 2 : 8;
  let write = read;
  while (read < bytes.length) {
    let end: number;
    let skip: boolean;
    if (jpeg) {
      const marker = bytes[read + 1];
      if (marker === 0xda || marker === 0xd9) break;
      end = read + 2 + view.getUint16(read + 2);
      skip = (marker >= 0xe0 && marker <= 0xef) || marker === 0xfe;
    } else {
      end = read + 12 + view.getUint32(read);
      skip = !!(bytes[read + 4] & 32) && view.getUint32(read + 4) !== 0x74524e53;
    }
    if (end > bytes.length) throw new Error('Incomplete image');
    if (!skip) {
      bytes.copyWithin(write, read, end);
      write += end - read;
    }
    read = end;
  }
  bytes.copyWithin(write, read);
  return bytes.subarray(0, write + bytes.length - read);
}
