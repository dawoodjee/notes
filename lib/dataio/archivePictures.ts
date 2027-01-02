export type Stored = { id: string; width: number; height: number };
export async function loadPicture(_id: string): Promise<Blob | null> { return null; }
export async function restorePicture(_id: string, _bytes: Uint8Array, _type: string): Promise<Stored> {
  throw new Error('Images are unavailable');
}
export const supportsPictures = false;
