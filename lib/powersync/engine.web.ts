import { withBase } from '@/lib/pwa/basePath';
import { downloadAll } from './download';
import { ENGINE_FILES } from './engineFiles';

/** Silence, not total time: see download.ts. */
const SILENCE_MS = 60_000;

/**
 * Get the database engine here before the database is opened.
 *
 * The worker downloads these files itself, so this looks unneeded. But then
 * the download happens inside the time limit for opening (BOOT_TIMEOUT_MS), and
 * a slow connection looks like a database that is stuck.
 */
export function downloadEngine(): Promise<void> {
  return downloadAll(ENGINE_FILES.map((file) => withBase(`/@powersync/${file}`)), SILENCE_MS);
}
