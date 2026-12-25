import React, { useEffect, useMemo, useState } from 'react';
import { Pressable, Text as RNText, View } from 'react-native';

import { cardFor } from '@/lib/counts/diary';
import { answer, countsEnabled } from '@/lib/counts/keep';
import { changeDiary, useDiary } from '@/lib/counts/store';
import { CountsMessage } from './CountsMessage';

/**
 * The one question, under the last note. Never over anything, and ignoring it
 * is an answer for a while: three days, then a month's rest (lib/counts/diary.ts).
 */
export function CountsCard({ hasWritten, hidden }: { hasWritten: boolean; hidden: boolean }) {
  const diary = useDiary();
  const [showsMessage, setShowsMessage] = useState(false);
  const card = useMemo(
    () => (countsEnabled && diary && !hidden ? cardFor(diary, new Date(), hasWritten) : null),
    [diary, hidden, hasWritten]
  );
  // Remember that today was one of its days.
  useEffect(() => {
    if (card?.show) changeDiary((d) => cardFor(d, new Date(), true).diary);
  }, [card]);

  if (!diary || !card?.show) return null;
  return (
    <View className="mt-4 mb-2 rounded-2xl border border-border/60 px-4 pt-3 pb-1">
      <RNText className="text-sm text-muted-foreground leading-5">
        Share weekly counts to help improve Notes? Never who you are or what you write.
      </RNText>
      {showsMessage ? (
        <View className="mt-3">
          <CountsMessage diary={diary} />
        </View>
      ) : null}
      <View className="flex-row flex-wrap items-center justify-between">
        <Choice label={showsMessage ? 'Hide' : 'What’s sent'} onPress={() => setShowsMessage((s) => !s)} />
        <View className="flex-row gap-4">
          <Choice label="No thanks" onPress={() => answer('no')} />
          <Choice label="Share" strong onPress={() => answer('yes')} />
        </View>
      </View>
    </View>
  );
}

function Choice({ label, strong, onPress }: { label: string; strong?: boolean; onPress: () => void }) {
  return (
    <Pressable
      onPress={onPress}
      accessibilityRole="button"
      className="min-h-11 justify-center active:opacity-60 web:hover:opacity-70"
    >
      <RNText className={`text-sm ${strong ? 'font-semibold text-tint' : 'text-muted-foreground'}`}>{label}</RNText>
    </Pressable>
  );
}
