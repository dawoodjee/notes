/**
 * Typing on its way to the database, kept until it has really arrived.
 *
 * WHY. A save that failed used to be logged and dropped: the note looked saved,
 * and if you stopped typing there, those words were gone (Iteration 5, Stage 2).
 * Now a failed save goes back in the queue and is tried again, with growing
 * gaps and on the next keystroke, until it works.
 *
 * It also owns which stored version each note's text is built on, because a
 * failed save has to give that back as well: a retry merging from the wrong
 * base would delete words (Decisions Log, 2026-12-04, merge ancestor fix).
 *
 * In memory only, by choice: storage is the thing that is failing. Pure, with
 * the save and the timers handed in. The app's one queue is noteSaves.ts.
 */
import type { KnownVersion } from './editorWrite';
import { isStorageFull } from '../errors/storageFull';

/** A pause this long in the typing starts a save. */
const PAUSE_MS = 300;
/** The gaps between tries after a failure. The last one repeats. */
const RETRY_MS = [1_000, 2_000, 4_000, 8_000, 15_000];
/** Failing for this long is worth telling the person. Less is a hiccup. */
const LATE_MS = 4_000;

export interface Unsaved {
  html: string;
  /** Failing long enough to say so. */
  late: boolean;
  /** Because there is no room left, which only the person can fix. */
  full: boolean;
}

interface Timers<T> {
  set(run: () => void, ms: number): T;
  clear(id: T): void;
}

interface Write {
  html: string;
  known: KnownVersion | undefined;
}

export type SaveQueue = ReturnType<typeof createSaveQueue>;

const realTimers: Timers<any> = {
  set: (run, ms) => setTimeout(run, ms),
  clear: (id) => clearTimeout(id),
};

export function createSaveQueue({
  save,
  timers = realTimers,
}: {
  /** Write one note. Failing, by throwing or rejecting, means nothing was written. */
  save: (id: string, html: string, known?: KnownVersion, lastWritten?: string) => Promise<unknown>;
  timers?: Timers<any>;
}) {
  const waiting = new Map<string, Write>();
  let writing: { id: string; write: Write } | null = null;
  /** The stored version each note's text is built on. */
  const known = new Map<string, KnownVersion>();
  /** What this queue last wrote for each note. See lib/notes/editorWrite.ts. */
  const lastWritten = new Map<string, string>();

  let failing: ReadonlyMap<string, Unsaved> = new Map();
  const lateTimers = new Map<string, unknown>();
  const listeners = new Set<() => void>();

  let pause: unknown = null;
  let retry: unknown = null;
  let failedRounds = 0;
  let running: Promise<void> = Promise.resolve();
  /** Moves on clear(), so a save already under way can't put anything back. */
  let era = 0;

  const stop = (timer: unknown) => {
    if (timer !== null && timer !== undefined) timers.clear(timer);
  };

  /** A new Map each time: React compares by identity. */
  function setFailing(id: string, value: Unsaved | null) {
    const next = new Map(failing);
    if (value) next.set(id, value);
    else if (!next.delete(id)) return;
    failing = next;
    listeners.forEach((tell) => tell());
  }

  function markFailed(id: string, err: unknown) {
    const html = waiting.get(id)!.html;
    setFailing(id, { html, late: failing.get(id)?.late ?? false, full: isStorageFull(err) });
    if (lateTimers.has(id)) return;
    lateTimers.set(
      id,
      timers.set(() => {
        const now = failing.get(id);
        if (now) setFailing(id, { ...now, late: true });
      }, LATE_MS)
    );
  }

  function markSaved(id: string) {
    stop(lateTimers.get(id));
    lateTimers.delete(id);
    setFailing(id, null);
  }

  async function saveOne(id: string, write: Write) {
    const startedIn = era;
    waiting.delete(id);
    writing = { id, write };
    // Advanced BEFORE the write is awaited: a keystroke while it is in flight
    // must already count it as its base, or the next merge would replay this
    // write's typing. Skipped if a newer version was shown since.
    const advanced: KnownVersion = { raw: write.html, base: write.html };
    const stillCurrent = known.get(id) === write.known;
    if (stillCurrent) known.set(id, advanced);
    const wroteBefore = lastWritten.get(id);
    lastWritten.set(id, write.html);
    try {
      await save(id, write.html, write.known, wroteBefore);
      if (era === startedIn && !waiting.has(id)) markSaved(id);
    } catch (err) {
      if (era !== startedIn) return;
      // Nothing was written, so everything still builds on the old version --
      // including words typed while this was in flight.
      if (known.get(id) === advanced) {
        if (write.known) known.set(id, write.known);
        else known.delete(id);
      }
      if (wroteBefore === undefined) lastWritten.delete(id);
      else lastWritten.set(id, wroteBefore);
      const newer = waiting.get(id);
      if (!newer) waiting.set(id, write);
      else if (newer.known === advanced) newer.known = write.known;
      markFailed(id, err);
    } finally {
      writing = null;
    }
  }

  /** One try at everything waiting. A note that fails doesn't stop the rest. */
  async function round() {
    stop(retry);
    retry = null;
    for (const id of [...waiting.keys()]) {
      const write = waiting.get(id);
      if (write) await saveOne(id, write);
    }
    if (failing.size === 0) {
      failedRounds = 0;
      return;
    }
    stop(retry);
    retry = timers.set(() => void flush(), RETRY_MS[Math.min(failedRounds, RETRY_MS.length - 1)]);
    failedRounds++;
  }

  /**
   * Try to save everything now. Resolves once it has been TRIED, never rejects:
   * ask holds() whether a note made it.
   */
  function flush(): Promise<void> {
    stop(pause);
    pause = null;
    running = running.then(round);
    return running;
  }

  return {
    /** The person typed: save this after a pause. */
    put(id: string, html: string) {
      waiting.set(id, { html, known: known.get(id) });
      stop(pause);
      pause = timers.set(() => void flush(), PAUSE_MS);
    },

    flush,

    /** The editor is now showing this stored version (RichEditor). */
    adopted(id: string, version: { raw: string; rendition: string }) {
      // Showing words that are still only here is not showing a stored version.
      if (failing.has(id) && version.raw === unsaved(id)) return;
      known.set(id, { raw: version.raw, base: version.rendition });
    },

    /** Does this note have words that aren't in the database yet? */
    holds: (id: string) => unsaved(id) !== undefined,
    unsaved,

    /** The notes whose last save failed. The same Map until something changes. */
    failing: () => failing,
    subscribe(listener: () => void) {
      listeners.add(listener);
      return () => void listeners.delete(listener);
    },

    /** Forget everything: the notes themselves are gone from this device. */
    clear() {
      era++;
      for (const timer of [pause, retry, ...lateTimers.values()]) stop(timer);
      pause = retry = null;
      lateTimers.clear();
      waiting.clear();
      known.clear();
      lastWritten.clear();
      failedRounds = 0;
      if (failing.size === 0) return;
      failing = new Map();
      listeners.forEach((tell) => tell());
    },
  };

  function unsaved(id: string): string | undefined {
    return waiting.get(id)?.html ?? (writing?.id === id ? writing.write.html : undefined);
  }
}

export interface Shown {
  id: string;
  body: string;
  rev: string | null | undefined;
  /** The stored body when `body` was chosen. */
  stored: string;
}

/**
 * What to hand the open editor. Normally the stored note. With unsaved words:
 *
 * - opening it shows the words, not the older text in the database;
 * - an edit from another device waits, because showing it would replace the
 *   words on screen. The next save that works merges the two;
 * - after that save, the old stored text is still what we have for a moment,
 *   until the list is read again. It must not flash up.
 */
export function shownBody(
  previous: Shown | null,
  note: { id: string; body: string; bodyRev?: string | null },
  unsaved: string | undefined
): Shown {
  const fresh: Shown = { id: note.id, body: note.body, rev: note.bodyRev, stored: note.body };
  if (previous?.id !== note.id) {
    return unsaved === undefined ? fresh : { ...fresh, body: unsaved, rev: null };
  }
  if (previous.body === note.body) return fresh;
  if (unsaved !== undefined) return { ...previous, stored: note.body };
  return note.body === previous.stored ? previous : fresh;
}
