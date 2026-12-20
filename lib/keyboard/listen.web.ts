import { run } from './handlers';
import { APPLE } from './platform';
import { matchShortcut } from './shortcuts';

let listening = false;

/** One listener for the page, ahead of the editor's own and the browser's. */
export function listen() {
  if (listening || typeof window === 'undefined') return;
  listening = true;
  window.addEventListener(
    'keydown',
    (event) => {
      if (event.isComposing) return;
      const shortcut = matchShortcut(event, APPLE);
      if (!shortcut) return;
      // Elsewhere these belong to the browser: Cmd+[ is Back.
      if (shortcut.scope === 'editor' && !document.activeElement?.closest('.ProseMirror')) return;
      if (!run(shortcut.id)) return;
      event.preventDefault();
      event.stopPropagation();
    },
    true
  );
}
