import { useEffect } from 'react';
import { AppState } from 'react-native';

import { useAuth } from '@/contexts/AuthContext';
import { useVault } from '@/contexts/VaultContext';
import { addTime, opened, secondsToCount } from '@/lib/counts/diary';
import { inUse } from '@/lib/counts/inUse';
import { countsEnabled, openDiary, sendIfDue } from '@/lib/counts/keep';
import { changeDiary, markUsed } from '@/lib/counts/store';

/** Long enough that opening the app has finished with the network. */
const AFTER_OPENING_MS = 4000;
const LOOK_EVERY_MS = 60_000;

/** Draws nothing. Keeps the diary while the app is open (lib/counts/diary.ts). */
export function CountsKeeper() {
  const { isLoading } = useAuth();
  const { lockSettings } = useVault();
  const locks = lockSettings.enabled;

  useEffect(() => {
    // Until the session is known, "sync" in the message would be a guess.
    if (!countsEnabled || isLoading) return;
    let lastLook = Date.now();
    let wasInUse = inUse();
    let soon: ReturnType<typeof setTimeout> | undefined;

    const look = () => {
      const now = Date.now();
      const seconds = secondsToCount(lastLook, now, wasInUse);
      lastLook = now;
      wasInUse = inUse();
      changeDiary((d) => addTime(d, new Date(now), seconds));
    };

    const arrive = () => {
      void openDiary().then(() => {
        changeDiary((d) => opened(d, new Date()));
        if (locks) markUsed('lock');
      });
      clearTimeout(soon);
      soon = setTimeout(() => void sendIfDue(), AFTER_OPENING_MS);
    };

    arrive();
    const timer = setInterval(look, LOOK_EVERY_MS);
    const subscription = AppState.addEventListener('change', (state) => {
      look();
      if (state === 'active') arrive();
    });
    return () => {
      clearTimeout(soon);
      clearInterval(timer);
      subscription.remove();
    };
  }, [isLoading, locks]);

  return null;
}
