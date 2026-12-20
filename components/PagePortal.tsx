import React from 'react';

import { Portal } from '@/components/ui/portal';

/**
 * Draws its children over the whole screen, so no bar or pane can cover them.
 * The same overlay the menus use, and not React Native's Modal: a Modal takes
 * the keyboard away from the note. See PagePortal.web.tsx for the browser's.
 */
export function PagePortal({ children }: { children: React.ReactNode }) {
  return (
    <Portal isOpen useRNModal={false}>
      {children as React.ReactElement}
    </Portal>
  );
}
