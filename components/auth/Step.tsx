import React from 'react';
import { Text as RNText, View } from 'react-native';
import { AuthButton } from './AuthButton';

/** The heading and body text of every sign-in, key and confirmation screen. */
export function StepTitle({ children, center }: { children: React.ReactNode; center?: boolean }) {
  return (
    <RNText
      accessibilityRole="header"
      className={`text-[22px] font-bold text-foreground mb-2 ${center ? 'text-center' : ''}`}
    >
      {children}
    </RNText>
  );
}

export function StepText({
  children,
  center,
  className = 'mb-6',
}: {
  children: React.ReactNode;
  center?: boolean;
  /** Outer spacing only. */
  className?: string;
}) {
  return (
    <RNText
      className={`text-[15px] leading-[21px] text-muted-foreground ${center ? 'text-center' : ''} ${className}`}
    >
      {children}
    </RNText>
  );
}

/** Instructions as short numbered steps, one action each, never a paragraph. */
export function StepList({ steps }: { steps: string[] }) {
  return (
    <View className="gap-3 mt-2 mb-6">
      {steps.map((step, i) => (
        <View key={step} className="flex-row gap-3" accessible accessibilityLabel={`${i + 1}. ${step}`}>
          <View className="w-6 h-6 rounded-full bg-tint-fill/20 items-center justify-center">
            <RNText className="text-[13px] font-semibold text-foreground">{i + 1}</RNText>
          </View>
          <RNText className="flex-1 text-[15px] leading-6 text-foreground">{step}</RNText>
        </View>
      ))}
    </View>
  );
}

/**
 * "Are you sure?", shown in place of a sheet's contents rather than as a
 * second box on top. It is also the only kind that works everywhere: React
 * Native's Alert does nothing in a browser, so a confirmation built on it
 * looks like a dead button there.
 */
export function ConfirmStep({
  title,
  message,
  confirmLabel,
  onConfirm,
  onCancel,
}: {
  title: string;
  message: string;
  confirmLabel: string;
  onConfirm: () => void;
  onCancel: () => void;
}) {
  return (
    <View accessibilityLiveRegion="polite">
      <StepTitle>{title}</StepTitle>
      <StepText>{message}</StepText>
      <AuthButton variant="destructive" label={confirmLabel} onPress={onConfirm} className="mb-2" />
      <AuthButton variant="quiet" label="Cancel" onPress={onCancel} />
    </View>
  );
}
