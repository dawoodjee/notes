import { logSpan } from '@/lib/perf/keyTiming';
import { clearIssue, logIssue } from '@/lib/errors/issueLog';
import { updateNoteInDB } from '@/lib/powersync/db';
import { createSaveQueue } from './saveQueue';

/**
 * The app's one save queue (see saveQueue.ts).
 *
 * Here and not inside NotesLayout so that unsaved words outlive the screen: if
 * the screen breaks and is drawn again, they are still waiting.
 */
export const noteSaves = createSaveQueue({
  async save(id, html, known, lastWritten) {
    try {
      const start = performance.now();
      await updateNoteInDB(id, html, known, lastWritten);
      logSpan('save', start, `${html.length} chars`);
      clearIssue('app:save-note');
    } catch (err) {
      logIssue('app:save-note', "Couldn't save a note", err);
      throw err;
    }
  },
});
