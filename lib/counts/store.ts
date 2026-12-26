/**
 * The diary in memory and in storage. Sending is next door, in keep.ts; this
 * half knows nothing of notes or the network, so the database code can mark a
 * feature as used without going round in a circle.
 *
 * In secure storage and not the notes database: signing out empties that, and
 * the card would then ask someone who had already said no. The answer isn't
 * synced either, or the server would know who said yes.
 */
import { useSyncExternalStore } from 'react';

import * as SecureStore from '@/lib/crypto/secureStorage';
import { markUsed as mark, readDiary, type Diary, type Feature } from './diary';

const KEY = 'notes.counts.v1';

let diary: Diary | null = null;
let writing: Promise<unknown> = Promise.resolve();
const listeners = new Set<() => void>();

/** Null until it has been read. */
export const getDiary = () => diary;

export function useDiary(): Diary | null {
  return useSyncExternalStore(
    (listener) => {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
    getDiary,
    getDiary
  );
}

const tellScreens = () => {
  for (const listener of listeners) listener();
};

/** Written in order. Screens hear of it once it is stored, so a card that has
 *  gone is an answer that is kept. A write that fails is let go: a lost count
 *  is not worth a word to anyone. */
function save(next: Diary) {
  diary = next;
  writing = writing
    .then(() => SecureStore.setItemAsync(KEY, JSON.stringify(next)))
    .catch(() => {})
    .then(tellScreens);
}

/** The stored diary, or a new one. Throws when storage won't answer: a refusal
 *  must not be taken for "never asked". */
export async function loadDiary(begin: () => Promise<Diary>): Promise<void> {
  if (diary) return;
  const found = readDiary(await SecureStore.getItemAsync(KEY));
  if (!found) return save(await begin());
  diary = found;
  tellScreens();
}

/** Every change goes through here. Before it has been read there is nothing to change. */
export function changeDiary(change: (diary: Diary) => Diary): void {
  if (!diary) return;
  const next = change(diary);
  if (next !== diary) save(next);
}

/** Called wherever a feature runs. Does nothing unless someone said yes. */
export function markUsed(feature: Feature | null): void {
  if (feature) changeDiary((d) => mark(d, new Date(), feature));
}
