import React, { useSyncExternalStore } from 'react';
import { Text as RNText } from 'react-native';
import Animated, { FadeIn, FadeOut, useAnimatedStyle } from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { currentNotice, subscribeNotice } from '@/lib/errors/notice';
import { useKeyboardHeight } from '@/lib/layout/useKeyboardHeight';

/** Clear of the phone list's bottom bar, and of the editor's format bar. */
const ABOVE_BARS = 76;

/** The quiet line from lib/errors/notice.ts, near the bottom of the screen. */
export function NoticeLine({ phone }: { phone: boolean }) {
  const notice = useSyncExternalStore(subscribeNotice, currentNotice, currentNotice);
  const insets = useSafeAreaInsets();
  const keyboard = useKeyboardHeight();
  const lift = useAnimatedStyle(() => ({ transform: [{ translateY: -keyboard.value }] }));

  return (
    // The announcement belongs to the place, not to each line: while one line
    // fades out and the next fades in, there are two lines but one place.
    <Animated.View
      pointerEvents="none"
      accessibilityRole="alert"
      accessibilityLiveRegion="polite"
      style={[
        { position: 'absolute', left: 16, right: 16, bottom: insets.bottom + (phone ? ABOVE_BARS : 24), alignItems: 'center', zIndex: 20 },
        lift,
      ]}
    >
      {notice ? (
        <Animated.View
          key={notice.id}
          entering={FadeIn.duration(200)}
          exiting={FadeOut.duration(300)}
          style={{ maxWidth: 420 }}
        >
          <RNText className="px-4 py-2.5 rounded-2xl overflow-hidden bg-foreground text-background text-sm text-center">
            {notice.text}
          </RNText>
        </Animated.View>
      ) : null}
    </Animated.View>
  );
}
