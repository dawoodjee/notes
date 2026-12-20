import { useEffect, useRef, useState } from 'react';

import { useReducedMotion } from '@/lib/theme/motion';
import { paneSlide, slideOffset, type Panes, type PaneSlide } from './paneSlide';

const MS = 260;

const at = (translateX: number) => ({ transform: [{ translateX }] });

/**
 * Drives lib/layout/paneSlide.ts. A closing pane has to stay on screen until it
 * has left, so `render` says what to draw, which is not always what is open.
 *
 * The slides are Reanimated's CSS animations rather than shared values: they
 * take hold in the same frame as the new layout. A shared value arrives one
 * frame later, and the panes flashed in their final place first.
 *
 * `initial` is how wide each pane opens, until it has been on screen once.
 */
export function usePaneSlide(open: Panes, enabled: boolean, initial: { folders: number; list: number }) {
  'use no memo'; // reads the last measured widths while rendering
  const reduced = useReducedMotion();
  const widths = useRef(initial);
  const [slide, setSlide] = useState<PaneSlide | null>(null);

  const [was, setWas] = useState(open);
  if (was.folders !== open.folders || was.list !== open.list) {
    setWas(open);
    setSlide(enabled && !reduced ? paneSlide(was, open, widths.current) : null);
  }

  useEffect(() => {
    if (!slide) return;
    const timer = setTimeout(() => setSlide(null), MS + 20);
    return () => clearTimeout(timer);
  }, [slide]);

  const leaves = (pane: keyof Panes) => slide?.direction === 'closing' && slide.moving[pane] === true;
  const styleFor = (leaving: boolean) =>
    slide
      ? ({
          animationName: {
            from: at(slideOffset(slide, leaving, 0)),
            to: at(slideOffset(slide, leaving, 1)),
          },
          animationDuration: MS,
          animationTimingFunction: 'ease-in-out',
          animationFillMode: 'both',
        } as const)
      : null;

  return {
    render: { folders: open.folders || leaves('folders'), list: open.list || leaves('list') },
    closing: { folders: leaves('folders'), list: leaves('list') },
    styles: {
      folders: styleFor(leaves('folders')),
      list: styleFor(leaves('list')),
      editor: styleFor(false),
    },
    measure: (pane: keyof Panes) => (width: number) => {
      if (width > 0) widths.current = { ...widths.current, [pane]: width };
    },
    foldersWidth: () => widths.current.folders,
  };
}
