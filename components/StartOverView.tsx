import React, { useState } from 'react';
import { Text, TextInput, View } from 'react-native';
import { StepText, StepTitle } from '@/components/auth/Step';
import { AuthButton } from '@/components/auth/AuthButton';
import { PendingAdoption } from '@/lib/crypto/adoption';
import { logIssue } from '@/lib/errors/issueLog';

const CONFIRM_WORD = 'ERASE';

/**
 * The last resort on the unlock screen: no recovery code, and no device that
 * can still read the account.
 *
 * The wording states every consequence before the button can be pressed,
 * because one of them reaches past this device: other devices still signed in
 * lose their copies at their next sync (Adam's call, 2026-12-08 -- those notes
 * can't be decrypted without the code anyway). Typing a word rather than a
 * second "Are you sure?" tap, since a tap is exactly what a hurried user gives
 * without reading.
 */
export function StartOverView({
  pending,
  onBack,
}: {
  pending: PendingAdoption;
  onBack: () => void;
}) {
  const [typed, setTyped] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const ready = typed.trim().toUpperCase() === CONFIRM_WORD && !busy;

  async function startOver() {
    setBusy(true);
    setError(null);
    try {
      await pending.startOver();
    } catch (err) {
      logIssue('app:account', "Couldn't start over", err);
      setError("Couldn't erase the account's notes. Nothing was changed. Check your connection and try again.");
      setBusy(false);
    }
  }

  return (
    <View>
      <StepTitle>Start over</StepTitle>
      <StepText className="mb-3">
        Without the recovery code or a signed-in device, nobody can unlock this account&apos;s notes.
      </StepText>
      <View className="mb-6 gap-1.5">
        <StepText className="">• Erases this account&apos;s notes and folders, on the server and your other devices.</StepText>
        <StepText className="">• Keeps the notes on this device.</StepText>
        <StepText className="">• Gives you a new recovery code.</StepText>
      </View>

      <StepText className="mb-2">Type {CONFIRM_WORD} to confirm.</StepText>
      <TextInput
        value={typed}
        onChangeText={setTyped}
        autoCapitalize="characters"
        autoCorrect={false}
        editable={!busy}
        accessibilityLabel={`Type ${CONFIRM_WORD} to confirm`}
        className="h-12 rounded-2xl border border-border focus:border-tint px-4 text-base text-foreground mb-4 web:outline-none"
      />

      {error ? <Text className="text-sm text-destructive mb-4">{error}</Text> : null}

      <AuthButton
        variant="destructive"
        label="Erase and start over"
        onPress={() => void startOver()}
        disabled={!ready}
        busy={busy}
      />

      <AuthButton variant="quiet" label="Back" onPress={onBack} disabled={busy} className="mt-2" />
    </View>
  );
}
