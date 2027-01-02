import { addPicture, picture } from '../images/pictures.web';

export const supportsPictures = true;
export async function loadPicture(id: string) {
  return (await picture(id))?.blob ?? null;
}

// A filename alone must never attach one of the user's pictures to an
// untrusted note. Reuse only after checking every byte of the supplied file.
export async function restorePicture(id: string, bytes: Uint8Array, type: string) {
  const existing = await loadPicture(id).catch(() => null);
  if (existing?.size === bytes.length) {
    const here = new Uint8Array(await existing.arrayBuffer());
    if (here.every((b, i) => b === bytes[i])) {
      const bitmap = await createImageBitmap(existing);
      const { width, height } = bitmap;
      bitmap.close();
      return { id, width, height };
    }
  }
  return addPicture(new Blob([bytes.slice()], { type }));
}
