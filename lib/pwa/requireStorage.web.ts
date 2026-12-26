import { NO_STORAGE } from './noStorage';

/** Safari now and then refuses once and is fine a moment later. */
const TRIES_AFTER_MS = [0, 300, 900];

/**
 * Can this window store notes at all? Private windows in Safari and Firefox
 * can't, and the database would only find out by waiting 20 seconds.
 */
export async function requireStorage(): Promise<void> {
  let reason: unknown;
  for (const wait of TRIES_AFTER_MS) {
    if (wait) await new Promise((done) => setTimeout(done, wait));
    try {
      await navigator.storage.getDirectory();
      return;
    } catch (err) {
      reason = err;
    }
  }
  throw new Error(`${NO_STORAGE} (${reason instanceof Error ? reason.message : String(reason)})`);
}
