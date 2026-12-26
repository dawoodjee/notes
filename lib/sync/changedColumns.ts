/**
 * Which columns an upload sends: the ones that changed on this device, and no
 * others.
 *
 * Uploads used to send the whole row. A device that had been offline then also
 * sent its OLD copy of everything it hadn't touched: pinning a note erased what
 * another device had written in it, and writing in a note undid a pin, a move
 * or a delete (seen with two browsers, 2026-12-26).
 *
 * Only the NAMES come from the queue. The values are read from the row at
 * upload time, for the reasons in connector.ts (uploadNoteEntry).
 */

/** 'all': the row was made here, or the queue doesn't say what changed. */
export type ChangedColumns = ReadonlySet<string> | 'all';

export interface QueuedValues {
  op: string;
  /** PowerSync's record of a change. For a PATCH, only what differs. */
  opData?: Record<string, unknown> | null;
}

export function changedBy(change: QueuedValues): ChangedColumns {
  if (change.op !== 'PATCH' || !change.opData) return 'all';
  return new Set(Object.keys(change.opData));
}

export function bothChanges(a: ChangedColumns, b: ChangedColumns): ChangedColumns {
  return a === 'all' || b === 'all' ? 'all' : new Set([...a, ...b]);
}

export function columnsToSend(row: Record<string, any>, changed: ChangedColumns): Record<string, any> {
  if (changed === 'all') return { ...row };
  return Object.fromEntries(Object.entries(row).filter(([column]) => changed.has(column)));
}

/** Does this raw queue entry (ps_crud's `data`) carry a note's text? Unsure counts as yes. */
export function changesText(entry: { op?: string; data?: Record<string, unknown> | null }): boolean {
  return entry.op !== 'PATCH' || !entry.data || 'body' in entry.data;
}
