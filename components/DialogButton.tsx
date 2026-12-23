import React from 'react';
import { Text as RNText } from 'react-native';

import { PressableScale } from './PressableScale';

const TONES = {
  plain: { shell: 'bg-foreground/10', text: 'text-foreground font-medium' },
  primary: { shell: 'bg-primary', text: 'text-primary-foreground font-semibold' },
  destructive: { shell: 'bg-destructive', text: 'text-background font-semibold' },
};

/**
 * A button at the bottom of a small dialog, sharing the row equally with the
 * one beside it. The app's one grey for a plain button and its one red for
 * deleting, so two dialogs can't disagree on what "Delete" looks like.
 */
export function DialogButton({
  label,
  tone = 'plain',
  disabled = false,
  onPress,
}: {
  label: string;
  tone?: keyof typeof TONES;
  disabled?: boolean;
  onPress: () => void;
}) {
  const { shell, text } = TONES[tone];
  return (
    <PressableScale
      onPress={onPress}
      disabled={disabled}
      containerStyle={{ flex: 1, opacity: disabled ? 0.5 : 1 }}
      style={{ minHeight: 48 }}
      className={`rounded-full items-center justify-center ${shell}`}
      accessibilityRole="button"
      accessibilityLabel={label}
    >
      <RNText className={text}>{label}</RNText>
    </PressableScale>
  );
}
