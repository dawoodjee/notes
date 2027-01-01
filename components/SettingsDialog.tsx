import { editorCopy } from '@/lib/settings/editorCopy';
import React, { useEffect, useState } from 'react';
import { IconButton } from './IconButton';
import { ScrollView, Text as RNText, View } from 'react-native';
import { useOverlay } from '@/lib/layout/useOverlay';
import { AppSheet } from './AppSheet';
import { useInstallPrompt } from '@/lib/pwa/install';
import { Pressable } from '@/components/ui/pressable';
import { Icon } from '@/components/ui/icon';
import { ChevronDown, ChevronRight, Database, Download, Palette, PenLine, Settings as SettingsIcon, ShieldCheck, Wrench, X } from 'lucide-react-native';
import { getPowerSync, isPowerSyncReady } from '@/lib/powersync/db';
import {
  SettingsGroup,
  SettingsHeader,
  SettingsRow,
  SettingsSubHeader,
} from '@/components/ui/settings-group';
import { SecurityView } from '@/components/SecurityView';
import { EndpointsView } from '@/components/EndpointsView';
import { AppearanceView } from '@/components/AppearanceView';
import { AboutView } from '@/components/AboutView';
import { WritingView } from '@/components/WritingView';
import { CountsView } from '@/components/CountsView';
import { DataView, DeleteAccountView, ExportView, ImportView } from '@/components/DataView';
import { useVault } from '@/contexts/VaultContext';
import { useTheme } from '@/contexts/ThemeContext';
import { guard, logIssue } from '@/lib/errors/issueLog';
import { groupIssues } from '@/lib/errors/issueGroups';

export interface SettingsDialogProps {
  isOpen: boolean;
  onClose: () => void;
  /** The page it opens on. About closes, rather than leading back to Settings. */
  startAt?: 'root' | 'about';
}

interface SyncIssueRow {
  id: string;
  note_id: string;
  message: string;
  occurred_at: string;
}

/** One kind of issue: its name and how many, and the messages once opened. */
function IssueKind({ title, issues }: { title: string; issues: SyncIssueRow[] }) {
  const [open, setOpen] = useState(false);
  return (
    <View>
      <Pressable
        onPress={() => setOpen((was) => !was)}
        className="flex-row items-center px-4 min-h-12 active:opacity-60"
        accessibilityRole="button"
        accessibilityState={{ expanded: open }}
        accessibilityLabel={`${title}, ${issues.length} ${issues.length === 1 ? 'issue' : 'issues'}`}
      >
        <RNText className="text-base text-foreground flex-1">{title}</RNText>
        <RNText className="text-base text-muted-foreground mr-2">{issues.length}</RNText>
        <Icon as={open ? ChevronDown : ChevronRight} className="text-muted-foreground w-4 h-4" />
      </Pressable>
      {open
        ? issues.map((issue) => (
            <RNText key={issue.id} className="text-sm text-muted-foreground px-4 pb-3">
              {issue.message}
            </RNText>
          ))
        : null}
    </View>
  );
}

function AdvancedView({ onBack }: { onBack: () => void }) {
  const [issues, setIssues] = useState<SyncIssueRow[]>([]);

  useEffect(() => {
    // Settings can open while the database is closed (web, locked): no list
    // to show then, and getPowerSync() would throw out of this effect.
    if (!isPowerSyncReady()) return;
    const abortController = new AbortController();
    getPowerSync().watch(
      'SELECT id, note_id, message, occurred_at FROM sync_issues ORDER BY occurred_at DESC',
      [],
      {
        onResult: (result) => setIssues(result.array as unknown as SyncIssueRow[]),
        onError: (err) => logIssue('app:issues-watch', "Couldn't read the issue list", err),
      },
      { signal: abortController.signal }
    );
    return () => abortController.abort();
  }, []);

  const handleClear = () =>
    guard('app:issues-clear', "Couldn't clear the issue list", () =>
      getPowerSync().execute('DELETE FROM sync_issues')
    );

  return (
    <>
      <SettingsSubHeader title="Advanced" onBack={onBack} />

      <ScrollView className="flex-1 px-5 pt-4 bg-background">
        <SettingsGroup caption="Issues">
          {issues.length === 0 ? (
            <SettingsRow label="Everything looks good" />
          ) : (
            groupIssues(issues).map((group) => <IssueKind key={group.title} {...group} />)
          )}
        </SettingsGroup>

        {issues.length > 0 && (
          <Pressable
            onPress={handleClear}
            accessibilityRole="button"
            className="py-3.5 rounded-full bg-foreground/10 items-center active:opacity-60"
          >
            <RNText className="text-sm font-medium text-foreground">Clear</RNText>
          </Pressable>
        )}

        <View className="h-8" />
      </ScrollView>
    </>
  );
}

export default function SettingsDialog({ isOpen, onClose, startAt = 'root' }: SettingsDialogProps) {
  const [picked, setView] = useState<
    'root' | 'about' | 'writing' | 'advanced' | 'security' | 'endpoints' | 'appearance' | 'data' | 'export' | 'import' | 'counts' | 'deleteAccount' | null
  >(null);
  const view = picked ?? startAt;
  /**
   * Read here and handed down as props.
   *
   * This USED to be mandatory: the Gluestack `Modal` hoisted everything below
   * it to an overlay root above the providers, so these hooks threw inside.
   * On the native sheet (12.5) they no longer would — it renders inline and
   * reparents natively. The props are kept anyway, because the sub-views are
   * now testable without a provider and because rewiring five screens to prove
   * a point is not what this stage is for. New sheets can read context
   * directly.
   */
  const { lockSettings, updateLockSettings } = useVault();
  const install = useInstallPrompt();
  const { preference, setPreference, themeChoice, setThemeChoice } = useTheme();

  const handleClose = () => {
    setView(null);
    onClose();
  };
  useOverlay(isOpen, handleClose);

  return (
    <AppSheet
      isOpen={isOpen}
      onClose={handleClose}
      // Back steps out of a sub-view first, like the on-screen back arrow; from
      // the top level it closes Settings.
      onRequestClose={() => (view === 'root' || view === 'about' ? handleClose() : setView('root'))}
      fitContent
    >
      <View className="flex-1">
        {view === 'root' ? (
          <>
            <SettingsHeader
              title="Settings"
              icon={SettingsIcon}
              right={
                // Not ModalCloseButton: that closes through the modal's own
                // context and would skip handleClose, leaving the settings view
                // parked on a sub-screen the next time it opens. Same reasoning
                // as the X in ManageAccountDialog.
                <IconButton icon={X} label="Close" onPress={handleClose} />
              }
            />

            {/* A plain ScrollView rather than ModalBody: ModalBody is itself a
                ScrollView whose className maps to its own style, so its
                padding and gaps never reach the content container. */}
            <ScrollView className="flex-1 px-5 pt-4 bg-background">
              <SettingsGroup>
                <SettingsRow
                  icon={Palette}
                  label="Appearance"
                  onPress={() => setView('appearance')}
                />
                <SettingsRow icon={PenLine} label={editorCopy.editor} onPress={() => setView('writing')} />
                <SettingsRow
                  icon={ShieldCheck}
                  label="Security"
                  onPress={() => setView('security')}
                />
                <SettingsRow icon={Database} label="Data" onPress={() => setView('data')} />
                <SettingsRow icon={Wrench} label="Advanced" onPress={() => setView('advanced')} />
              </SettingsGroup>

              {/*
                Only when the browser has actually offered an install.

                `canInstall` is false on native, false once installed, and false
                in any browser that has not fired `beforeinstallprompt` -- which
                includes iOS Safari, where installing is a manual Share-sheet
                action the page cannot trigger. A permanently visible "Install"
                row that does nothing on a third of devices is worse than no row,
                so this appears only when pressing it will genuinely open the
                browser's dialog.
              */}
              {install.canInstall ? (
                <SettingsGroup
                  caption="This browser"
                  footnote="Keeps your notes available offline."
                >
                  <SettingsRow
                    icon={Download}
                    label="Install Notes"
                    onPress={() => void install.promptInstall()}
                  />
                </SettingsGroup>
              ) : null}

              <View className="h-8" />
            </ScrollView>
          </>
        ) : view === 'about' ? (
          <AboutView onClose={handleClose} />
        ) : view === 'writing' ? (
          <WritingView onBack={() => setView('root')} />
        ) : view === 'security' ? (
          <SecurityView
            onBack={() => setView('root')}
            lockSettings={lockSettings}
            updateLockSettings={updateLockSettings}
            onManageEndpoints={() => setView('endpoints')}
          />
        ) : view === 'data' ? (
          <DataView
            onBack={() => setView('root')}
            onExport={() => setView('export')}
            onImport={() => setView('import')}
            onCounts={() => setView('counts')}
            onDeleteAccount={() => setView('deleteAccount')}
          />
        ) : view === 'deleteAccount' ? (
          <DeleteAccountView
            onBack={() => setView('data')}
            onExport={() => setView('export')}
            onRequested={handleClose}
          />
        ) : view === 'export' ? (
          <ExportView onBack={() => setView('data')} />
        ) : view === 'counts' ? (
          <CountsView onBack={() => setView('data')} />
        ) : view === 'import' ? (
          <ImportView onBack={() => setView('data')} />
        ) : view === 'endpoints' ? (
          <EndpointsView onBack={() => setView('security')} />
        ) : view === 'appearance' ? (
          <AppearanceView
            onBack={() => setView('root')}
            preference={preference}
            setPreference={setPreference}
            themeChoice={themeChoice}
            setThemeChoice={setThemeChoice}
          />
        ) : (
          <AdvancedView onBack={() => setView('root')} />
        )}
      </View>
    </AppSheet>
  );
}
