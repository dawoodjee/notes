import React from 'react';
import { Text as RNText, View } from 'react-native';
import { CircleCheck, MoreHorizontal, UserRound } from 'lucide-react-native';

import { Pressable } from '@/components/ui/pressable';
import { Icon } from '@/components/ui/icon';
import { MenuItem, MenuSeparator } from '@/components/ui/menu';
import { useAuth } from '@/contexts/AuthContext';
import { useProfile } from '@/lib/auth/useProfile';
import { getInitials } from '@/lib/auth/initials';
import { AppMenu, MENU_ROW, menuRow } from './AppMenu';
import { IconButton, SURFACE } from './IconButton';
import { useAccountMenu } from './useAccountMenu';

/**
 * The note list's menu. Two forms:
 *
 *   phone         your initials. Account first, as the Apple ID card leads iOS
 *                 Settings, then Select Notes and Settings.
 *   iPad and web  a ⋯ button holding only Select Notes. Settings and Sync &
 *                 Devices are on the note's own menu there (NoteEditorPane).
 */
export interface AvatarMenuTriggerProps {
  className?: string;
  variant?: 'avatar' | 'overflow';
  /** Enter multi-select mode. */
  onSelectNotes?: () => void;
}

export default function AvatarMenuTrigger({
  className,
  variant = 'avatar',
  onSelectNotes,
}: AvatarMenuTriggerProps) {
  const { session } = useAuth();
  const { profile } = useProfile();
  const isLoggedIn = !!session;
  // Signed out there is no badge to line up with, so the icons sit as usual.
  const badgeColumn = variant === 'avatar' && isLoggedIn;
  const account = useAccountMenu(undefined, badgeColumn);

  const initials = isLoggedIn ? getInitials(profile?.full_name, profile?.username, session.user.email) : '';
  // The same fallback order as the initials, so the badge and the name agree.
  const displayName = profile?.full_name?.trim() || profile?.username || session?.user.email || '';

  const selectRow = onSelectNotes
    ? menuRow({
        key: 'select-notes',
        label: 'Select Notes',
        icon: CircleCheck,
        badgeColumn,
        onPress: onSelectNotes,
      })
    : null;

  if (variant === 'overflow') {
    return (
      <AppMenu
        placement="bottom right"
        trigger={({ ...triggerProps }) => (
          <IconButton {...triggerProps} icon={MoreHorizontal} label="List options" />
        )}
      >
        {selectRow}
      </AppMenu>
    );
  }

  return (
    <>
      <AppMenu
        placement="bottom right"
        trigger={({ ...triggerProps }) => (
          // Not an IconButton: it says who you are rather than naming an action.
          // It takes that system's size, so it lines up with the real ones.
          <Pressable
            {...triggerProps}
            style={{ width: SURFACE, height: SURFACE }}
            className={`rounded-full items-center justify-center border ${
              isLoggedIn ? 'bg-foreground/10 border-transparent' : 'bg-transparent border-border'
            } ${className ?? ''}`}
            accessibilityLabel="Account and settings"
          >
            {isLoggedIn ? (
              // Fixed-size letters: the circle can't grow with them, and the
              // full name is one tap away in the menu.
              <RNText allowFontScaling={false} className="text-xs font-bold text-foreground">
                {initials}
              </RNText>
            ) : (
              <Icon as={UserRound} className="text-muted-foreground w-5 h-5" />
            )}
          </Pressable>
        )}
      >
        {isLoggedIn ? (
          <MenuItem
            key="account"
            textValue={displayName}
            onPress={account.openAccount}
            className={MENU_ROW}
          >
            <View className="w-9 h-9 rounded-full items-center justify-center bg-foreground/10">
              <RNText allowFontScaling={false} className="text-xs font-bold text-foreground">
                {initials}
              </RNText>
            </View>
            <View className="flex-1 max-w-[220px]">
              <RNText numberOfLines={1} className="text-base font-semibold text-foreground">
                {displayName}
              </RNText>
              <RNText numberOfLines={1} className="text-[13px] text-muted-foreground">
                Sync & Devices
              </RNText>
            </View>
          </MenuItem>
        ) : (
          account.syncRow
        )}
        <MenuSeparator key="sep-account" />
        {selectRow}
        {selectRow ? <MenuSeparator key="sep-select" /> : null}
        {account.settingsRow}
        {account.aboutRow}
      </AppMenu>
      {account.dialogs}
    </>
  );
}
