import React, { useEffect } from 'react';
import { Platform, Pressable, Text, useColorScheme, View } from 'react-native';
import * as SplashScreen from 'expo-splash-screen';
import { PALETTE } from '@/lib/theme/palette';

/**
 * The last fallback: the app itself couldn't be drawn.
 *
 * Plain on purpose. The theme, the sheets and the icons may be what broke, so
 * this uses none of them, only the phone's own light or dark.
 */
export function AppFailed({ onRetry }: { onRetry: () => void }) {
  const colors = PALETTE[useColorScheme() === 'dark' ? 'dark' : 'light'];
  // It may have failed before the splash was taken away.
  useEffect(() => void SplashScreen.hideAsync().catch(() => {}), []);
  const button = {
    paddingVertical: 14,
    paddingHorizontal: 28,
    borderRadius: 999,
    backgroundColor: colors.muted,
  } as const;
  const label = { fontSize: 15, fontWeight: '500', color: colors.foreground } as const;
  return (
    <View
      accessibilityRole="alert"
      style={{ flex: 1, alignItems: 'center', justifyContent: 'center', padding: 32, gap: 12, backgroundColor: colors.background }}
    >
      <Text style={{ fontSize: 20, fontWeight: '600', color: colors.foreground, textAlign: 'center' }}>
        Notes ran into a problem
      </Text>
      <Text style={{ fontSize: 15, lineHeight: 21, color: colors.mutedForeground, textAlign: 'center', maxWidth: 340 }}>
        Your saved notes are still on this device.
      </Text>
      <Pressable accessibilityRole="button" onPress={onRetry} style={[button, { marginTop: 12 }]}>
        <Text style={label}>Try again</Text>
      </Pressable>
      {Platform.OS === 'web' ? (
        <Pressable accessibilityRole="button" onPress={() => window.location.reload()} style={button}>
          <Text style={label}>Reload the page</Text>
        </Pressable>
      ) : null}
    </View>
  );
}
