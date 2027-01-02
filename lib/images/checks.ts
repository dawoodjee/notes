import { imageIdsIn } from './imageTag';

export function usedImages(complete: boolean, notes: { body: string; decryptFailed?: boolean }[]) {
  if (!complete || notes.some(n => n.decryptFailed)) return null;
  return new Set(notes.flatMap(n => imageIdsIn(n.body)));
}

export const excessive = (w: number, h: number) => w * h > 80_000_000;

// A bounded header read catches decompression bombs before allocating pixels.
// Unknown and incomplete headers still have to pass the browser's decoder.
export function tooManyPixels(bytes: Uint8Array) {
  const d = new DataView(bytes.buffer, bytes.byteOffset, bytes.length);
  if (bytes.length < 4) return false;
  if (d.getUint32(0) === 0x89504e47 && bytes.length >= 24)
    return excessive(d.getUint32(16), d.getUint32(20));
  if (d.getUint32(0) === 0x47494638 && bytes.length >= 10)
    return excessive(d.getUint16(6, true), d.getUint16(8, true));
  if (bytes.length >= 30 && d.getUint32(8) === 0x57454250 && d.getUint32(12) === 0x56503858)
    return excessive(1 + (d.getUint32(24, true) & 0xffffff), 1 + (d.getUint32(26, true) >>> 8));
  if (d.getUint16(0) === 0xffd8) {
    for (let i = 2; i + 8 < bytes.length && bytes[i] === 255;) {
      const marker = bytes[i + 1];
      if (marker === 255) { i++; continue; }
      if (marker === 218) break;
      if (marker >= 192 && marker <= 207 && ![196, 200, 204].includes(marker))
        return excessive(d.getUint16(i + 5), d.getUint16(i + 7));
      i += 2 + d.getUint16(i + 2);
    }
  }
  return false;
}
