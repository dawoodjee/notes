import React, { useEffect } from 'react';
import { View } from 'react-native';
import Animated, {
  useAnimatedStyle,
  useFrameCallback,
  useSharedValue,
  withTiming,
  type SharedValue,
} from 'react-native-reanimated';

import { onVoiceLevel } from '@/lib/voice/dictation';
import { useReducedMotion } from '@/lib/theme/motion';

const BARS = 21;
const HEIGHT = 22;
const THIN = 3;

/**
 * Rises and falls with your voice, highest in the middle. Quiet is a row of
 * dots, so silence looks like listening and not like a fault.
 */
export function VoiceWave() {
  const level = useSharedValue(0);
  const time = useSharedValue(0);
  const still = useReducedMotion();
  useFrameCallback((frame) => {
    time.value = frame.timeSinceFirstFrame;
  }, !still);
  useEffect(
    () =>
      onVoiceLevel((next) => {
        // Up quickly, down slowly: it follows words, not every sound.
        level.value = withTiming(next, { duration: next > level.value ? 90 : 320 });
      }),
    [level]
  );
  if (still) return <View className="flex-1 bg-foreground/30 rounded-full" style={{ height: 2 }} />;
  return (
    <View
      style={{ flex: 1, height: HEIGHT, flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: 4, overflow: 'hidden' }}
      importantForAccessibility="no-hide-descendants"
      accessibilityElementsHidden
    >
      {Array.from({ length: BARS }, (_, i) => (
        <Bar key={i} at={i} level={level} time={time} />
      ))}
    </View>
  );
}

function Bar({ at, level, time }: { at: number; level: SharedValue<number>; time: SharedValue<number> }) {
  const middle = 1 - Math.abs(at / (BARS - 1) - 0.5) * 1.5;
  const style = useAnimatedStyle(() => {
    const sway = 0.65 + 0.35 * Math.sin(time.value / 210 + at * 0.9);
    const tall = THIN / HEIGHT + (1 - THIN / HEIGHT) * Math.min(1, level.value * middle * sway);
    return { transform: [{ scaleY: tall }] };
  });
  return <Animated.View className="bg-foreground" style={[{ width: THIN, height: HEIGHT, borderRadius: THIN / 2, opacity: 0.35 + 0.45 * middle }, style]} />;
}
