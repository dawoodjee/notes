import type { EditorChromeKind } from '../layout/editorChrome';

/**
 * Text sizes, per kind of window. Measured against Apple Notes: a note's body
 * and its title in the list are always within a point of each other, and the
 * Mac runs about three points smaller than the phone. Lines go the other way:
 * tight on the Mac (17 for its 13), open on iPhone and iPad (26 for 17).
 *
 * `desktop` is the web app in a wide window. Nothing is under 12.
 */
export interface TypeScale {
  /** In the note. */
  title: number;
  heading: number;
  subheading: number;
  body: number;
  bodyLineHeight: number;
  /** In the lists. */
  listTitle: number;
  listMeta: number;
  /** "Previous 30 Days". */
  groupHeader: number;
  folderRow: number;
  /** The pane's own name, at the top of it. */
  paneTitle: number;
  paneCount: number;
}

export const MIN_TEXT = 12;

export const TYPE_SCALE: Record<EditorChromeKind, TypeScale> = {
  desktop: {
    title: 22, heading: 18, subheading: 16, body: 14, bodyLineHeight: 18,
    listTitle: 13, listMeta: 12, groupHeader: 15, folderRow: 14,
    paneTitle: 14, paneCount: 12,
  },
  pad: {
    title: 24, heading: 20, subheading: 18, body: 16, bodyLineHeight: 24,
    listTitle: 15, listMeta: 13, groupHeader: 17, folderRow: 16,
    paneTitle: 17, paneCount: 12,
  },
  phone: {
    title: 28, heading: 22, subheading: 18, body: 17, bodyLineHeight: 26,
    listTitle: 16, listMeta: 13, groupHeader: 20, folderRow: 17,
    paneTitle: 30, paneCount: 20,
  },
};

/** The whole scale times the reader's own text-size setting (web only: native
 *  text scales itself). */
export function scaled(scale: TypeScale, factor: number): TypeScale {
  if (factor === 1) return scale;
  return Object.fromEntries(
    Object.entries(scale).map(([k, v]) => [k, Math.round(v * factor * 10) / 10])
  ) as unknown as TypeScale;
}
