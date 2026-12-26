import React, { useCallback, useState, useSyncExternalStore } from 'react';
import { Pressable, Text, View } from 'react-native';
import { StepText, StepTitle } from '@/components/auth/Step';
import { AuthButton } from '@/components/auth/AuthButton';
import * as Haptics from 'expo-haptics';
import { LegacyRecoveryCodeInput, RecoveryCodeInput } from '@/components/RecoveryCodeView';
import { KeyStepScreen } from '@/components/KeyStepScreen';
import { LinkRequestView } from '@/components/LinkRequestView';
import { StartOverView } from '@/components/StartOverView';
import { getPendingAdoption, subscribePendingAdoption } from '@/lib/crypto/adoption';
import {
  RECOVERY_WORDS,
  WrongRecoveryCodeError,
  isWellFormedRecoveryCode,
  resolveRecoveryFormat,
} from '@/lib/crypto/keys';
import { logIssue } from '@/lib/errors/issueLog';
import { isStorageFull } from '@/lib/errors/storageFull';

export function usePendingAdoption() {
  return useSyncExternalStore(subscribePendingAdoption, getPendingAdoption, getPendingAdoption);
}

const LEAVE_MESSAGE =
  "Your notes stay on this device. You won't be able to read this account's notes here until you enter the recovery code.";

/**
 * Shown when this device signs into an account whose notes were encrypted on
 * a different device.
 *
 * The device cannot simply be handed the key: the account's key lives on the
 * server wrapped under the recovery code, and nothing else can unwrap it. So
 * this is the one moment the recovery code is genuinely required rather than
 * merely a backup.
 *
 * One step, not two. It used to also ask for this device's PIN, because the
 * adopted key had to be re-wrapped under it. The key is now wrapped under a
 * device key held in the keychain, which is already in memory by this point --
 * so there is nothing left to ask the user for.
 */
export function AdoptKeyScreen() {
  const pending = usePendingAdoption();

  // Which format THIS account's blob was written in, taken from the record
  // that was just fetched -- never assumed. An account claimed before word
  // codes existed has no `format` in its kdf_params, and its owner is holding
  // a 25-character code; showing them twelve word slots would be a screen they
  // could not possibly complete.
  const format = resolveRecoveryFormat(pending?.record.kdfParams);
  const isWords = format === 'words12';

  const [words, setWords] = useState<string[]>(() => Array(RECOVERY_WORDS).fill(''));
  const [legacyCode, setLegacyCode] = useState('');
  const code = isWords ? words.join(' ') : legacyCode;
  const [error, setError] = useState<string>();
  const [busy, setBusy] = useState(false);
  // The code is still the first thing offered; the other two ways in sit
  // beneath it, because the code works with nothing else to hand.
  const [mode, setMode] = useState<'code' | 'link' | 'startOver'>('code');

  const submit = useCallback(async () => {
    if (!pending) return;
    setBusy(true);
    setError(undefined);
    try {
      await pending.complete(code);
    } catch (err) {
      void Haptics.notificationAsync(Haptics.NotificationFeedbackType.Error).catch(() => {});
      setError(
        err instanceof WrongRecoveryCodeError
          ? "That recovery code doesn't match this account."
          : isStorageFull(err)
            ? 'Your storage is full. Free some space, then try again.'
            : 'Could not unlock this account on this device.'
      );
    } finally {
      setBusy(false);
    }
  }, [pending, code]);

  /**
   * Leaving here is not destructive -- no note is touched and no key is
   * written -- but it does mean this device carries on unable to read the
   * account's notes, so the wording says exactly that.
   */
  const onCancel = useCallback(() => {
    if (!pending) return;
    void pending.cancel().catch((err) => logIssue('app:account', "Couldn't cancel signing in", err));
  }, [pending]);

  if (!pending) return null;

  const ready = isWellFormedRecoveryCode(code, format) && !busy;

  if (mode === 'link') {
    return (
      <KeyStepScreen onCancel={onCancel} leaveMessage={LEAVE_MESSAGE}>
        <LinkRequestView pending={pending} onBack={() => setMode('code')} />
      </KeyStepScreen>
    );
  }

  if (mode === 'startOver') {
    return (
      <KeyStepScreen onCancel={onCancel} leaveMessage={LEAVE_MESSAGE}>
        <StartOverView pending={pending} onBack={() => setMode('code')} />
      </KeyStepScreen>
    );
  }

  return (
    // cancelDisabled while busy is load-bearing here specifically: submit()
    // unwraps the account key, calls adoptAccountDataKey, and then rewrites
    // every local note through reEncryptLocalNotes. A sign-out landing
    // mid-rewrite is the one genuinely damaging thing a stray tap on these
    // screens could do.
    <KeyStepScreen onCancel={onCancel} leaveMessage={LEAVE_MESSAGE} cancelDisabled={busy}>
      <StepTitle>Unlock your notes here</StepTitle>
      <StepText>
        Enter your recovery code to read this account&apos;s notes on this device.
      </StepText>

      {isWords ? (
        <RecoveryCodeInput value={words} onChange={setWords} />
      ) : (
        <LegacyRecoveryCodeInput value={legacyCode} onChange={setLegacyCode} />
      )}

      <View className="h-8 justify-center">
        <Text className={`text-sm ${error ? 'text-destructive' : 'text-muted-foreground'}`}>{error ?? ''}</Text>
      </View>

      <AuthButton label="Unlock" onPress={() => void submit()} disabled={!ready} busy={busy} />

      {/* The "Sign out instead" link that used to sit here is gone -- leaving
          is now the X in the header, the same control key setup has. */}
      <AuthButton
        variant="secondary"
        label="Link from a signed-in device"
        onPress={() => setMode('link')}
        disabled={busy}
        className="mt-3"
      />

      <Text className="text-xs text-muted-foreground mt-2">
        No code and no other device? These notes can&apos;t be recovered, but you can start over.
      </Text>
      <Pressable
        onPress={() => setMode('startOver')}
        disabled={busy}
        className="min-h-11 mt-1 items-center justify-center active:opacity-60"
      >
        <Text className="text-[15px] text-destructive">Start over</Text>
      </Pressable>
    </KeyStepScreen>
  );
}
