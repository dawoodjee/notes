/**
 * May the note list animate this change?
 *
 * Only a small change to the list someone is looking at: a note added, moved or
 * deleted. Opening the app, searching, switching folder or a sync bringing in
 * many notes swaps the list, and sliding every row then is noise.
 */
export const MAX_CHANGED = 3;

export interface ListSnapshot {
  /** Which list this is: the folder, the search, select mode. */
  context: string;
  ids: readonly string[];
}

export function shouldAnimateList(from: ListSnapshot | null, to: ListSnapshot): boolean {
  if (!from || from.context !== to.context || from.ids.length === 0) return false;
  const before = new Set(from.ids);
  const after = new Set(to.ids);
  const added = to.ids.filter((id) => !before.has(id)).length;
  const removed = from.ids.filter((id) => !after.has(id)).length;
  if (added + removed > MAX_CHANGED) return false;
  // Rows that stayed, in their old and new order: how many lost their place?
  const kept = to.ids.filter((id) => before.has(id));
  const old = from.ids.filter((id) => after.has(id));
  const moved = outOfPlace(old, kept);
  return moved <= MAX_CHANGED && added + removed + moved > 0;
}

/** The fewest rows to pick up and put down to turn one order into the other. */
function outOfPlace(old: readonly string[], next: readonly string[]): number {
  const at = new Map(old.map((id, i) => [id, i]));
  const tails: number[] = []; // longest rising run, the usual way
  for (const id of next) {
    const v = at.get(id)!;
    let lo = 0;
    let hi = tails.length;
    while (lo < hi) {
      const mid = (lo + hi) >> 1;
      if (tails[mid]! < v) lo = mid + 1;
      else hi = mid;
    }
    tails[lo] = v;
  }
  return next.length - tails.length;
}
