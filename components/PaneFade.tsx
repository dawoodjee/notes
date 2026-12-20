import React from 'react';
import { Platform, View, type ViewStyle } from 'react-native';

import { useTheme } from '@/contexts/ThemeContext';
import { PALETTE } from '@/lib/theme/palette';

const HEIGHT = 320;

/**
 * The folder pane's soft fade: the theme's own colour at the top, gone into the
 * list grey below. Apple Notes tints this pane too, from the wallpaper.
 *
 * React Native draws CSS gradients itself (the property is still named
 * `experimental_`), so this needs no gradient library.
 */
export function PaneFade() {
  const { scheme, tint } = useTheme();
  const fade = `linear-gradient(to bottom, ${tint.tintFade}, ${PALETTE[scheme].secondary})`;
  return (
    <View
      pointerEvents="none"
      style={[
        { position: 'absolute', top: 0, left: 0, right: 0, height: HEIGHT },
        (Platform.OS === 'web'
          ? { backgroundImage: fade }
          : { experimental_backgroundImage: fade }) as ViewStyle,
      ]}
    />
  );
}
