import { Platform } from 'react-native';

import { getItemAsync, setItemAsync } from '../crypto/secureStorage';
import { guard } from '../errors/issueLog';
import { DEFAULT_HUE, HUES, type HueKey } from './colourPalette';

/**
 * The highlighter's last colour, kept on THIS device between launches and not
 * synced (Adam's plan, 2026-12-20). Native uses the same store as other
 * device-only values. The browser's version of that store forgets on refresh, by
 * design, for keys; a colour isn't a secret, so web keeps it in localStorage.
 */
const KEY = 'notes.lasthue.v1';
let current: HueKey = DEFAULT_HUE;

const accept = (value: string | null) => {
  const hue = HUES.find((h) => h.key === value);
  if (hue) current = hue.key;
};

if (Platform.OS === 'web') {
  try {
    accept(globalThis.localStorage?.getItem(KEY) ?? null);
  } catch {
    // Storage blocked by the browser: the default colour is fine.
  }
} else {
  void getItemAsync(KEY).then(accept, () => {});
}

export const lastHue = (): HueKey => current;

export function rememberHue(key: HueKey) {
  current = key;
  void guard('app:last-hue', "Couldn't remember the highlight colour", async () => {
    if (Platform.OS === 'web') globalThis.localStorage?.setItem(KEY, key);
    else await setItemAsync(KEY, key);
  });
}
