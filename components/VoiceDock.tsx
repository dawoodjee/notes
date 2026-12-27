import React, { useState } from 'react';
import { View } from 'react-native';
import Animated, { useAnimatedStyle } from 'react-native-reanimated';
import { AudioLines } from 'lucide-react-native';

import { IconButton } from './IconButton';
import { ListeningBar, type VoiceControls } from './ListeningBar';
import { BAR } from '@/lib/layout/formatPanel';
import { useKeyboardHeight } from '@/lib/layout/useKeyboardHeight';
import { spring, SPRING_EXPAND } from '@/lib/theme/motion';

/** Wide enough for the longest message, and calm on a big screen. */
const WIDEST = 360;
/** How much of the note's end it covers, so the last line can scroll clear. */
export const VOICE_DOCK_ROOM = BAR.height + 2 * BAR.side;

/**
 * One tap to talk: a round button in the note's corner that stretches into the
 * listening bar and shrinks back. The same on phone, iPad and web.
 */
export function VoiceDock({ show, ...voice }: VoiceControls & { show: 'button' | 'listening' | null }) {
  const listening = show === 'listening';
  const [room, setRoom] = useState(0);
  const full = Math.min(WIDEST, Math.max(BAR.height, room - 2 * BAR.side));
  const keyboardHeight = useKeyboardHeight();
  // Only the listening bar rides the keyboard: you can tap into the note while
  // it listens. The button is gone by the time the keyboard moves.
  const rides = useAnimatedStyle(() => ({ transform: [{ translateY: listening ? -keyboardHeight.value : 0 }] }));
  const stretch = useAnimatedStyle(() => ({ width: spring(listening ? full : BAR.height, SPRING_EXPAND) }));
  return (
    <Animated.View
      pointerEvents="box-none"
      onLayout={(e) => setRoom(e.nativeEvent.layout.width)}
      style={[{ position: 'absolute', left: 0, right: 0, bottom: BAR.side, paddingHorizontal: BAR.side, alignItems: 'flex-end' }, rides]}
    >
      {show ? (
        <Animated.View
          className="bg-popover border border-border"
          style={[{ height: BAR.height, borderRadius: BAR.height / 2, overflow: 'hidden', alignItems: 'flex-end' }, stretch]}
        >
          {listening ? (
            // Already full width inside, and uncovered as the edge moves.
            <View style={{ width: full - 2, height: BAR.height - 2 }}>
              <ListeningBar {...voice} size={BAR.circle} />
            </View>
          ) : (
            <IconButton icon={AudioLines} label="Dictate" variant="accent" size={BAR.height - 2} onPress={voice.onStart} />
          )}
        </Animated.View>
      ) : null}
    </Animated.View>
  );
}
