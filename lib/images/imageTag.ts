/**
 * How a note holds an image: an ordinary <img> whose address is the image's id.
 * The picture itself is a separate file, so text sync stays as light as before.
 */

const SCHEME = 'notes-image:';
const UUID = '[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}';
const TAG = new RegExp(`<img\\b[^>]*?\\ssrc\\s*=\\s*(["'])${SCHEME}(${UUID})\\1`, 'gi');
const ADDRESS = new RegExp(`^${SCHEME}(${UUID})$`, 'i');

const escape = (text: string) =>
  text.replace(/&/g, '&amp;').replace(/"/g, '&quot;').replace(/</g, '&lt;').replace(/>/g, '&gt;');

export function imageTag(image: { id: string; alt: string; width: number; height: number }): string {
  return `<img src="${SCHEME}${image.id}" alt="${escape(image.alt)}" width="${image.width}" height="${image.height}"/>`;
}

/** The id in an image's address, or null when the picture is from somewhere else. */
export const imageIdOf = (src: string): string | null => ADDRESS.exec(src.trim())?.[1].toLowerCase() ?? null;

/** Every image a note shows, each once. */
export const imageIdsIn = (html: string): string[] => [
  ...new Set([...html.matchAll(TAG)].map((match) => match[2].toLowerCase())),
];
