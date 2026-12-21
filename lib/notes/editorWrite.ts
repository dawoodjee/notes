/**
 * What the open editor should write when it saves -- the editor-side half of
 * the merge-ancestor fix (Decisions Log, 2026-12-04, merge ancestor fix).
 *
 * THE PROBLEM: while you type, RichEditor holds an incoming remote edit back
 * (so your sentence is not reset under you). PowerSync has already put that
 * edit into the database row. Your next save is your OLD text plus your typing
 * -- and writing it straight over the row erases the other device's edit,
 * silently. Measured: an iPhone upload of "...xx" over a server "...xx ww".
 *
 * THE FIX: a small three-way merge at save time.
 *   base   = the version the editor is showing (what your typing is layered on)
 *   mine   = the editor's text now
 *   theirs = the database row now
 * When the row is still the version the editor knows, there is nothing to
 * merge and the editor's text is written as-is -- today's path, almost every
 * save. Only when the row moved underneath does the merge run.
 *
 * `known.base` is in the EDITOR's own serialisation (its rendition of the
 * version), so base -> mine contains only the person's typing, not the
 * formatting differences between platforms. Pure; tests pin it.
 *
 * `lastWritten` is the second guard, and it does not depend on `known`. The
 * row being exactly what this editor last wrote means no other device has
 * touched it since: there is nothing to merge, whatever `known` says. Without
 * it, a `known` that went back in time merged the editor's own save into
 * itself -- every word typed since that older version went in twice (iOS sim,
 * 2026-12-21: "Spacing testSpacing test", reported as a clean 'merged').
 */
import { mergeBody } from '../powersync/mergeBody';

export interface KnownVersion {
  /** The stored body the editor last loaded or wrote, exactly as stored. */
  raw: string;
  /** The same version as the editor writes it. */
  base: string;
}

export interface EditorWrite {
  body: string;
  /**
   * 'plain'   -- the row is the version the editor knows; write the editor's text.
   * 'merged'  -- the row moved under the editor; both sides' edits kept.
   * 'partial' -- the row moved and some of the person's edit could not be
   *              placed; the row's text stands for that part. Reported.
   * 'overwrote' -- merging would have produced broken HTML; the editor's
   *              version replaced the row's. Reported.
   */
  outcome: 'plain' | 'merged' | 'partial' | 'overwrote';
}

export function resolveEditorWrite(input: {
  /** The note's body in the database right now (plaintext). Null if new. */
  row: string | null;
  /** The editor's text. */
  html: string;
  /** What the editor's text was built on. Missing for non-editor writers. */
  known?: KnownVersion;
  /** The body this editor last wrote for the note, if any. */
  lastWritten?: string;
}): EditorWrite {
  const { row, html, known, lastWritten } = input;
  if (
    !known ||
    row === null ||
    row === html ||
    row === lastWritten ||
    row === known.raw ||
    row === known.base
  ) {
    return { body: html, outcome: 'plain' };
  }
  const result = mergeBody(known.base, html, row);
  return {
    body: result.body,
    outcome:
      result.outcome === 'partial' || result.outcome === 'overwrote' ? result.outcome : 'merged',
  };
}
