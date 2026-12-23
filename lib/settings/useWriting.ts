import { useEffect, useSyncExternalStore } from 'react';

import { guard } from '@/lib/errors/issueLog';
import { WRITING_KEY, readSetting, subscribeToSettings, writeSetting } from './syncedSettings';
import { WRITING_DEFAULTS, readWriting, type WritingSettings } from './writing';

/** One copy for the app, shared by Settings and the open note. */
let current = WRITING_DEFAULTS;
let loaded = false;

const listeners = new Set<() => void>();
function set(next: WritingSettings) {
  current = next;
  for (const listener of listeners) listener();
}
const subscribe = (listener: () => void) => {
  listeners.add(listener);
  return () => listeners.delete(listener);
};

async function load() {
  loaded = true;
  set(readWriting(await readSetting<unknown>(WRITING_KEY, null)));
}

// Changed on another device, or signed in or out.
subscribeToSettings((changed) => {
  if (changed.includes(WRITING_KEY)) void load();
});

export function saveWriting(change: Partial<WritingSettings>) {
  set({ ...current, ...change });
  void guard('app:writing', "Couldn't save your Writing settings", () =>
    writeSetting(WRITING_KEY, current)
  );
}

export function useWriting(): WritingSettings {
  useEffect(() => {
    if (!loaded) void load();
  }, []);
  return useSyncExternalStore(subscribe, () => current, () => WRITING_DEFAULTS);
}
