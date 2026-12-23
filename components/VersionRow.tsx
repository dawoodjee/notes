import React from 'react';
import { Text as RNText } from 'react-native';
import Svg, { Path } from 'react-native-svg';

import { MenuItem } from '@/components/ui/menu';
import { useTheme } from '@/contexts/ThemeContext';
import { ABOUT, nameAndVersion } from '@/lib/about';
import { SMILE_PATH } from '@/lib/qr/brandedQr';
import { StagePill, appVersion } from './AboutView';
import { MENU_ROW } from './AppMenu';

/**
 * "Notes 0.3.3 Beta", the last of the app's own rows in a menu. Opens About.
 *
 * A function and not a component, for the reason `menuRow` is one: the menu
 * has to find a MenuItem among its direct children.
 */
export function versionRow(onPress: () => void) {
  const version = appVersion();
  return (
    <MenuItem
      key="about"
      textValue={`About ${nameAndVersion(version)} ${ABOUT.stage}`}
      onPress={onPress}
      className={MENU_ROW}
    >
      <SmileMark />
      <RNText className="text-base text-foreground">
        {ABOUT.name}
        {version ? <RNText className="text-muted-foreground"> {version}</RNText> : null}
      </RNText>
      <StagePill />
    </MenuItem>
  );
}

/** The icon's pencil smile, sized and coloured like the icons above it. */
function SmileMark() {
  const { colors } = useTheme();
  return (
    <Svg width={18} height={18} viewBox="153 131 727 727">
      <Path d={SMILE_PATH} fill={colors.mutedForeground} />
    </Svg>
  );
}
