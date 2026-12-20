import { SHORTCUTS, type ShortcutId } from './shortcuts';

/**
 * Who answers which shortcut right now. Components add what they can do while
 * mounted; the newest is asked first, and one that returns false passes it on.
 * `run` says whether anyone did it, so the web knows whether to keep the key
 * from the browser.
 */
export type Handlers = Partial<Record<ShortcutId, () => boolean | void>>;

const stack: { current: Handlers }[] = [];
const watchers = new Set<() => void>();
let paused = 0;

export function addHandlers(handlers: { current: Handlers }): () => void {
  stack.push(handlers);
  watchers.forEach((notify) => notify());
  return () => {
    stack.splice(stack.indexOf(handlers), 1);
    watchers.forEach((notify) => notify());
  };
}

/** No shortcuts while a screen covers the notes: the lock, a sheet, sign-in. */
export function pauseShortcuts(): () => void {
  paused++;
  return () => void paused--;
}

export function run(id: ShortcutId): boolean {
  if (paused > 0) return false;
  for (let i = stack.length - 1; i >= 0; i--) {
    const handler = stack[i]!.current[id];
    if (handler && handler() !== false) return true;
  }
  return false;
}

/** The shortcuts someone can answer, in list order. */
export const available = () =>
  SHORTCUTS.filter((shortcut) => stack.some((entry) => entry.current[shortcut.id]));

export function watch(notify: () => void): () => void {
  watchers.add(notify);
  return () => void watchers.delete(notify);
}
