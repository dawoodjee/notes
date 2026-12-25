import React, { useState } from 'react';
import { useRouter } from 'expo-router';
import { CloudOff, MonitorSmartphone, Settings } from 'lucide-react-native';

import { useAuth } from '@/contexts/AuthContext';
import { SheetBoundary } from './SheetBoundary';
import ManageAccountDialog from './ManageAccountDialog';
import { menuRow } from './AppMenu';
import SettingsDialog from './SettingsDialog';
import { versionRow } from './VersionRow';

/**
 * Settings, Sync & Devices and the version, for any menu that offers them: the phone's badge
 * menu and the note menu on iPad and web. Render `dialogs` beside the menu, not
 * in it, because the menu is gone by the time a dialog shows.
 *
 * `onOpen` runs first: the note menu uses it to put the keyboard away, which
 * would otherwise stay up and cover half the sheet. `badgeColumn` is for the
 * menu that leads with the account badge (MenuIcon in AppMenu.tsx).
 */
export function useAccountMenu(onOpen?: () => void, badgeColumn = false) {
  const router = useRouter();
  const { session } = useAuth();
  const [showing, setShowing] = useState<'settings' | 'account' | null>(null);
  const [settingsPage, setSettingsPage] = useState<'root' | 'about'>('root');
  const isLoggedIn = !!session;

  const openAccount = () => {
    onOpen?.();
    if (isLoggedIn) setShowing('account');
    else router.push('/enable-sync');
  };

  const openSettings = (page: 'root' | 'about') => {
    onOpen?.();
    setSettingsPage(page);
    setShowing('settings');
  };

  const settingsRow = menuRow({
    key: 'settings',
    label: 'Settings',
    icon: Settings,
    badgeColumn,
    onPress: () => openSettings('root'),
  });
  const aboutRow = versionRow(() => openSettings('about'), badgeColumn);

  // Signed out, only the crossed-out cloud is red: the state, as iCloud draws
  // it, rather than circular arrows, which read as "syncing now".
  const syncRow = isLoggedIn
    ? menuRow({
        key: 'account',
        label: 'Sync & Devices',
        icon: MonitorSmartphone,
        onPress: openAccount,
      })
    : menuRow({
        key: 'account',
        label: 'Sync',
        icon: CloudOff,
        iconClassName: 'text-destructive',
        onPress: openAccount,
      });

  const dialogs = (
    <>
      <SheetBoundary part="settings" title="Settings couldn’t be shown" isOpen={showing === 'settings'} onClose={() => setShowing(null)}>
        <SettingsDialog isOpen={showing === 'settings'} onClose={() => setShowing(null)} startAt={settingsPage} />
      </SheetBoundary>
      {isLoggedIn ? (
        <SheetBoundary part="account sheet" title="Sync & Devices couldn’t be shown" isOpen={showing === 'account'} onClose={() => setShowing(null)}>
          <ManageAccountDialog isOpen={showing === 'account'} onClose={() => setShowing(null)} />
        </SheetBoundary>
      ) : null}
    </>
  );

  return { settingsRow, syncRow, aboutRow, openAccount, dialogs };
}
