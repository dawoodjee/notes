import React, { useEffect, useState } from 'react';
import { View } from 'react-native';
import Animated, { runOnJS, useAnimatedStyle, useSharedValue, withTiming } from 'react-native-reanimated';

import { EASE, useReducedMotion } from '@/lib/theme/motion';

/**
 * Children that slide open and shut.
 *
 * While moving, the content is lifted out of the flow (absolute) so its full
 * height can be measured, and the wrapper's height runs between 0 and that. At
 * rest there is no height at all, so the content sizes itself: a folder opening
 * inside this one just pushes it taller.
 */
export function Collapsible({ open, children }: { open: boolean; children: React.ReactNode }) {
  const reduced = useReducedMotion();
  const [phase, setPhase] = useState<'shut' | 'moving' | 'open'>(open ? 'open' : 'shut');
  const [height, setHeight] = useState(0);
  const shown = useSharedValue(open ? 1 : 0);

  // Adjusted while rendering, so the content is in place for the first frame.
  const [was, setWas] = useState(open);
  if (was !== open) {
    setWas(open);
    setPhase(reduced ? (open ? 'open' : 'shut') : 'moving');
  }

  useEffect(() => {
    const target = open ? 1 : 0;
    if (phase !== 'moving') {
      shown.value = target;
      return;
    }
    if (height === 0) return; // not measured yet; onLayout brings us back
    shown.value = withTiming(target, { duration: 220, easing: EASE.inOut }, (done) => {
      if (done) runOnJS(setPhase)(open ? 'open' : 'shut');
    });
  }, [open, phase, height, shown]);

  const style = useAnimatedStyle(() =>
    phase === 'moving'
      ? { height: height * shown.value, opacity: shown.value, overflow: 'hidden' }
      : { height: 'auto', opacity: 1, overflow: 'visible' }
  );

  if (phase === 'shut') return null;
  return (
    <Animated.View style={style}>
      <View
        style={phase === 'moving' ? { position: 'absolute', top: 0, left: 0, right: 0 } : undefined}
        onLayout={(event) => setHeight(event.nativeEvent.layout.height)}
      >
        {children}
      </View>
    </Animated.View>
  );
}
