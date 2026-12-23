import React from 'react';
import { ActivityIndicator, Text as RNText, View } from 'react-native';
import { Pressable } from '@/components/ui/pressable';
import { useTheme } from '@/contexts/ThemeContext';

/**
 * The one button the sign-in flow and its key screens use.
 *
 * Before, each screen drew its own: the sign-in sheet's buttons were 44pt
 * with 14pt text, the recovery-code screens used a black `bg-primary`, and the
 * secondary actions were text of three different sizes. One component is how
 * they stay the same -- the same reason KeyStepScreen exists.
 *
 *   primary      the theme's accent, the single main action on a screen
 *   secondary    outlined, an alternative of equal standing (Google, Resend)
 *   quiet        text only, a way out or a less common path
 *   destructive  red, only for an action that erases something
 *
 * Primary is the theme's solid `tint-button`: stronger than the 20% tint used
 * for selection, which read as dim on these sheets. Text stays the normal
 * colour, at least 4.5:1 on it (tests/palette.test.ts).
 *
 * 48pt tall for the filled ones: above the 44pt minimum touch target with room
 * for 17pt text, the iOS body size.
 */
export type AuthButtonVariant = 'primary' | 'secondary' | 'quiet' | 'destructive';

export function AuthButton({
  label,
  onPress,
  variant = 'primary',
  disabled,
  busy,
  icon,
  accessibilityLabel,
  className = '',
}: {
  label: string;
  onPress: () => void;
  variant?: AuthButtonVariant;
  disabled?: boolean;
  busy?: boolean;
  /** Drawn before the label, e.g. the Google mark. */
  icon?: React.ReactNode;
  accessibilityLabel?: string;
  /** Outer spacing only (margins); the look comes from the variant. */
  className?: string;
}) {
  const { colors } = useTheme();
  const inactive = disabled || busy;

  const shell =
    variant === 'primary'
      ? 'h-12 rounded-xl bg-tint-button active:opacity-80'
      : variant === 'destructive'
        ? 'h-12 rounded-xl bg-destructive active:opacity-80'
        : variant === 'secondary'
          ? 'h-12 rounded-xl border border-border bg-background active:bg-secondary'
          : 'min-h-11 rounded-xl active:opacity-60';

  const text =
    variant === 'primary'
      ? 'text-[17px] font-semibold text-foreground'
      : variant === 'destructive'
      ? 'text-[17px] font-semibold text-background'
      : variant === 'secondary'
        ? 'text-[17px] font-semibold text-foreground'
        : 'text-[15px] text-muted-foreground';

  return (
    <Pressable
      onPress={onPress}
      disabled={inactive}
      accessibilityRole="button"
      accessibilityLabel={accessibilityLabel ?? label}
      accessibilityState={{ disabled: !!inactive, busy: !!busy }}
      className={`${shell} items-center justify-center px-4 ${inactive ? 'opacity-50' : ''} ${className}`}
    >
      {busy ? (
        <ActivityIndicator
          color={variant === 'destructive' ? colors.background : undefined}
        />
      ) : (
        <View className="flex-row items-center gap-2.5">
          {icon}
          <RNText className={text}>{label}</RNText>
        </View>
      )}
    </Pressable>
  );
}
