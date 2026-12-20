import { useEffect, useState } from 'react';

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
  readFormatUse,
  updatePair,
  type FormatPair,
  type FormatUse,
} from './formatUse';
import type { ToolKey } from './toolbarContext';

/** One copy for the app: the bar is rebuilt with every note that opens. */
let current: FormatUse = FIRST_USE;
let loaded = false;
let unsaved = false;
let saving: ReturnType<typeof setTimeout> | undefined;

async function load() {
  current = readFormatUse(await readSetting<unknown>(FORMAT_USE_KEY, null));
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

export function noteFormatUse(key: ToolKey) {
  if (!loaded) return;
  const next = countUse(current, key);
  if (next === current) return;
  current = next;
  save();
}

/** The two buttons to show. They change only when a note opens, never while
 *  someone is writing in it. */
export function useFormatPair(noteId: string | null): FormatPair {
  const [pair, setPair] = useState<FormatPair>(current.pair);
  useEffect(() => {
    let gone = false;
    void (async () => {
      if (!loaded) await load();
      const next = updatePair(current);
      if (next !== current) {
        current = next;
        save();
      }
      if (!gone) setPair(current.pair);
    })();
    return () => {
      gone = true;
    };
  }, [noteId]);
  return pair;
}
