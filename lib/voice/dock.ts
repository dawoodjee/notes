/**
 * What stands in the note's bottom right corner: the button, the bar it becomes
 * while Notes listens, or nothing.
 *
 * The button never moves. With the keyboard up it goes away instead of riding
 * it (Adam, 2026-12-27), and it gives way to the phone's format bar.
 */
export function voiceDock(d: {
  /** This device can turn speech into text by itself. */
  can: boolean;
  canWrite: boolean;
  listening: boolean;
  keyboardShown: boolean;
  /** The phone's format bar, its panel or Find is in the same place. */
  barShown: boolean;
}): 'button' | 'listening' | null {
  if (!d.can) return null;
  if (d.listening) return 'listening';
  return d.canWrite && !d.keyboardShown && !d.barShown ? 'button' : null;
}
