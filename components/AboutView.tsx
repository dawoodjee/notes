import React from 'react';
import { Image, Linking, ScrollView, Text as RNText, View } from 'react-native';
import Constants from 'expo-constants';
import { ExternalLink, X } from 'lucide-react-native';
import { IconButton } from './IconButton';
import { SettingsGroup, SettingsRow, SettingsHeader } from '@/components/ui/settings-group';
import { Icon } from '@/components/ui/icon';
import { ABOUT, versionFrom } from '@/lib/about';
import { useTheme } from '@/contexts/ThemeContext';
import { logIssue } from '@/lib/errors/issueLog';

/** The version this build was made from: app.json's, via expo-constants. */
export const appVersion = (): string => versionFrom(Constants.expoConfig);

/** The smile on its own, in the splash screen's two inks: no icon tile around it. */
const SMILE = {
  light: require('@/assets/images/smile-light.png'),
  dark: require('@/assets/images/smile-dark.png'),
};

const open = (url: string) =>
  void Linking.openURL(url).catch((err) => logIssue('app:open-link', "Couldn't open the link", err));

/** The app's stage, in the same pill wherever it appears; grey in a menu. */
export function StagePill({ muted = false }: { muted?: boolean }) {
  return (
    <View className={`rounded-full px-2 py-0.5 ${muted ? 'bg-foreground/10' : 'bg-tint/15'}`}>
      <RNText
        className={`text-xs ${muted ? 'font-medium text-muted-foreground' : 'font-semibold text-tint'}`}
      >
        {ABOUT.stage}
      </RNText>
    </View>
  );
}

/**
 * About, opened from the version row in a menu. It shares Settings' sheet but
 * isn't a page of it, so it closes with an X, back to where you were (Adam,
 * 2026-12-23: "back shouldnt land in settings. we dont open it from settings").
 */
export function AboutView({ onClose }: { onClose: () => void }) {
  const version = appVersion();
  const { scheme } = useTheme();
  return (
    <>
      <SettingsHeader
        title="About"
        right={<IconButton icon={X} label="Close" onPress={onClose} />}
      />

      <ScrollView className="flex-1 px-5 pt-6 bg-background">
        <View className="items-center mb-8 px-4">
          <Image
            source={SMILE[scheme]}
            resizeMode="contain"
            accessibilityIgnoresInvertColors
            style={{ width: 96, height: 40 }}
          />
          {/* The name alone is centred under the smile: equal room on both
              sides, and the pill lives inside the right one, so it can't push
              the name over. (Hanging it off the name with `left-full` worked
              on web only; on the phone the pill was invisible.) */}
          <View className="mt-4 flex-row items-center self-stretch">
            <View className="flex-1" />
            <RNText className="text-xl font-semibold text-foreground">{ABOUT.name}</RNText>
            {/* The gap goes inside: padding on this side alone would unbalance
                the two halves. */}
            <View className="flex-1 items-start">
              <View className="pl-2">
                <StagePill />
              </View>
            </View>
          </View>
          {version ? (
            <RNText className="text-sm text-muted-foreground mt-1">Version {version}</RNText>
          ) : null}
          <RNText className="text-base text-foreground text-center mt-4 leading-[22px]">
            {ABOUT.oneLiner}
          </RNText>
        </View>

        <SettingsGroup>
          {ABOUT.links.map((link) => (
            <SettingsRow
              key={link.url}
              label={link.label}
              sublabel={link.url.replace(/^https:\/\//, '')}
              onPress={() => open(link.url)}
              right={<Icon as={ExternalLink} className="text-muted-foreground/60 w-4 h-4" />}
            />
          ))}
        </SettingsGroup>

        <View className="h-8" />
      </ScrollView>
    </>
  );
}
