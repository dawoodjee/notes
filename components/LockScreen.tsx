import React, { useEffect, useRef, useState } from 'react';
import { View } from 'react-native';
import { Lock } from 'lucide-react-native';
import { AuthButton } from '@/components/auth/AuthButton';
import { StepText, StepTitle } from '@/components/auth/Step';
import { Icon } from '@/components/ui/icon';
import { useVault } from '@/contexts/VaultContext';
import { getUnlockLabels } from '@/lib/auth/deviceAuth';
import { guard, logIssue } from '@/lib/errors/issueLog';

/**
 * What replaced the PIN pad.
 *
 * There is nothing to type: the prompt is the OS's own, so it accepts Face ID,
 * Touch ID, a fingerprint, or the device passcode -- whatever this device
 * actually has. The button exists only for the case where the user dismissed
 * that prompt and wants it back; the prompt itself is raised automatically on
 * mount, so the common path is glance-and-in with no taps at all.
 */
export function LockScreen() {
  const { unlock } = useVault();
  const [busy, setBusy] = useState(true);
  const [phrase, setPhrase] = useState<string | null>(null);
  const attempted = useRef(false);

  useEffect(() => {
    let cancelled = false;
    void getUnlockLabels()
      .catch((err) => {
        logIssue('app:unlock', "Couldn't read the unlock options", err);
        return null;
      })
      .then((l) => {
        if (!cancelled && l) setPhrase(l.phrase);
      });
    return () => {
      cancelled = true;
    };
  }, []);

  const attempt = React.useCallback(async () => {
    setBusy(true);
    try {
      await unlock();
    } finally {
      setBusy(false);
    }
  }, [unlock]);

  // Once per mount, not once per render. Without the ref, a re-render while
  // the OS prompt is already up would stack a second prompt on top of it --
  // which on iOS cancels the first and reads to the user as a flicker.
  useEffect(() => {
    if (attempted.current) return;
    attempted.current = true;
    void guard('app:unlock', "Couldn't unlock", attempt);
  }, [attempt]);

  return (
    <View className="flex-1 items-center justify-center px-8 bg-background">
      <View className="w-16 h-16 rounded-full bg-muted items-center justify-center mb-6">
        <Icon as={Lock} className="w-7 h-7 text-muted-foreground" />
      </View>

      <StepTitle center>Notes are locked</StepTitle>
      {/* Empty until the device has been asked what it offers. Rendering a
          guess first and correcting it a frame later is worse than a beat of
          nothing, because the guess is wrong on one platform or the other. */}
      <StepText center className="mb-8 min-h-[21px]">
        {phrase ? `Unlock with ${phrase}.` : ''}
      </StepText>

      <AuthButton
        label={busy ? 'Waiting…' : 'Unlock'}
        onPress={() => void guard('app:unlock', "Couldn't unlock", attempt)}
        disabled={busy}
        className="w-full max-w-xs"
      />
    </View>
  );
}
