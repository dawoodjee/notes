import { Platform } from 'react-native';
import { requireOptionalNativeModule } from 'expo';

import { available, run, watch } from './handlers';
import type { ShortcutId } from './shortcuts';

interface AppShortcuts {
  setShortcuts(
    shortcuts: { id: string; title: string; key: string; shift: boolean; alt: boolean; ctrl: boolean }[]
  ): void;
  addListener(event: 'onShortcut', listener: (event: { id: ShortcutId }) => void): unknown;
}

let listening = false;

/** iPad (and an iPhone with a keyboard): hand iOS the list. Android has none. */
export function listen() {
  if (listening || Platform.OS !== 'ios') return;
  listening = true;
  // Optional: a build from before this module simply has no shortcuts.
  const native = requireOptionalNativeModule<AppShortcuts>('AppShortcuts');
  if (!native) return;

  const send = () =>
    native.setShortcuts(
      available()
        .filter((shortcut) => !shortcut.webOnly)
        .map(({ id, title, key, shift, alt, ctrl }) => ({
          id,
          title,
          key,
          shift: !!shift,
          alt: !!alt,
          ctrl: !!ctrl,
        }))
    );
  let due = false;
  watch(() => {
    if (due) return;
    due = true;
    queueMicrotask(() => {
      due = false;
      send();
    });
  });
  native.addListener('onShortcut', ({ id }) => void run(id));
}
