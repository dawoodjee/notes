import type React from 'react';
import { createPortal } from 'react-dom';

/**
 * Attaches its children to the page itself, so no pane can cover or clip them.
 * ModalSheet.web.tsx explains why `position: fixed` alone isn't enough.
 */
export function PagePortal({ children }: { children: React.ReactNode }) {
  if (typeof document === 'undefined' || !document.body) return children;
  return createPortal(children, document.body);
}
