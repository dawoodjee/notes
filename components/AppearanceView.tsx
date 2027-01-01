import { editorCopy as copy } from '@/lib/settings/editorCopy';
import React from 'react';
import { ScrollView, View } from 'react-native';
import { Check, Moon } from 'lucide-react-native';
import {
  SettingsGroup,
  SettingsToggle,
  SettingsRow,
  SettingsSegmented,
  SettingsSubHeader,
} from '@/components/ui/settings-group';
import { Icon } from '@/components/ui/icon';
import { APP_THEMES, useTheme } from '@/contexts/ThemeContext';
import type { ThemePreference } from '@/contexts/ThemeContext';
import {
  themeFor,
  type AvailableTheme,
  type ThemeChoice,
  type ThemeScope,
} from '@/lib/theme/themeChoice';

const DARK_MODE_OPTIONS: { label: string; value: ThemePreference }[] = [
  { label: 'Device', value: 'system' },
  { label: 'Light', value: 'light' },
  { label: 'Dark', value: 'dark' },
];

const SCOPE_OPTIONS: { label: string; value: ThemeScope }[] = [
  { label: 'Everywhere', value: 'all' },
  { label: 'Web', value: 'web' },
  { label: 'Mobile', value: 'mobile' },
];

/** What the choice comes to: "Web: Moss. Mobile apps: Minimal." */
function themeSummary(choice: ThemeChoice): string {
  const label = (theme: AvailableTheme) => APP_THEMES.find((t) => t.value === theme)?.label;
  return `Web: ${label(themeFor(choice, 'web'))}. Mobile apps: ${label(themeFor(choice, 'mobile'))}.`;
}

/**
 * Settings -> Appearance.
 *
 * TAKES THE PREFERENCE AS PROPS RATHER THAN CALLING useTheme(), for the same
 * reason SecurityView takes its lock settings as props: gluestack's <Modal>
 * hoists its children to an overlay root mounted above every provider in
 * app/_layout.tsx, so a context hook called in here finds nothing and throws.
 * Props survive the hoist because they're bound when the element is created,
 * in the normal tree.
 */
export function AppearanceView({
  onBack,
  preference,
  setPreference,
  themeChoice,
  setThemeChoice,
}: {
  onBack: () => void;
  preference: ThemePreference;
  setPreference: (next: ThemePreference) => Promise<void>;
  themeChoice: ThemeChoice;
  setThemeChoice: (next: ThemeChoice) => Promise<void>;
}) {
  const { midnight } = useTheme();
  const hour = (h: number) => new Date(2000, 0, 1, h).toLocaleTimeString(undefined, { hour: 'numeric', minute: '2-digit' });
  return (
    <>
      <SettingsSubHeader title="Appearance" onBack={onBack} />

      <ScrollView className="flex-1 px-5 pt-4 bg-background">
        {/* "Dark Mode", not "Theme". This control has only ever chosen between
            a light and a dark FACE; the group below chooses which light and
            which dark you get. They are independent, and naming them both
            "Theme" was what made that hard to see. */}
        <SettingsGroup footnote="“Device” follows your device’s own setting.">
          <SettingsRow
            label="Dark Mode"
            right={
              <SettingsSegmented
                options={DARK_MODE_OPTIONS}
                value={preference}
                onChange={(next) => void setPreference(next)}
              />
            }
          />
        </SettingsGroup>

        <SettingsGroup>
          <SettingsRow label={copy.automatic} sublabel={hour(21) + ' – ' + hour(6)}
            right={<SettingsToggle label={copy.automatic} value={midnight.auto} onChange={auto => midnight.update({ auto })} />} />
          <SettingsRow label={copy.moon}
            right={<SettingsToggle label={copy.moon} value={midnight.icon} onChange={icon => midnight.update({ icon })} />} />
        </SettingsGroup>
        <SettingsGroup caption="Theme">
          {APP_THEMES.filter((t) => t.available).map((t) => (
            <SettingsRow
              key={t.value}
              icon={t.icon}
              label={t.label}
              sublabel={t.blurb}
              onPress={() => {
                if (midnight.active) midnight.toggle();
                void setThemeChoice({ ...themeChoice, theme: t.value as AvailableTheme });
              }}
              right={
                !midnight.active && themeChoice.theme === t.value ? (
                  <Icon as={Check} className="w-5 h-5 text-tint" />
                ) : (
                  // Something, or the row draws its own ">" and looks like it
                  // opens a page. Tapping it just picks the theme.
                  <View className="w-5 h-5" />
                )
              }
            />
          ))}
          <SettingsRow label={copy.midnight} icon={Moon} onPress={midnight.toggle}
            right={midnight.active ? <Icon as={Check} className="w-5 h-5 text-tint" /> : <View />} />
          <SettingsRow
            label="Apply"
            sublabel={themeSummary(themeChoice)}
            right={
              <SettingsSegmented
                options={SCOPE_OPTIONS}
                value={themeChoice.scope}
                onChange={(scope) => void setThemeChoice({ ...themeChoice, scope })}
              />
            }
          />
        </SettingsGroup>

        {/* Below, so they don't push "Apply" off the screen. */}
        <SettingsGroup caption="Coming soon">
          {APP_THEMES.filter((t) => !t.available).map((t) => (
            <SettingsRow key={t.value} icon={t.icon} label={t.label} sublabel={t.blurb} disabled />
          ))}
        </SettingsGroup>

        <View className="h-8" />
      </ScrollView>
    </>
  );
}
