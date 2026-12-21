/**
 * Connects lib/notes/undoStore.ts to the device's database (`undo_history`,
 * Stage 8 item 6), and writes waiting histories when the app goes to the
 * background -- the moment iOS or Android may end it.
 *
 * Phones and the iPad only: web keeps its editor's own history and never
 * installs this.
 *
 * Delete-then-insert rather than an upsert: PowerSync's tables are views, and
 * an `INSERT ... ON CONFLICT` type-checks and then fails on the device.
 */
import { AppState } from 'react-native';

import { getPowerSync, isPowerSyncReady } from '@/lib/powersync/db';

import { flushUndoSaves, setUndoBackend } from './undoStore';

let installed = false;

export function installUndoTable(): void {
  if (installed) return;
  installed = true;
  setUndoBackend({
    async load(noteId) {
      // Locked, signed out mid-open, or still starting: no history, not an error.
      if (!isPowerSyncReady()) return null;
      const row = await getPowerSync().getOptional<{ history: string }>(
        'SELECT history FROM undo_history WHERE id = ?',
        [noteId]
      );
      return row?.history ?? null;
    },
    async save(noteId, packed, usedAt, keep) {
      if (!isPowerSyncReady()) return;
      await getPowerSync().writeTransaction(async (tx) => {
        await tx.execute('DELETE FROM undo_history WHERE id = ?', [noteId]);
        await tx.execute('INSERT INTO undo_history (id, history, used_at) VALUES (?, ?, ?)', [
          noteId,
          packed,
          usedAt,
        ]);
        // Only the most recently used notes keep a history.
        await tx.execute(
          'DELETE FROM undo_history WHERE id NOT IN (SELECT id FROM undo_history ORDER BY used_at DESC LIMIT ?)',
          [keep]
        );
      });
    },
    async remove(noteId) {
      if (!isPowerSyncReady()) return;
      await getPowerSync().execute('DELETE FROM undo_history WHERE id = ?', [noteId]);
    },
  });
  AppState.addEventListener('change', (state) => {
    if (state !== 'active') void flushUndoSaves();
  });
}
