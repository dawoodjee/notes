/**
 * Undo / redo as a stack of whole-document snapshots (Stage 21 spike, route 2).
 *
 * WHY SNAPSHOTS, not the text view's own undo: the native editor rewrites its
 * text itself (the `- ` shortcut, Enter in a list, toolbar actions), and
 * UIKit's undo manager drops its history whenever that happens -- measured on
 * the simulator, it never undoes past the last such edit. Android's EditText
 * has no undo at all. A snapshot of the stored HTML cannot fall out of step
 * with the text, because restoring it replaces the text outright.
 *
 * WHAT ONE STEP IS: a burst of editing with no pause longer than `idleMs`, or
 * a single toolbar action. Undo goes back to the state before the burst.
 *
 * Pure: no React, no editor. RichEditor feeds it; tests pin it.
 */

export interface Snapshot {
  html: string;
  /** Selection, in the editor's plain-text offsets (what setSelection takes). */
  start: number;
  end: number;
}

export interface UndoHistory {
  past: Snapshot[];
  future: Snapshot[];
  /** The document as it is now. Null until the editor first reports it. */
  current: Snapshot | null;
  /** When the last recorded edit happened; a gap longer than idleMs starts a new step. */
  lastEditAt: number;
  /** Set by a toolbar action: the next edit is its own step whatever the timing. */
  boundaryPending: boolean;
  /** The caret before its last move, and when that move began (recordSelection). */
  caretBefore?: { start: number; end: number; movedAt: number };
}

export const UNDO_IDLE_MS = 1000;
export const UNDO_LIMIT = 100;
/** A caret move this close before an edit was made by that edit. */
export const SAME_KEY_MS = 100;

export function createHistory(): UndoHistory {
  return { past: [], future: [], current: null, lastEditAt: 0, boundaryPending: false };
}

/** The editor showed `html` without anyone editing (mount, a remote edit applied):
 *  that becomes the floor -- nothing before it can be undone to. */
export function resetTo(h: UndoHistory, html: string): UndoHistory {
  return { ...createHistory(), current: { html, start: 0, end: 0 } };
}

/**
 * The editor now shows a version nobody typed on this device: another
 * device's edit, or the note as it was opened. Stage 8 (Adam: "we can undo
 * past their edit if we can redo back their edit"): a version with different
 * words becomes a step of its own, so Undo goes back past it and Redo brings
 * it back. The same words in another spelling (the editor re-serialising what
 * it was handed) replace the current version without a step.
 *
 * `sameWords` is the caller's: whether `html` reads the same as the current
 * version (RichEditor's sameWords; tests pass a stub).
 */
export function takeVersion(h: UndoHistory, html: string, sameWords: boolean): UndoHistory {
  if (h.current === null) return { ...h, current: { html, start: 0, end: 0 } };
  if (html === h.current.html || sameWords) return adoptRendition(h, html);
  return {
    past: [...h.past, h.current].slice(-UNDO_LIMIT),
    // What was undone came before their edit: it can't be redone on top of it.
    future: [],
    current: { html, start: 0, end: 0 },
    lastEditAt: 0,
    boundaryPending: true,
  };
}

/**
 * Reopening a note -- in this session or after a relaunch. Its history is
 * picked back up; if another device changed the note while you were away,
 * that version becomes the newest step (takeVersion). `bodies` lists every
 * form the opening body can take (stored and migrated), since either may be
 * what the history last recorded; `bodies[0]` is the one the editor is handed.
 */
export function resumeOrReset(
  stored: UndoHistory | undefined,
  bodies: string[],
  sameWords: (a: string, b: string) => boolean = () => false
): UndoHistory {
  const opening = bodies[0] ?? '';
  if (!stored?.current) return resetTo(createHistory(), opening);
  // A fresh visit starts a fresh step, whatever the clock says.
  const fresh: UndoHistory = { ...stored, lastEditAt: 0, boundaryPending: true };
  if (bodies.includes(stored.current.html)) return fresh;
  const last = stored.current.html;
  return takeVersion(fresh, opening, bodies.some((b) => sameWords(b, last)));
}

/** Mark that the next edit is a separate step (a toolbar button was pressed). */
export function markBoundary(h: UndoHistory): UndoHistory {
  return { ...h, boundaryPending: true };
}

/** The person changed the document. */
export function recordEdit(h: UndoHistory, html: string, now: number): UndoHistory {
  if (h.current === null) {
    return { ...h, current: { html, start: 0, end: 0 }, lastEditAt: now };
  }
  if (html === h.current.html) return h;

  // lastEditAt is 0 after a reset or an undo, so the first edit always starts a step.
  // Adding or deleting a divider is one step, even in the middle of typing.
  const changedRule = (h.current.html.includes('<hr>') || html.includes('<hr>')) &&
    h.current.html.split('<hr>').length !== html.split('<hr>').length;
  const startsStep = changedRule || h.boundaryPending || now - h.lastEditAt > UNDO_IDLE_MS;
  // iPhone and iPad report the caret first and the text second, so by now the
  // caret already sits after the first letter typed. The step being left keeps
  // the caret from before that key.
  const moved = h.caretBefore;
  const leaving =
    moved && now - moved.movedAt <= SAME_KEY_MS
      ? { ...h.current, start: moved.start, end: moved.end }
      : h.current;
  const past = startsStep ? [...h.past, leaving].slice(-UNDO_LIMIT) : h.past;
  return {
    past,
    // Any new edit forks history: what was undone can no longer be redone.
    future: [],
    current: { html, start: h.current.start, end: h.current.end },
    lastEditAt: changedRule ? 0 : now,
    // A toolbar action is one step on its own, so the edit AFTER it starts
    // another -- clear the flag, and make the next edit see a fresh step.
    boundaryPending: false,
  };
}

/** The caret moved: remember where, so undoing back here puts it back. */
export function recordSelection(
  h: UndoHistory,
  start: number,
  end: number,
  now = 0
): UndoHistory {
  if (h.current === null) return h;
  // One key can report the caret more than once: keep the place before the first.
  const sameKey = h.caretBefore !== undefined && now - h.caretBefore.movedAt <= SAME_KEY_MS;
  return {
    ...h,
    current: { ...h.current, start, end },
    caretBefore: sameKey
      ? h.caretBefore
      : { start: h.current.start, end: h.current.end, movedAt: now },
  };
}

export function canUndo(h: UndoHistory): boolean {
  return h.past.length > 0;
}

export function canRedo(h: UndoHistory): boolean {
  return h.future.length > 0;
}

/** Step back. Returns the snapshot to apply, or null if there is nothing. */
export function undo(h: UndoHistory): { history: UndoHistory; apply: Snapshot } | null {
  if (h.past.length === 0 || h.current === null) return null;
  const apply = h.past[h.past.length - 1];
  return {
    apply,
    history: {
      past: h.past.slice(0, -1),
      future: [...h.future, h.current],
      current: apply,
      lastEditAt: 0,
      boundaryPending: true,
    },
  };
}

export function redo(h: UndoHistory): { history: UndoHistory; apply: Snapshot } | null {
  if (h.future.length === 0 || h.current === null) return null;
  const apply = h.future[h.future.length - 1];
  return {
    apply,
    history: {
      past: [...h.past, h.current],
      future: h.future.slice(0, -1),
      current: apply,
      lastEditAt: 0,
      boundaryPending: true,
    },
  };
}

/**
 * The editor re-emitted a restored snapshot in its own serialisation (it may
 * differ in whitespace or attribute order from what was stored). Adopt it as
 * the current version WITHOUT creating a step or clearing redo.
 */
export function adoptRendition(h: UndoHistory, html: string): UndoHistory {
  if (h.current === null) return h;
  return { ...h, current: { ...h.current, html } };
}

/** The command is its own step. A delayed title belongs to the current
 * rendition, so it cannot create a step or clear the redo stack. */
export function recordLinkChange(h: UndoHistory, html: string, now: number, kind: 'link' | 'preview') {
  return kind === 'preview'
    ? adoptRendition(h, html)
    : markBoundary(recordEdit(markBoundary(h), html, now));
}
