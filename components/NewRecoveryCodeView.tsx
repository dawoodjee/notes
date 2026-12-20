import React, { useMemo, useState } from 'react';
import { View } from 'react-native';
import { StepText, StepTitle } from '@/components/auth/Step';
import { AuthButton } from '@/components/auth/AuthButton';
import { RecoveryCodeView } from '@/components/RecoveryCodeView';
import { replaceRecoveryWrap } from '@/lib/crypto/keyBackup';
import { commitNewRecoveryCode, prepareNewRecoveryCode } from '@/lib/crypto/vault';
import { clearIssue, logIssue } from '@/lib/errors/issueLog';

/**
 * Replace a lost (or exposed) recovery code from a device that can still read
 * the account.
 *
 * The key doesn't change, only the code that unlocks it on a new device, so
 * nothing is re-encrypted and other signed-in devices carry on untouched. The
 * server half is a fingerprint-guarded RPC (replace_recovery_wrap): it updates
 * the wrapping only if the key under it is the one already stored.
 *
 * Nothing is written until the new code has been typed back. Until then the
 * old code keeps working; once the server accepts the new one, the old one
 * opens nothing.
 */
export function NewRecoveryCodeView({ userId, onDone }: { userId: string; onDone: () => void }) {
  const prepared = useMemo(() => prepareNewRecoveryCode(), []);
  const [result, setResult] = useState<'saved' | 'failed' | null>(null);

  async function onConfirmed() {
    try {
      // Server first. If it refuses, this device's copy stays as it was and
      // the old code still works -- the two never disagree.
      await replaceRecoveryWrap(prepared);
      await commitNewRecoveryCode(userId, prepared);
      clearIssue('app:new-recovery-code');
      setResult('saved');
    } catch (err) {
      logIssue('app:new-recovery-code', "Couldn't save the new recovery code", err);
      setResult('failed');
    }
  }

  if (result) {
    return (
      <View className="px-5 pt-6">
        <StepTitle>
          {result === 'saved' ? 'New recovery code saved' : "Couldn't save the new code"}
        </StepTitle>
        <StepText>
          {result === 'saved'
            ? 'Your old code no longer works. Your other devices are unaffected.'
            : 'Nothing changed: your old code still works. Check your connection and try again.'}
        </StepText>
        <AuthButton label="Done" onPress={onDone} />
      </View>
    );
  }

  return (
    <RecoveryCodeView
      code={prepared.code}
      onConfirmed={onConfirmed}
      onCancel={onDone}
      headline="Your new recovery code"
      blurb="It replaces your old code once you confirm it. Write it down somewhere safe: we can’t show it again."
    />
  );
}
