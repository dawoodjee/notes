import { getPowerSync } from './db';

/** Images added before signing in belong to the account from now on. Same reason as claimUnownedNotes. */
export async function claimUnownedImages(userId: string): Promise<void> {
  const db = getPowerSync();
  const unowned = await db.getOptional('SELECT id FROM images WHERE user_id IS NULL LIMIT 1');
  if (unowned) await db.execute('UPDATE images SET user_id = ? WHERE user_id IS NULL', [userId]);
}
