import { isStorageFull } from './storageFull';

/**
 * One short line saying that something the person just did did NOT happen.
 *
 * The issue log keeps the details; this is for the moment itself, because a
 * delete that quietly fails looks like a broken app. One at a time, gone after
 * a few seconds, never a pop-up. Drawn by components/NoticeLine.tsx.
 */
const SHOWN_MS = 6_000;

export interface Notice {
  /** New each time, so the same failure twice is announced twice. */
  id: number;
  text: string;
}

let current: Notice | null = null;
let nextId = 1;
let timer: ReturnType<typeof setTimeout> | undefined;
const listeners = new Set<() => void>();

function set(notice: Notice | null) {
  current = notice;
  clearTimeout(timer);
  if (notice) timer = setTimeout(dismissNotice, SHOWN_MS);
  listeners.forEach((tell) => tell());
}

export function didNotHappen(text: string, err?: unknown): void {
  set({ id: nextId++, text: isStorageFull(err) ? `${text} Your storage is full.` : text });
}

export function dismissNotice(): void {
  if (current) set(null);
}

export const currentNotice = (): Notice | null => current;

export function subscribeNotice(listener: () => void): () => void {
  listeners.add(listener);
  return () => void listeners.delete(listener);
}
