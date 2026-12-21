/**
 * An undo history packed for the `undo_history` table (Stage 8 item 6), and
 * unpacked again.
 *
 * WHY NOT JSON AS IS: each step is the WHOLE note. A hundred steps of a 20 KB
 * note is 2 MB, for one note. But consecutive steps differ by a burst of
 * typing, so each one is stored as only what differs from its neighbour
 * towards the current version: how many characters it shares at the start,
 * how many at the end, and the middle that's its own. Unpacking walks outward
 * from the current version, which is stored whole.
 *
 * The timing fields (lastEditAt, boundaryPending) aren't kept: a reopened
 * note starts a fresh step anyway (resumeOrReset).
 *
 * Pure: no database. lib/notes/undoStore.ts reads and writes the table.
 */
import { createHistory, type Snapshot, type UndoHistory } from './undoHistory';

/** [shared at start, shared at end, own middle, selection start, selection end] */
type Delta = [number, number, string, number, number];

interface Packed {
  v: 1;
  current: { html: string; start: number; end: number };
  /** Oldest first, like UndoHistory.past; each against the next one in. */
  past: Delta[];
  /** Like UndoHistory.future: the LAST one is the next Redo. */
  future: Delta[];
}

/** A packed history larger than this loses its oldest steps until it fits. */
export const UNDO_PACKED_MAX = 400_000;

function delta(snap: Snapshot, neighbour: string): Delta {
  const a = snap.html;
  const max = Math.min(a.length, neighbour.length);
  let pre = 0;
  while (pre < max && a.charCodeAt(pre) === neighbour.charCodeAt(pre)) pre++;
  let suf = 0;
  while (
    suf < max - pre &&
    a.charCodeAt(a.length - 1 - suf) === neighbour.charCodeAt(neighbour.length - 1 - suf)
  ) {
    suf++;
  }
  return [pre, suf, a.slice(pre, a.length - suf), snap.start, snap.end];
}

function undelta(d: Delta, neighbour: string): Snapshot {
  const [pre, suf, mid, start, end] = d;
  return {
    html: neighbour.slice(0, pre) + mid + neighbour.slice(neighbour.length - suf),
    start,
    end,
  };
}

function packOnce(h: UndoHistory & { current: Snapshot }): string {
  const past: Delta[] = new Array(h.past.length);
  let next = h.current.html;
  for (let i = h.past.length - 1; i >= 0; i--) {
    past[i] = delta(h.past[i]!, next);
    next = h.past[i]!.html;
  }
  const future: Delta[] = new Array(h.future.length);
  next = h.current.html;
  for (let i = h.future.length - 1; i >= 0; i--) {
    future[i] = delta(h.future[i]!, next);
    next = h.future[i]!.html;
  }
  const packed: Packed = { v: 1, current: h.current, past, future };
  return JSON.stringify(packed);
}

/** Null when there's nothing worth keeping (no current version). */
export function packHistory(h: UndoHistory, maxLength = UNDO_PACKED_MAX): string | null {
  if (h.current === null) return null;
  let trimmed = { ...h, current: h.current };
  let text = packOnce(trimmed);
  // Too big: drop the oldest steps, a tenth at a time, until it fits.
  while (text.length > maxLength && trimmed.past.length > 0) {
    const drop = Math.max(1, Math.ceil(trimmed.past.length / 10));
    trimmed = { ...trimmed, past: trimmed.past.slice(drop) };
    text = packOnce(trimmed);
  }
  return text;
}

function isDelta(d: unknown): d is Delta {
  return (
    Array.isArray(d) &&
    d.length === 5 &&
    typeof d[0] === 'number' &&
    typeof d[1] === 'number' &&
    typeof d[2] === 'string' &&
    typeof d[3] === 'number' &&
    typeof d[4] === 'number'
  );
}

/** Undefined for anything that isn't a history this version packed. */
export function unpackHistory(text: string | null | undefined): UndoHistory | undefined {
  if (!text) return undefined;
  let packed: Packed;
  try {
    packed = JSON.parse(text) as Packed;
  } catch {
    return undefined;
  }
  if (
    packed?.v !== 1 ||
    typeof packed.current?.html !== 'string' ||
    !Array.isArray(packed.past) ||
    !Array.isArray(packed.future) ||
    !packed.past.every(isDelta) ||
    !packed.future.every(isDelta)
  ) {
    return undefined;
  }
  const current: Snapshot = {
    html: packed.current.html,
    start: Number(packed.current.start) || 0,
    end: Number(packed.current.end) || 0,
  };
  const past: Snapshot[] = new Array(packed.past.length);
  let next = current.html;
  for (let i = packed.past.length - 1; i >= 0; i--) {
    past[i] = undelta(packed.past[i]!, next);
    next = past[i]!.html;
  }
  const future: Snapshot[] = new Array(packed.future.length);
  next = current.html;
  for (let i = packed.future.length - 1; i >= 0; i--) {
    future[i] = undelta(packed.future[i]!, next);
    next = future[i]!.html;
  }
  return { ...createHistory(), past, future, current };
}
