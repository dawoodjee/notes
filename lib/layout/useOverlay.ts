import { useEffect, useRef } from 'react';
import { Platform } from 'react-native';

import { claimOverlay } from './overlay';

/** While `open`, this is the one open overlay; `close` runs when another opens. */
export function useOverlay(open: boolean, close: () => void) {
  const closeRef = useRef(close);
  useEffect(() => {
    closeRef.current = close;
  });
  useEffect(() => (open ? claimOverlay(() => closeRef.current()) : undefined), [open]);
}

/**
 * Escape closes it, on web. For menus and the format panel; sheets handle their
 * own, because one may have a dialog of its own in front.
 */
export function useEscape(open: boolean, close: () => void) {
  const closeRef = useRef(close);
  useEffect(() => {
    closeRef.current = close;
  });
  useEffect(() => {
    if (!open || Platform.OS !== 'web') return;
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') closeRef.current();
    };
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, [open]);
}
