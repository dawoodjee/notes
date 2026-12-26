import { useEffect, useSyncExternalStore } from 'react';

import { markUsed } from '@/lib/counts/store';
import { featureOfTool } from '@/lib/counts/toolFeature';
import { guard } from '@/lib/errors/issueLog';
import {
  FORMAT_USE_KEY,
  readSetting,
  subscribeToSettings,
  writeSetting,
} from '@/lib/settings/syncedSettings';
import {
  FIRST_USE,
  countUse,
  noteLast,
  readFormatUse,
  updatePair,
  type FormatUse,
  type LastUsed,
} from './formatUse';
import type { ToolKey } from './toolbarContext';

/** One copy for the app: the bar is rebuilt with every note that opens. */
let current: FormatUse = FIRST_USE;
let loaded = false;
let unsaved = false;
let saving: ReturnType<typeof setTimeout> | undefined;

const listeners = new Set<() => void>();
function set(next: FormatUse) {
  current = next;
  for (const listener of listeners) listener();
}

async function load() {
  set(readFormatUse(await readSetting<unknown>(FORMAT_USE_KEY, null)));
  loaded = true;
}

subscribeToSettings((changed) => {
  // Uses not saved yet win over another device's: they are about to be written.
  if (changed.includes(FORMAT_USE_KEY) && !unsaved) void load();
});

/** Written a while after the last use, so formatting a page is one change to
 *  sync and not fifty. */
function save() {
  unsaved = true;
  clearTimeout(saving);
  saving = setTimeout(() => {
    unsaved = false;
    void guard('app:format-use', "Couldn't save the top bar's buttons", () =>
      writeSetting(FORMAT_USE_KEY, current)
    );
  }, 5000);
}

/** A tool was used, from any bar or panel on any device size. */
export function noteFormatUse(key: ToolKey) {
  markUsed(featureOfTool(key));
  if (!loaded) return;
  // Counted too, for an older app on another device that still reads the pair.
  const next = updatePair(noteLast(countUse(current, key), key));
  if (next === current) return;
  set(next);
  save();
}

/**
 * What sits beside Aa (iPad and web) and the list slot on the phone bar.
 * Changes as soon as a tool is used: the slot is "what you last picked", so it
 * has to be that when you look.
 */
export function useLastUsed(): LastUsed {
  useEffect(() => {
    if (!loaded) void load();
  }, []);
  return useSyncExternalStore(
    (listener) => {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
    () => current.last
  );
}
