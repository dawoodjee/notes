/**
 * The device's own diary, and the one message a week made from it.
 *
 * There is no ID anywhere. An app usually gives each person one and records
 * what they do; here the DEVICE remembers, works out the few things we ask,
 * and says them in ranges. What it says once can't be tied to what it says next.
 *
 * The test for anything added here: if someone forced us to hand over
 * everything we hold, would it say anything about one person? And a new field
 * changes what people said yes to, so the privacy page, Settings and
 * tests/counts.test.ts change first.
 *
 * Pure: no phone code, and the time is passed in, so it is tested in plain Node.
 */

/** What can be reported as used. The server ignores any other word. */
export const FEATURES = [
  'search',
  'find',
  'folders',
  'pins',
  'checklists',
  'lists',
  'headings',
  'colours',
  'lock',
  'files',
] as const;
export type Feature = (typeof FEATURES)[number];

/** One week of use. Only ever exists after a yes. */
interface Week {
  week: string;
  /** The days it was opened. Only how many leaves the device, as a range. */
  days: string[];
  seconds: number;
  used: Feature[];
}

export interface Diary {
  v: 1;
  choice: 'unasked' | 'yes' | 'no';
  /** The Monday of the week the app was first opened. Absent when that isn't
   *  known, or no longer matters: those devices "joined later". */
  started?: string;
  /** The days the card was shown, this time round. Absent once answered. */
  card?: string[];
  /** The message of the starting week arrived, so this device is among those
   *  whose return is counted. Without it, it could only make "stayed" look better. */
  counted?: boolean;
  /** The Monday of the last week a message was sent in. */
  sent?: string;
  /** This week so far, and the last one before it with any use. */
  now?: Week;
  before?: Week;
  /** The last message, exactly as it went, for Settings to show. */
  last?: Message;
}

export interface Message {
  on: 'ios' | 'android' | 'web';
  version: string;
  sync: boolean;
  started: string;
  first_this_month: boolean;
  back_after_a_break: boolean;
  notes: string;
  last_week: { days: string; time: string; used: Feature[] } | null;
}

export interface Facts {
  on: Message['on'];
  version: string;
  sync: boolean;
  notes: number;
}

const DAY = 86_400_000;
const CARD_DAYS = 3;
const CARD_REST_DAYS = 30;
/** The weeks we ask about. Any other is "another week". */
const RETURNS = [1, 4, 8, 12];

const dayOf = (now: Date) => now.toISOString().slice(0, 10);
const daysBetween = (from: string, to: string) => Math.round((Date.parse(to) - Date.parse(from)) / DAY);
const weeksBetween = (from: string, to: string) => Math.round(daysBetween(from, to) / 7);

/** The Monday of that week, in UTC: a local date would hint at where someone lives. */
export function weekOf(now: Date): string {
  const sinceMonday = (now.getUTCDay() + 6) % 7;
  return dayOf(new Date(now.getTime() - sinceMonday * DAY));
}

// ─── The question ──────────────────────────────────────────────────────────

/** `alreadyHere`: this device had Notes before there was a diary. */
export function firstOpening(now: Date, alreadyHere: boolean): Diary {
  return { v: 1, choice: 'unasked', ...(alreadyHere ? {} : { started: weekOf(now) }), card: [] };
}

/** Three days, a month's rest, and again, until someone answers. */
export function cardFor(diary: Diary, now: Date, hasWritten: boolean): { show: boolean; diary: Diary } {
  if (diary.choice !== 'unasked' || !hasWritten) return { show: false, diary };
  const today = dayOf(now);
  const shown = diary.card ?? [];
  if (shown.includes(today)) return { show: true, diary };
  if (shown.length < CARD_DAYS) return { show: true, diary: { ...diary, card: [...shown, today] } };
  // abs: a clock that was once wrong must not rest the card for years.
  if (Math.abs(daysBetween(shown[0], today)) < CARD_REST_DAYS) return { show: false, diary };
  return { show: true, diary: { ...diary, card: [today] } };
}

/** The answer, from the card or Settings. A no erases everything but the no. */
export function choose(diary: Diary, choice: 'yes' | 'no', now: Date): Diary {
  if (choice === 'no') return { v: 1, choice };
  if (diary.choice === 'yes') return diary;
  // A yes in a later week comes from someone who had already stayed.
  const isNew = diary.started === weekOf(now);
  return opened({ v: 1, choice, ...(isNew ? { started: diary.started } : {}) }, now);
}

// ─── Keeping it, after a yes ───────────────────────────────────────────────

/** Turn the page when a new week has begun. */
function thisWeek(diary: Diary, now: Date): Diary & { now: Week } {
  const week = weekOf(now);
  if (diary.now?.week === week) return diary as Diary & { now: Week };
  const before = diary.now ?? diary.before;
  return { ...diary, ...(before ? { before } : {}), now: { week, days: [], seconds: 0, used: [] } };
}

export function opened(diary: Diary, now: Date): Diary {
  if (diary.choice !== 'yes') return diary;
  const next = thisWeek(diary, now);
  const today = dayOf(now);
  if (next.now.days.includes(today)) return next;
  return { ...next, now: { ...next.now, days: [...next.now.days, today] } };
}

export function addTime(diary: Diary, now: Date, seconds: number): Diary {
  if (diary.choice !== 'yes' || seconds <= 0) return diary;
  const next = opened(diary, now) as Diary & { now: Week };
  return { ...next, now: { ...next.now, seconds: next.now.seconds + seconds } };
}

export function markUsed(diary: Diary, now: Date, feature: Feature): Diary {
  if (diary.choice !== 'yes' || !FEATURES.includes(feature)) return diary;
  const next = thisWeek(diary, now);
  if (next.now.used.includes(feature)) return next;
  return { ...next, now: { ...next.now, used: [...next.now.used, feature] } };
}

/** How much of the time since the last look counts. Never more than a look and
 *  a half: a device that slept in between was not being used. */
export function secondsToCount(lastLook: number, now: number, inUse: boolean): number {
  if (!inUse) return 0;
  return Math.min(90, Math.max(0, Math.round((now - lastLook) / 1000)));
}

// ─── The message ───────────────────────────────────────────────────────────

/** Test builds show the card and the settings, so they can be checked, but their
 *  counts would be made up, so nothing leaves the device. */
export function whatThisBuildDoes(address: string | undefined, testBuild: string | undefined) {
  return { asks: Boolean(address), sendsTo: (!testBuild && address) || null };
}

export function due(diary: Diary, now: Date): boolean {
  if (diary.choice !== 'yes') return false;
  if (!diary.sent) return true;
  const weeks = weeksBetween(diary.sent, weekOf(now));
  // Far in the "future" means the clock was wrong then, not now.
  return weeks > 0 || weeks < -4;
}

export function messageFor(diary: Diary, now: Date, facts: Facts): Message {
  const week = weekOf(now);
  const { before } = diary;
  return {
    on: facts.on,
    version: facts.version,
    sync: facts.sync,
    started: startedLabel(diary, week),
    // By the month its Monday is in, because the server files it under that day.
    first_this_month: diary.sent?.slice(0, 7) !== week.slice(0, 7),
    back_after_a_break: before ? weeksBetween(before.week, week) > 4 : false,
    notes: range(facts.notes, [[1, '0'], [5, '1-4'], [20, '5-19'], [100, '20-99']], '100+'),
    last_week: before
      ? {
          days: range(before.days.length, [[2, '1'], [4, '2-3'], [6, '4-5']], '6-7'),
          time: range(
            before.seconds / 60,
            [[5, 'under 5 min'], [30, '5-30 min'], [120, '30-120 min']],
            'over 2 hours'
          ),
          used: FEATURES.filter((f) => before.used.includes(f)),
        }
      : null,
  };
}

/** It arrived. The week it told about has served its purpose. */
export function markSent(diary: Diary, now: Date, message: Message): Diary {
  const week = weekOf(now);
  const { before: _told, ...rest } = diary;
  return { ...rest, sent: week, last: message, ...(diary.started === week ? { counted: true } : {}) };
}

function startedLabel(diary: Diary, week: string): string {
  if (!diary.started) return 'joined later';
  if (diary.started === week) return 'this week';
  if (!diary.counted) return 'joined later';
  const weeks = weeksBetween(diary.started, week);
  if (!RETURNS.includes(weeks)) return 'another week';
  return weeks === 1 ? '1 week ago' : `${weeks} weeks ago`;
}

function range(value: number, steps: [below: number, name: string][], rest: string): string {
  return steps.find(([below]) => value < below)?.[1] ?? rest;
}

// ─── For their own eyes ────────────────────────────────────────────────────

/** This week, exactly, for Settings to show on this device. Never sent. */
export function thisWeekHere(diary: Diary, now: Date): { days: string; time: string; used: string } | null {
  if (diary.choice !== 'yes') return null;
  const week = diary.now?.week === weekOf(now) ? diary.now : null;
  const used = FEATURES.filter((f) => week?.used.includes(f)).join(', ');
  return {
    days: `${week?.days.length ?? 0} of 7`,
    time: inWords(week?.seconds ?? 0),
    used: used ? used[0].toUpperCase() + used.slice(1) : 'Nothing yet',
  };
}

function inWords(seconds: number): string {
  const minutes = Math.floor(seconds / 60);
  if (minutes < 1) return 'Under a minute';
  const hours = Math.floor(minutes / 60);
  return [hours && `${hours} h`, minutes % 60 && `${minutes % 60} min`].filter(Boolean).join(' ');
}

// ─── Stored as text ────────────────────────────────────────────────────────

export function readDiary(text: string | null): Diary | null {
  try {
    const found = JSON.parse(text ?? 'null');
    const ok = found?.v === 1 && ['unasked', 'yes', 'no'].includes(found.choice);
    return ok ? (found as Diary) : null;
  } catch {
    return null;
  }
}
