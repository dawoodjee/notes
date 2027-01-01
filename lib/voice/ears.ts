/**
 * What listens. Each platform has its own (recogniser.ios.ts, .android.ts and
 * .web.ts). They share one rule: the sound never leaves the device. A platform
 * that can't promise that answers `no`, and there is no microphone button.
 */
export type Readiness = 'ready' | 'download' | 'no';
export type StopReason = 'done' | 'not-allowed' | 'failed';

export interface Ears {
  onWords(text: string, final: boolean): void;
  /** How loud, 0 to 1. */
  onLevel(level: number): void;
  /** Listening ended, asked for or not. Called once. */
  onEnd(reason: StopReason, error?: unknown): void;
}

export interface Listening {
  /** Stop, and send the last words first. */
  stop(): void;
  /** Stop now. */
  abort(): void;
}

export interface Recogniser {
  readiness(lang: string): Promise<Readiness>;
  /** Fetch the language, once per device. */
  download(lang: string): Promise<void>;
  /** Asks for the microphone the first time. */
  listen(lang: string, ears: Ears): Promise<Listening>;
}

export class NotAllowed extends Error {}
