import { createElement } from 'react';

import { bootBackground } from '@/lib/theme/splash';

/**
 * The launch screen the page is already showing, drawn again in the same place.
 *
 * Not an <Image> of the splash PNG, as on phones: that file would only start
 * downloading now, and the smile would vanish until it arrived.
 */
export function BootLogo({ scheme }: { scheme: 'light' | 'dark' }) {
  return createElement('div', {
    style: { position: 'absolute', inset: 0, background: bootBackground(scheme) },
  });
}
