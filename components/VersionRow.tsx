import React from 'react';
import { Text as RNText } from 'react-native';
import Svg, { Path } from 'react-native-svg';

import { MenuItem } from '@/components/ui/menu';
import { useTheme } from '@/contexts/ThemeContext';
import { ABOUT, nameAndVersion } from '@/lib/about';
import { StagePill, appVersion } from './AboutView';
import { MENU_ROW, MenuIcon } from './AppMenu';

/**
 * "Notes 0.3.3 Beta", the last of the app's own rows in a menu. Opens About.
 * All in grey, pill included: it informs, and shouldn't compete with the rows
 * that do things (Adam, 2026-12-23).
 *
 * A function and not a component, for the reason `menuRow` is one: the menu
 * has to find a MenuItem among its direct children.
 */
export function versionRow(onPress: () => void, badgeColumn = false) {
  const version = appVersion();
  return (
    <MenuItem
      key="about"
      textValue={`About ${nameAndVersion(version)} ${ABOUT.stage}`}
      onPress={onPress}
      className={MENU_ROW}
    >
      <MenuIcon badgeColumn={badgeColumn}>
        <SmileMark />
      </MenuIcon>
      <RNText className="text-base text-muted-foreground">{nameAndVersion(version)}</RNText>
      <StagePill muted />
    </MenuItem>
  );
}

/** The icon's smile, redrawn for this size: the pencil smile's thin, tapering
 *  line all but vanishes at 18 pixels, so this one is a rounder, heavier stroke. */
function SmileMark() {
  const { colors } = useTheme();
  return (
    <Svg width={18} height={18} viewBox="0 0 24 24">
      <Path
        d="M3 10.5C8 17 16 16.5 21 8.5"
        fill="none"
        stroke={colors.mutedForeground}
        strokeWidth={2.6}
        strokeLinecap="round"
      />
    </Svg>
  );
}
