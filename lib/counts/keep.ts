/**
 * Opening the diary, and the only code that sends anything from it.
 *
 * Only release builds have an address (`eas.json`, `live`). Without one, as in
 * development and in every self-hosted copy, nothing here does anything and
 * nothing is asked.
 */
import { Platform } from 'react-native';
import Constants from 'expo-constants';

import { getCurrentUserId } from '@/lib/auth/currentUser';
import { getPowerSync, isPowerSyncReady } from '@/lib/powersync/db';
import { choose, due, firstOpening, markSent, messageFor, whatThisBuildDoes, type Diary, type Message } from './diary';
import { changeDiary, getDiary, loadDiary } from './store';

const { asks, sendsTo: ADDRESS } = whatThisBuildDoes(
  process.env.EXPO_PUBLIC_COUNTS_URL,
  process.env.EXPO_PUBLIC_TEST_BUILD
);
const GIVE_UP_MS = 15_000;

export const countsEnabled = asks;

let loading: Promise<void> | null = null;

/** Read the diary, or begin one. Safe to call on every opening. */
export function openDiary(): Promise<void> {
  if (!countsEnabled) return Promise.resolve();
  loading ??= loadDiary(async () => firstOpening(new Date(), await hadNotesAlready())).catch(() => {
    loading = null; // storage said no: ask again at the next opening
  });
  return loading;
}

/** Someone updating from a version without a diary. A new install opens in a
 *  note made this minute, so only an older note says so. */
async function hadNotesAlready(): Promise<boolean> {
  if (getCurrentUserId()) return true;
  if (!isPowerSyncReady()) return false;
  const row = await getPowerSync().getOptional<{ created_at: string }>(
    'SELECT created_at FROM notes ORDER BY created_at LIMIT 1'
  );
  return row ? Date.now() - Date.parse(row.created_at) > 60 * 60_000 : false;
}

/** The message as it would go right now. */
export async function currentMessage(from: Diary, now = new Date()): Promise<Message> {
  const row = isPowerSyncReady()
    ? await getPowerSync().get<{ n: number }>('SELECT count(*) AS n FROM notes WHERE is_trashed = 0')
    : { n: 0 };
  return messageFor(from, now, {
    on: Platform.OS === 'ios' || Platform.OS === 'android' ? Platform.OS : 'web',
    version: Constants.expoConfig?.version ?? '',
    sync: getCurrentUserId() !== null,
    notes: row.n,
  });
}

let sending = false;

/** This week's message, if it is time. Quiet on failure: the next opening tries again. */
export async function sendIfDue(): Promise<void> {
  const diary = getDiary();
  if (!ADDRESS || sending || !diary || !due(diary, new Date())) return;
  sending = true;
  const stop = new AbortController();
  const timer = setTimeout(() => stop.abort(), GIVE_UP_MS);
  try {
    const now = new Date();
    const message = await currentMessage(diary, now);
    // They may have said no while the notes were being counted.
    if (getDiary()?.choice !== 'yes') return;
    const answer = await fetch(ADDRESS, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(message),
      // Nothing that could tie this message to another one.
      credentials: 'omit',
      cache: 'no-store',
      referrerPolicy: 'no-referrer',
      signal: stop.signal,
    });
    // Exactly our server's reply: a hotel's sign-in page says 200 to anything.
    if (answer.status === 204) changeDiary((d) => (d.choice === 'yes' ? markSent(d, now, message) : d));
  } catch {
    // No connection, most likely.
  } finally {
    clearTimeout(timer);
    sending = false;
  }
}

export function answer(choice: 'yes' | 'no'): void {
  changeDiary((d) => choose(d, choice, new Date()));
  if (choice === 'yes') void sendIfDue();
}
