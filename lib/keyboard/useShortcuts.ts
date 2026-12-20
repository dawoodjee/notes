import { useEffect, useRef } from 'react';

import { addHandlers, pauseShortcuts, type Handlers } from './handlers';
import { listen } from './listen';

/** Answer these shortcuts while mounted. Return false to leave the key alone. */
export function useShortcuts(handlers: Handlers) {
  const latest = useRef(handlers);
  useEffect(() => {
    latest.current = handlers;
  });
  useEffect(() => {
    listen();
    return addHandlers(latest);
  }, []);
}

/** Hold every shortcut back while `active`. */
export function usePauseShortcuts(active = true) {
  useEffect(() => (active ? pauseShortcuts() : undefined), [active]);
}

/** The same as a component, for a screen that only sometimes shows. */
export function PauseShortcuts() {
  usePauseShortcuts();
  return null;
}
