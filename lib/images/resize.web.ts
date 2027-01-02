import { stripMetadata } from './metadata';
import { excessive, tooManyPixels } from './checks';
import { fitInside, JPEG_QUALITY, keepPng, MAX_FILE, MAX_INPUT, WEBP_QUALITY } from './imageSize';
import type { ImageType } from './imageFile';

export async function resize(file: Blob) {
  if (!file.size || file.size > MAX_INPUT ||
      tooManyPixels(new Uint8Array(await file.slice(0, 512 * 1024).arrayBuffer())))
    throw new Error('Invalid image size');

  // ImageBitmap takes the first animation frame. Re-encoding the oriented
  // pixels through canvas discards the source EXIF, including coordinates.
  const source = await createImageBitmap(file, { imageOrientation: 'from-image' });
  const canvas = document.createElement('canvas');
  try {
    if (excessive(source.width, source.height)) throw new Error('Too many pixels');
    const ctx = canvas.getContext('2d')!;
    const encode = (type: ImageType, quality?: number) => new Promise<Blob>((resolve, reject) =>
      canvas.toBlob(blob => blob ? resolve(blob) : reject(new Error('Encoding failed')), type, quality));
    let size = fitInside(source.width, source.height);
    while (true) {
      const { width, height } = size;
      canvas.width = width;
      canvas.height = height;
      ctx.drawImage(source, 0, 0, width, height);
      let result = await encode('image/webp', WEBP_QUALITY);
      const fallback = result.type !== 'image/webp';
      if (fallback || file.type === 'image/png') {
        const png = result.type === 'image/png' ? result : await encode('image/png');
        if (fallback) result = await encode('image/jpeg', JPEG_QUALITY);
        const seeThrough = fallback && ctx.getImageData(0, 0, width, height).data.some((v, i) => i % 4 === 3 && v < 255);
        if (keepPng({ png: png.size, other: result.size, otherType: result.type, seeThrough })) result = png;
      }
      if (result.size + 45 <= MAX_FILE) {
        const type = result.type as ImageType;
        return { width, height, type, bytes: stripMetadata(new Uint8Array(await result.arrayBuffer()), type) };
      }
      size = fitInside(width, height, Math.floor(Math.max(width, height) * 0.8));
    }
  } finally {
    source.close();
    canvas.width = canvas.height = 0;
  }
}
