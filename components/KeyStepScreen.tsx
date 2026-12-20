import React, { useState } from 'react';
import { IconButton } from './IconButton';
import { ScrollView, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { X } from 'lucide-react-native';
import { ConfirmStep } from '@/components/auth/Step';
import { HStack } from '@/components/ui/hstack';
import { useEditorChrome } from '@/lib/layout/useEditorChrome';
import { SIGN_IN_WIDTH } from '@/lib/layout/sheetShape';

/**
 * Shared chrome for the two screens that can block the whole app after
 * sign-in: SecureAccountScreen (save a recovery code) and AdoptKeyScreen
 * (enter one). Both sit above the note UI with sync deliberately
 * disconnected, so until the user finishes -- or leaves -- nothing else in
 * the app is reachable.
 *
 * WHY THIS IS SHARED RATHER THAN COPIED. The two screens used to disagree
 * about how you leave: adoption offered a "Sign out instead" text link, and
 * key setup offered nothing at all, so the only way off it was force-quitting
 * the app. Two screens with the same job and the same blocking behaviour
 * should not have two different answers to "how do I get out of this", and
 * the reliable way to keep them the same is to give them one implementation
 * rather than two that currently match.
 *
 * The X and its padding are lifted from app/enable-sync.tsx's header on
 * purpose. That sheet is where the user was moments earlier, so reusing its
 * exact close control means the gesture they just learned still works.
 */
export function KeyStepScreen({
  onCancel,
  leaveMessage,
  cancelDisabled,
  children,
}: {
  onCancel: () => void;
  /**
   * What leaving means, asked before `onCancel` runs. Per screen, because the
   * consequence differs. Left out, the X leaves at once.
   */
  leaveMessage?: string;
  /**
   * Set while the step is committing. Not cosmetic -- see the call sites:
   * completing either step runs irreversible key work (uploading the account
   * key, or adopting one and re-encrypting every local note), and a sign-out
   * landing in the middle of that is the one genuinely damaging thing a stray
   * tap here could do.
   */
  cancelDisabled?: boolean;
  children: React.ReactNode;
}) {
  const phone = useEditorChrome() === 'phone';
  const [leaving, setLeaving] = useState(false);

  return (
    // style={{ flex: 1 }}, NOT className="flex-1". NativeWind's className does
    // not reach this component -- it is react-native-safe-area-context's, not
    // a styled primitive -- so the class is silently dropped, the container
    // gets no flex, and `justify-center` inside it centres against zero
    // height: the headline and the code scroll off the top of the screen while
    // the button still shows. Caught on the Pixel, not in review. Every other
    // SafeAreaView here does the same thing (NotesLayout, enable-sync).
    //
    // edges={['top']} matters too: KeyStepOverlay renders this inside an
    // `absolute inset-0` View (app/_layout.tsx), which is full-bleed under the
    // notch. The bodies below don't care because they're vertically centred,
    // but an X pinned to the top would sit under the status bar without this.
    <SafeAreaView style={{ flex: 1 }} edges={['top']}>
      <HStack className="justify-end px-4 py-3">
        <IconButton
          icon={X}
          label={leaveMessage ? 'Sign out and leave setup' : 'Close'}
          disabled={cancelDisabled}
          onPress={leaveMessage ? () => setLeaving(true) : onCancel}
        />
      </HStack>

      {/* The centring wrapper lives here rather than in each screen -- it was
          copy-pasted in three places before this. */}
      {/* One readable column on iPad and web; on a phone the limit never bites. */}
      <ScrollView
        className="flex-1"
        contentContainerStyle={{
          flexGrow: 1,
          // At the top on a phone, so the words, the suggestions and the button
          // all fit above the keyboard.
          justifyContent: phone ? 'flex-start' : 'center',
          paddingTop: phone ? 16 : 0,
          width: '100%',
          maxWidth: SIGN_IN_WIDTH + 64,
          alignSelf: 'center',
          paddingHorizontal: 32,
          paddingBottom: 24,
        }}
        keyboardShouldPersistTaps="handled"
        automaticallyAdjustKeyboardInsets
      >
        {leaving && leaveMessage ? (
          <ConfirmStep
            title="Sign out of this account?"
            message={leaveMessage}
            confirmLabel="Sign Out"
            onConfirm={onCancel}
            onCancel={() => setLeaving(false)}
          />
        ) : null}
        {/* Hidden, not removed: a link code being shown has a server request
            behind it, and cancelling should come back to the same one. */}
        <View style={leaving ? { display: 'none' } : null}>{children}</View>
      </ScrollView>
    </SafeAreaView>
  );
}
