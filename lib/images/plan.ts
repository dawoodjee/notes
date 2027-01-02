/**
 * What this device should do now about each image. Pure, so every rule is tested
 * without a network or a clock.
 *
 * The server keeps a file for 7 days. After that the devices are the only
 * copies: one that needs an image writes `wanted_at`, and one that holds it
 * sends it again. The server clears `wanted_at` when the file has arrived, so
 * no rule here compares two devices' clocks.
 */

const DAY = 24 * 60 * 60 * 1000;
/** Less than the store's 7 days, so nobody starts a download as the file goes. */
export const WAITS_MS = 6.5 * DAY;
export const KEEP_UNUSED_MS = 30 * DAY;

export interface ImageRow {
  id: string;
  sent_at: string | null;
  wanted_at: string | null;
}

export interface ImagePlanInput {
  rows: ImageRow[];
  /** Files on this device, and since when no note has used each (null: in use). */
  held: ReadonlyMap<string, number | null>;
  /**
   * Images used by any note here, Trash included. NULL WHEN IT CAN'T BE TOLD:
   * before the first full sync, or with a note that wouldn't decrypt. Guessing
   * "unused" would delete what may be the last copy.
   */
  used: ReadonlySet<string> | null;
  now: number;
}

export interface ImagePlan {
  send: string[];
  fetch: string[];
  ask: string[];
  nowUnused: string[];
  usedAgain: string[];
  remove: string[];
}

export function planImages({ rows, held, used, now }: ImagePlanInput): ImagePlan {
  const plan: ImagePlan = { send: [], fetch: [], ask: [], nowUnused: [], usedAgain: [], remove: [] };

  for (const row of rows) {
    if (held.has(row.id)) {
      // Removed again before it was sent: nobody is waiting for it.
      if (row.wanted_at || (!row.sent_at && used?.has(row.id) !== false)) plan.send.push(row.id);
    } else if (used?.has(row.id) && row.sent_at) {
      // Never sent: its own device sends it without being asked.
      if (now - Date.parse(row.sent_at) < WAITS_MS) plan.fetch.push(row.id);
      else if (!row.wanted_at) plan.ask.push(row.id);
    }
  }

  if (!used) return plan;
  for (const [id, unusedSince] of held) {
    if (used.has(id)) {
      if (unusedSince !== null) plan.usedAgain.push(id);
    } else if (unusedSince === null || unusedSince > now) {
      // In the future means the clock was wrong then. Start counting again.
      plan.nowUnused.push(id);
    } else if (now - unusedSince >= KEEP_UNUSED_MS) {
      plan.remove.push(id);
    }
  }
  return plan;
}

/**
 * Images that could be gone for good when this device is wiped. The server only
 * keeps them for days. A phone or tablet can't tell who else has one; the web
 * can, because `saved_at` says that one of them does.
 */
export function lostBySigningOut(
  rows: { id: string; saved_at: string | null }[], used: ReadonlySet<string> | null, durable: boolean
): number {
  return rows.filter((row) => used?.has(row.id) !== false && (durable || !row.saved_at)).length;
}
