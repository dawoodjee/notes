import React from 'react';
import { Platform, ScrollView, View } from 'react-native';
import { saveEditor, styles, useEditorLocal } from '@/lib/settings/editorLocal';
import { editorCopy } from '@/lib/settings/editorCopy';

import {
  SettingsGroup,
  SettingsRow,
  SettingsSubHeader,
  SettingsToggle,
} from '@/components/ui/settings-group';
import { saveWriting, useWriting } from '@/lib/settings/useWriting';

const IS_WEB = Platform.OS === 'web';

/** Only paragraph spacing is synced. */
export function WritingView({ onBack }: { onBack: () => void }) {
  const { date, style } = useEditorLocal();
  const [choosing, choose] = React.useState(false);
  const { blockSpacing } = useWriting();
  return (
    <>
      <SettingsSubHeader title={editorCopy.editor} onBack={onBack} />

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

        <SettingsGroup>
          <SettingsRow label={editorCopy.date} right={
            <SettingsToggle label={editorCopy.date} value={date} onChange={next => saveEditor({ date: next })} />
          } />
          {/* Only the web draws link styles so far. The iPad's turn is stage 4. */}
          {IS_WEB ? (
            <SettingsRow label={editorCopy.style} value={styles[style as keyof typeof styles]}
              onPress={() => choose(!choosing)} />
          ) : null}
          {choosing && Object.entries(styles).map(([key, label]) => (
            <SettingsRow key={key} label={label} value={key === style ? '✓' : undefined}
              onPress={() => { saveEditor({ style: key }); choose(false); }} />
          ))}
        </SettingsGroup>

        <View className="h-8" />
      </ScrollView>
    </>
  );
}
