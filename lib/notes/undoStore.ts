/**
 * Where each note's undo history lives between visits.
 *
 * Two layers. A MODULE-LEVEL Map holds it while the app runs: the editor
 * component is keyed by note id, so React discards its memory every time you
 * open a different note, and a module's variables outlive that. Behind it, the
 * device's database (`undo_history`, Stage 8 item 6) keeps it across launches,
 * because phones end apps in the background and memory-only history was
 * usually gone by the time you wanted it (Decisions Log, Stage 8).
 *
 * Writes to the database wait for a pause (SAVE_DELAY_MS) and are flushed at
 * once when the app goes to the background, which is when it may be ended.
 *
 * The database side is a `UndoBackend` set by the app (lib/notes/undoTable.ts,
 * which also does the background flush) so this file, and its tests, never
 * touch a database or React Native. Phones and the iPad
 * only: web keeps its editor's own history and never calls in here.
 *
 * Capped by recency: 50 notes, the least recently used note's history goes.
 */
import { logIssue } from '@/lib/errors/issueLog';

import type { UndoHistory } from './undoHistory';
import { packHistory, unpackHistory } from './undoPersist';

export const UNDO_STORE_LIMIT = 50;
export const SAVE_DELAY_MS = 1500;

export interface UndoBackend {
  load(noteId: string): Promise<string | null>;
  /** Write one note's packed history and keep only the `keep` most recent. */
  save(noteId: string, packed: string, usedAt: string, keep: number): Promise<void>;
  remove(noteId: string): Promise<void>;
}

const store = new Map<string, UndoHistory>();
const pending = new Map<string, ReturnType<typeof setTimeout>>();
let backend: UndoBackend | null = null;
/** Bumped by clearUndoStore: a save that started before it must not land after. */
let generation = 0;

export function setUndoBackend(next: UndoBackend | null): void {
  backend = next;
}

export function getStoredHistory(noteId: string): UndoHistory | undefined {
  return store.get(noteId);
}

/** The history kept on the device for a note not opened since launch. */
export async function loadSavedHistory(noteId: string): Promise<UndoHistory | undefined> {
  if (!backend) return undefined;
  try {
    return unpackHistory(await backend.load(noteId));
  } catch (err) {
    logIssue('app:undo-load', "Couldn't read a note's undo history", err);
    return undefined;
  }
}

export function storeHistory(noteId: string, history: UndoHistory): void {
  // Delete-then-set moves the note to the newest position in insertion order.
  store.delete(noteId);
  store.set(noteId, history);
  while (store.size > UNDO_STORE_LIMIT) {
    store.delete(store.keys().next().value as string);
  }
  // Nothing to undo or redo: nothing worth a row. Opening a note just to
  // read it must not push a real history out of the 50 kept.
  if (!backend || (history.past.length === 0 && history.future.length === 0)) return;
  const timer = pending.get(noteId);
  if (timer) clearTimeout(timer);
  pending.set(
    noteId,
    setTimeout(() => {
      pending.delete(noteId);
      void save(noteId);
    }, SAVE_DELAY_MS)
  );
}

async function save(noteId: string): Promise<void> {
  const history = store.get(noteId);
  const target = backend;
  if (!history || !target) return;
  const packed = packHistory(history);
  if (packed === null) return;
  const startedIn = generation;
  try {
    await target.save(noteId, packed, new Date().toISOString(), UNDO_STORE_LIMIT);
    // Signed out (or reset) while that write was in flight: take it back out.
    if (startedIn !== generation) await target.remove(noteId);
  } catch (err) {
    // History is a convenience: losing it must never get in the way of the note.
    logIssue('app:undo-save', "Couldn't keep a note's undo history", err);
  }
}

/** Write every waiting history now (the app is going to the background). */
export async function flushUndoSaves(): Promise<void> {
  const ids = [...pending.keys()];
  for (const id of ids) {
    clearTimeout(pending.get(id)!);
    pending.delete(id);
  }
  await Promise.all(ids.map(save));
}

/**
 * Forget every history in memory and drop any write still waiting. Sign-out
 * and Reset local data call this BEFORE clearing the database, so a waiting
 * write can't put a history back afterwards. The table itself goes with the
 * rest of the device's data.
 */
export function clearUndoStore(): void {
  generation++;
  for (const timer of pending.values()) clearTimeout(timer);
  pending.clear();
  store.clear();
}
