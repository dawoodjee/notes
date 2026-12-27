import React from 'react';
import { Platform, StyleSheet, View, type ViewStyle } from 'react-native';

const SHOWN: ViewStyle = { display: 'contents' };
/**
 * Not `display: 'none'`: that gives the list no size, and a list without a size
 * forgets where it was scrolled to. This keeps its size and hides it from
 * eyes, fingers and screen readers.
 */
const HIDDEN: ViewStyle = {
  ...StyleSheet.absoluteFillObject,
  opacity: 0,
  ...(Platform.OS === 'web' ? ({ visibility: 'hidden' } as object) : null),
};

/** A screen that stays ready while another one takes its place. */
export function Behind({ hidden, children }: { hidden: boolean; children: React.ReactNode }) {
  return (
    <View
      style={hidden ? HIDDEN : SHOWN}
      pointerEvents={hidden ? 'none' : 'box-none'}
      accessibilityElementsHidden={hidden}
      importantForAccessibility={hidden ? 'no-hide-descendants' : 'auto'}
      aria-hidden={hidden}
    >
      {children}
    </View>
  );
}
