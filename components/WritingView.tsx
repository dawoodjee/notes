import React from 'react';
import { ScrollView, View } from 'react-native';
import { Type } from 'lucide-react-native';

import {
  SettingsGroup,
  SettingsRow,
  SettingsSubHeader,
  SettingsToggle,
} from '@/components/ui/settings-group';
import { saveWriting, useWriting } from '@/lib/settings/useWriting';

/** Settings > Writing: how a note's text is set. Synced to every device. */
export function WritingView({ onBack }: { onBack: () => void }) {
  const { blockSpacing } = useWriting();
  return (
    <>
      <SettingsSubHeader title="Writing" onBack={onBack} />

      <ScrollView className="flex-1 px-5 pt-4 bg-background">
        <SettingsGroup footnote="A little room under each heading and list. Nothing is added to the note itself.">
          <SettingsRow
            label="Space after headings and lists"
            right={
              <SettingsToggle
                label="Space after headings and lists"
                value={blockSpacing}
                onChange={(next) => saveWriting({ blockSpacing: next })}
              />
            }
          />
        </SettingsGroup>

        <SettingsGroup caption="Coming soon">
          <SettingsRow icon={Type} label="Fonts" disabled />
        </SettingsGroup>

        <View className="h-8" />
      </ScrollView>
    </>
  );
}
