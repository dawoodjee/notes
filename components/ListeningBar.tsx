import React, { useEffect, useState } from 'react';
import { ActivityIndicator, Linking, Platform, Text as RNText, View } from 'react-native';
import { Check, X } from 'lucide-react-native';

import { IconButton } from './IconButton';
import { VoiceWave } from './VoiceWave';
import { useTheme } from '@/contexts/ThemeContext';
import { voiceStartedAt } from '@/lib/voice/dictation';
import { useVoicePhase } from '@/lib/voice/useVoice';

export interface VoiceControls {
  onStart: () => void;
  onKeep: () => void;
  onCancel: () => void;
}

const MESSAGE = {
  starting: 'Your voice stays on this device',
  download: 'Getting speech ready, just this once',
  blocked: Platform.OS === 'web' ? 'Notes can’t use the microphone. Allow it in the address bar.' : 'Notes can’t use the microphone. Allow it in Settings.',
  failed: 'Dictation stopped. Try again.',
} as const;

/** What the format bar becomes while Notes listens: ✕, your voice, the time, ✓. */
export function ListeningBar({ onKeep, onCancel, size }: Omit<VoiceControls, 'onStart'> & { size?: number }) {
  const phase = useVoicePhase();
  const { colors } = useTheme();
  const message = phase === 'off' || phase === 'listening' || phase === 'finishing' ? null : MESSAGE[phase];
  const problem = phase === 'blocked' || phase === 'failed';
  const button = { surface: 'none', size, circle: size } as const;
  return (
    <View style={{ flex: 1, flexDirection: 'row', alignItems: 'center', gap: 8, paddingHorizontal: 4 }}>
      <IconButton icon={X} label={problem ? 'Close' : 'Throw away what I said'} {...button} onPress={onCancel} />
      {message ? (
        <RNText
          accessibilityLiveRegion="polite"
          maxFontSizeMultiplier={1.2}
          numberOfLines={2}
          onPress={phase === 'blocked' && Platform.OS !== 'web' ? () => void Linking.openSettings() : undefined}
          className="flex-1 text-sm text-muted-foreground"
        >
          {message}
        </RNText>
      ) : (
        <VoiceWave />
      )}
      {phase === 'starting' || phase === 'download' ? (
        <View style={{ width: 40, alignItems: 'center' }}>
          <ActivityIndicator size="small" color={colors.tint} />
        </View>
      ) : null}
      {message ? null : (
        <>
          <Clock />
          <IconButton icon={Check} label="Keep what I said" variant="accent" size={size} circle={size} onPress={onKeep} />
        </>
      )}
    </View>
  );
}

function Clock() {
  // Kept in state: worked out while drawing, React would reuse the first answer.
  const [seconds, setSeconds] = useState(0);
  useEffect(() => {
    const timer = setInterval(() => setSeconds(Math.max(0, Math.floor((Date.now() - voiceStartedAt()) / 1000))), 250);
    return () => clearInterval(timer);
  }, []);
  return (
    <RNText maxFontSizeMultiplier={1.2} className="text-sm text-muted-foreground" style={{ fontVariant: ['tabular-nums'] }}>
      {`${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`}
    </RNText>
  );
}
