import React, { createContext, useContext, useEffect, useState } from 'react';
import type { CellRendererProps } from 'react-native';
import Animated, { FadeIn, LinearTransition, ReduceMotion } from 'react-native-reanimated';

import { EASE } from '@/lib/theme/motion';
import { shouldAnimateList, type ListSnapshot } from '@/lib/notes/listMotion';

const MS = 240;
const move = LinearTransition.duration(MS).easing(EASE.inOut).reduceMotion(ReduceMotion.System);
const appear = FadeIn.duration(MS).reduceMotion(ReduceMotion.System);

/** True only while a change worth animating is settling. */
export const ListMotionContext = createContext(false);

/**
 * Give the list this as its `CellRendererComponent`. The cell is what holds a
 * row's place, so it is the cell that slides. Off, it is a plain view: a list
 * builds rows as you scroll, and those must not fade in.
 */
export function MotionCell({ children, style, onLayout }: CellRendererProps<unknown>) {
  const active = useContext(ListMotionContext);
  return (
    <Animated.View
      style={style}
      onLayout={onLayout}
      layout={active ? move : undefined}
      entering={active ? appear : undefined}
    >
      {children}
    </Animated.View>
  );
}

/**
 * Whether the list may move right now. Call it with what is on screen,
 * memoised: a new object means a new list.
 */
export function useListMotion(next: ListSnapshot): boolean {
  const [last, setLast] = useState<ListSnapshot | null>(null);
  const [active, setActive] = useState(false);
  // While rendering, not in an effect: by then the rows would have jumped.
  if (last !== next) {
    setLast(next);
    setActive(shouldAnimateList(last, next) || (active && last?.context === next.context));
  }
  useEffect(() => {
    if (!active) return;
    const timer = setTimeout(() => setActive(false), MS + 60);
    return () => clearTimeout(timer);
  }, [active, next]);
  return active;
}
