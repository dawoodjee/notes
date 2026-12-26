import React from 'react';
import { ScrollView, View } from 'react-native';

import { SettingsGroup, SettingsRow, SettingsSubHeader, SettingsToggle } from '@/components/ui/settings-group';
import { thisWeekHere } from '@/lib/counts/diary';
import { answer } from '@/lib/counts/keep';
import { useDiary } from '@/lib/counts/store';
import { CountsMessage } from './CountsMessage';

/** Settings > Data > Weekly counts: the switch, and the message itself. */
export function CountsView({ onBack }: { onBack: () => void }) {
  const diary = useDiary();
  const isOn = diary?.choice === 'yes';
  const here = diary && thisWeekHere(diary, new Date());
  return (
    <>
      <SettingsSubHeader title="Weekly counts" onBack={onBack} />
      <ScrollView className="flex-1 px-5 pt-4 bg-background">
        <SettingsGroup
          footnote={
            isOn
              ? 'Turning this off erases what this device kept. Counts already added stay, because nobody can tell which were yours.'
              : 'Shows whether Notes works for people, without showing who they are. Only for this device.'
          }
        >
          <SettingsRow
            label="Share weekly counts"
            sublabel="No name, no ID, nothing you wrote."
            right={
              <SettingsToggle
                label="Share weekly counts"
                value={isOn}
                disabled={!diary}
                onChange={(next) => answer(next ? 'yes' : 'no')}
              />
            }
          />
        </SettingsGroup>

        {here ? (
          <SettingsGroup
            caption="This week on this device"
            footnote="Exact, and only for you to see. What's sent is a rough range."
          >
            <SettingsRow label="Days opened" value={here.days} />
            <SettingsRow label="Time in Notes" value={here.time} />
            <SettingsRow label="Used" sublabel={here.used} />
          </SettingsGroup>
        ) : null}

        {diary ? (
          <SettingsGroup caption={diary.last ? 'The last one sent' : 'What would be sent'}>
            <View className="px-4 py-3">
              <CountsMessage diary={diary} />
            </View>
          </SettingsGroup>
        ) : null}
        <View className="h-8" />
      </ScrollView>
    </>
  );
}
