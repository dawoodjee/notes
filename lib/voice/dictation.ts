import { logIssue } from '@/lib/errors/issueLog';
import { hear, nothingHeard } from './heard';
import { insertSpoken, type Place, type Spoken } from './insertSpoken';
import { NotAllowed, type Listening } from './ears';
import { recogniser } from './recogniser';
import { tidy } from './tidy';

/**
 * One dictation, from the tap on the microphone to ✓ or ✕.
 *
 * Every time the recogniser says something, the note is built again from how
 * it was at the start plus everything said. So a changed guess, "scratch that"
 * and ✕ are all the same simple thing: a fresh build, never a repair.
 */
export type Phase = 'off' | 'starting' | 'download' | 'listening' | 'finishing' | 'blocked' | 'failed';

/** What the editor does for a dictation. */
export interface Page {
  place(): Promise<Place | null>;
  /** Draw it, not an edit yet. Call `drawn` when the editor has. */
  show(spoken: Spoken): void;
  /** The end: one edit, one Undo step. */
  keep(before: Place, spoken: Spoken): void;
  putBack(before: Place): void;
  /** The person typed, so the text can't be replaced any more. */
  typedOver(before: Place, spoken: Spoken): void;
  mutedColour(): string;
}

let phase: Phase = 'off';
let startedAt = 0;
const phaseWatchers = new Set<() => void>();
const levelWatchers = new Set<(level: number) => void>();
export const voicePhase = () => phase;
export const voiceStartedAt = () => startedAt;
export function onVoicePhase(fn: () => void): () => void {
  phaseWatchers.add(fn);
  return () => void phaseWatchers.delete(fn);
}
export function onVoiceLevel(fn: (level: number) => void): () => void {
  levelWatchers.add(fn);
  return () => void levelWatchers.delete(fn);
}
function setPhase(next: Phase) {
  if (next === phase) return;
  phase = next;
  if (next === 'listening') startedAt = Date.now();
  for (const fn of phaseWatchers) fn();
}

/** The person's language, or American English for an English the device lacks. */
let language: Promise<{ lang: string; readiness: 'ready' | 'download' } | null> | null = null;
async function findLanguage() {
  const own = Intl.DateTimeFormat().resolvedOptions().locale;
  for (const lang of /^en\b/i.test(own) ? [own, 'en-US'] : [own]) {
    const readiness = await recogniser.readiness(lang);
    if (readiness !== 'no') return { lang, readiness };
  }
  return null;
}
/** Whether to show a microphone at all. */
export async function canDictate(): Promise<boolean> {
  try {
    return (await (language ??= findLanguage())) !== null;
  } catch (err) {
    language = null;
    logIssue('app:voice', "Couldn't check for dictation", err);
    return false;
  }
}

/** The recogniser's last words after "stop" normally take a moment. Not longer than this. */
const LAST_WORDS_MS = 1500;
/** An editor that never says it has drawn mustn't hold the words up. */
const DRAWN_MS = 600;
/** After yes to the microphone, the app is back in front within this. */
const BACK_MS = 1000;

export class Dictation {
  private before: Place | null = null;
  private lang = 'en-US';
  private heard = nothingHeard;
  private listening: Listening | null = null;
  /** Goes up at every start and end, so answers that come late are ignored. */
  private turn = 0;
  private drawing: ReturnType<typeof setTimeout> | null = null;
  private waiting = false;
  private lastWords: ReturnType<typeof setTimeout> | null = null;

  private isAway = false;
  private onBack: (() => void) | null = null;

  constructor(private page: Page) {}

  /** The note belongs to the dictation now: what the editor reports isn't typing. */
  get active(): boolean {
    return this.before !== null;
  }

  async start(): Promise<void> {
    if (phase !== 'off') return;
    const turn = ++this.turn;
    const current = () => turn === this.turn;
    setPhase('starting');
    try {
      let found = await (language ??= findLanguage());
      if (!found) throw new Error('No language for dictation');
      if (found.readiness === 'download') {
        if (!current()) return;
        setPhase('download');
        await recogniser.download(found.lang);
        language = null;
        found = { ...found, readiness: 'ready' };
      }
      if (!current()) return;
      this.lang = found.lang;
      this.heard = nothingHeard;
      const listening = await recogniser.listen(found.lang, {
        onWords: (text, final) => {
          if (!current() || !this.before) return;
          this.heard = hear(this.heard, text, final);
          this.draw();
        },
        onLevel: (level) => {
          if (current()) for (const fn of levelWatchers) fn(level);
        },
        onEnd: (reason, err) => {
          if (!current()) return;
          if (reason === 'done') return this.finish();
          // Whatever was said before it broke is kept.
          this.finish();
          this.fail(reason === 'not-allowed' ? 'blocked' : 'failed', err);
        },
      });
      const before = current() && (await this.inFront()) ? await this.page.place() : null;
      if (!current() || !before) {
        listening.abort();
        if (current()) this.close();
        return;
      }
      this.listening = listening;
      this.before = before;
      setPhase('listening');
    } catch (err) {
      if (!current()) return;
      language = null;
      this.close();
      this.fail(err instanceof NotAllowed ? 'blocked' : 'failed', err);
    }
  }

  private fail(as: 'blocked' | 'failed', err: unknown) {
    setPhase(as);
    // Saying no to the microphone is an answer, not a fault.
    if (as === 'failed') logIssue('app:voice', "Couldn't listen", err);
  }

  private spoken(withMuted: boolean): Spoken {
    const { sure, guess } = this.heard;
    const all = tidy(guess ? [...sure, guess] : sure, this.lang);
    const muted = withMuted && guess ? { sure: tidy(sure, this.lang), colour: this.page.mutedColour() } : undefined;
    return insertSpoken(this.before!, all, muted);
  }

  private draw() {
    if (this.drawing) {
      this.waiting = true;
      return;
    }
    this.waiting = false;
    this.drawing = setTimeout(() => this.drawn(), DRAWN_MS);
    this.page.show(this.spoken(true));
  }

  /** The editor shows the last build: time for the next, if there is one. */
  drawn() {
    if (this.drawing) clearTimeout(this.drawing);
    this.drawing = null;
    if (this.waiting && this.before) this.draw();
  }

  /** ✓. The recogniser gets a moment for its last words. */
  keep() {
    if (phase !== 'listening') return;
    setPhase('finishing');
    this.lastWords = setTimeout(() => this.finish(), LAST_WORDS_MS);
    this.listening?.stop();
  }

  /** ✕, also while starting and on a message. */
  cancel() {
    const { before } = this;
    this.close();
    if (before) this.page.putBack(before);
  }

  /** Keep what was said, now: leaving the note, the app, or a call coming in. */
  finish() {
    const { before } = this;
    if (!before) {
      if (phase === 'starting' || phase === 'download') this.close();
      return;
    }
    const spoken = this.spoken(false);
    this.close();
    this.page.keep(before, spoken);
  }

  /**
   * The app is no longer in front. Before it listens, that is usually the
   * system's own question or download (Android pauses the app for them).
   */
  away() {
    if (phase === 'starting' || phase === 'download') this.isAway = true;
    else this.finish();
  }
  back() {
    this.isAway = false;
    this.onBack?.();
  }
  private inFront(): Promise<boolean> {
    if (!this.isAway) return Promise.resolve(true);
    return new Promise((resolve) => {
      const late = setTimeout(() => resolve(false), BACK_MS);
      this.onBack = () => {
        clearTimeout(late);
        resolve(true);
      };
    });
  }

  /** The person typed: their key wins, and the words stay. */
  typed() {
    const { before } = this;
    if (!before) return;
    const spoken = this.spoken(false);
    this.close();
    this.page.typedOver(before, spoken);
  }

  private close() {
    this.turn++;
    this.before = null;
    const { listening } = this;
    this.listening = null;
    listening?.abort();
    if (this.lastWords) clearTimeout(this.lastWords);
    if (this.drawing) clearTimeout(this.drawing);
    this.lastWords = this.drawing = null;
    this.waiting = false;
    setPhase('off');
  }
}
