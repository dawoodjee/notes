import React, { useState } from 'react';
import {
  ActivityIndicator,
  Platform,
  Pressable,
  ScrollView,
  Text as RNText,
  View,
} from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { AlertTriangle, ChevronDown, ChevronRight } from 'lucide-react-native';
import { Icon } from '@/components/ui/icon';
import { useTheme } from '@/contexts/ThemeContext';
import { SIGN_IN_WIDTH } from '@/lib/layout/sheetShape';
import { useEditorChrome } from '@/lib/layout/useEditorChrome';
import { DOWNLOAD_FAILED } from '@/lib/powersync/download';
import { NO_STORAGE } from '@/lib/pwa/noStorage';

/**
 * What the app shows when the vault or the database refuses to open.
 *
 * This screen exists because its absence was itself the bug. A rejection in
 * VaultContext's boot left `status` at 'loading' forever, and 'loading'
 * rendered an empty white View -- so a recoverable database problem was
 * indistinguishable from a crashed app, a hung Metro connection, or a dead
 * simulator. Nothing on screen, nothing to report, nothing to try.
 *
 * Two deliberate choices:
 *
 *   The raw error is shown, behind a disclosure. Not a friendly paraphrase --
 *   the paraphrase is the part that loses the information you actually need,
 *   and this is a notes app being debugged by the person who wrote it.
 *
 *   Reset is destructive and says so plainly, without softening. Notes that
 *   belong to an account come back on the next sync; notes written before
 *   signing in exist nowhere else and will not.
 *
 * ── AND WHY IT IS NO LONGER A DEAD END (2026-08-22) ───────────────────────
 *
 * It used to offer exactly one action, and that action deleted notes. Adam's
 * call: this screen "should never be seen by the user, there has to be a way
 * through it". Two changes follow from that.
 *
 * The first is that the non-destructive option now comes FIRST and is the
 * prominent one. Most of what fails here is transient, and an error page whose
 * only exit is destructive gets taken by people who did not need to lose
 * anything.
 *
 * The second is not in this file at all: web no longer arrives here in the
 * normal case. It used to be structurally guaranteed to -- no keychain, no
 * native SQLite -- so the error screen WAS the web app. See
 * lib/crypto/secureStorage.web.ts and lib/powersync/openDatabase.web.ts.
 */
export function BootFailureScreen({
  error,
  onRetry,
  onReset,
}: {
  error: string | null;
  onRetry: () => Promise<void>;
  onReset: () => Promise<void>;
}) {
  const { colors } = useTheme();
  const phone = useEditorChrome() === 'phone';
  const [showDetail, setShowDetail] = useState(false);
  const [confirming, setConfirming] = useState(false);
  const [resetting, setResetting] = useState(false);
  const [retrying, setRetrying] = useState(false);

  const handleRetry = async () => {
    setRetrying(true);
    try {
      await onRetry();
    } finally {
      setRetrying(false);
    }
  };

  /**
   * Web only, and genuinely different from Try again rather than a duplicate
   * of it: a retry re-runs app code inside a JavaScript context that is
   * already in whatever state broke it, while a reload re-fetches the bundle
   * and the wasm with it. When the failure is a half-loaded asset -- the most
   * likely web failure now that the database is wa-sqlite -- only the second
   * one can help.
   */
  // Never answered, rather than failed: on web, nearly always another Notes
  // window still holding the database (lib/powersync/openDatabase.web.ts).
  const waiting = Platform.OS === 'web' && /timed out/i.test(error ?? '');
  const notDownloaded = (error ?? '').startsWith(DOWNLOAD_FAILED);
  const noStorage = (error ?? '').startsWith(NO_STORAGE);
  const steps = noStorage
    ? []
    : notDownloaded
      ? ['Check your internet connection.', 'Choose Try again.']
      : [
          'Close any other Notes tabs or windows.',
          'Choose Try again.',
          'Still stuck? Quit this app or browser completely, then open Notes again.',
        ];

  const canReload = Platform.OS === 'web' && typeof window !== 'undefined';

  const handleReset = async () => {
    setResetting(true);
    try {
      await onReset();
    } finally {
      setResetting(false);
    }
  };

  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: colors.background }}>
      {/* One readable column in the middle on iPad and web, as the sign-in
          steps have. On a phone the limit never bites. */}
      <ScrollView
        className="flex-1"
        contentContainerStyle={{
          flexGrow: 1,
          justifyContent: phone ? 'flex-start' : 'center',
          width: '100%',
          maxWidth: SIGN_IN_WIDTH + 48,
          alignSelf: 'center',
          paddingHorizontal: 24,
          paddingVertical: 40,
        }}
      >
        <View className="flex-row items-center mb-4">
          <Icon as={AlertTriangle} className="text-amber-500 w-6 h-6 mr-2" />
          <RNText className="text-xl font-bold text-foreground">{noStorage ? 'This window can’t keep notes' : 'Notes couldn’t start'}</RNText>
        </View>

        {waiting || notDownloaded || noStorage ? (
          <View className="mb-6 gap-2">
            <RNText className="text-sm text-muted-foreground leading-5">
              {noStorage
                ? 'Private windows don’t let websites store anything. Open Notes in a normal window instead.'
                : notDownloaded
                  ? `${DOWNLOAD_FAILED}. Nothing has been deleted.`
                  : 'Another Notes window may still be using your notes. Nothing has been deleted.'}
            </RNText>
            {steps.map((step, i) => (
              <View key={step} className="flex-row">
                <RNText className="text-sm text-foreground leading-5 w-5">{i + 1}.</RNText>
                <RNText className="text-sm text-foreground leading-5 flex-1">{step}</RNText>
              </View>
            ))}
          </View>
        ) : (
          <RNText className="text-sm text-muted-foreground leading-5 mb-6">
            The local database didn’t open. Your notes are still encrypted and the server still
            can’t read them — this is a problem with the copy on this device.
          </RNText>
        )}

        {/* A second try can't give a private window storage. Reloading is still
            there for a browser that refused by accident. */}
        {noStorage ? null : (
          <Pressable
            accessibilityRole="button"
            onPress={handleRetry}
            disabled={retrying}
            className="py-3.5 rounded-full bg-tint-fill/20 items-center active:opacity-80 disabled:opacity-50 mb-3"
          >
            {retrying ? (
              <ActivityIndicator />
            ) : (
              <RNText className="text-sm font-semibold text-foreground">Try again</RNText>
            )}
          </Pressable>
        )}

        {canReload ? (
          <Pressable
            accessibilityRole="button"
            onPress={() => window.location.reload()}
            className="py-3.5 rounded-full bg-foreground/10 items-center active:opacity-60 mb-3"
          >
            <RNText className="text-sm font-medium text-foreground">Reload the page</RNText>
          </Pressable>
        ) : null}

        {/* Reset is in here, not beside the others: it can delete notes, and it
            is almost never the answer. */}
        {noStorage ? null : (
          <Pressable
            onPress={() => setShowDetail((v) => !v)}
            className="flex-row items-center justify-center py-3 active:opacity-60"
            accessibilityRole="button"
            accessibilityState={{ expanded: showDetail }}
          >
            <Icon
              as={showDetail ? ChevronDown : ChevronRight}
              className="text-muted-foreground w-4 h-4 mr-1"
            />
            <RNText className="text-sm text-muted-foreground">More options</RNText>
          </Pressable>
        )}

        {showDetail ? (
          <>
            <View className="bg-secondary rounded-xl p-3 my-3">
              <RNText className="text-xs text-muted-foreground font-mono leading-[17px]">
                {error ?? 'No error message was captured.'}
              </RNText>
            </View>

            {confirming ? (
              <View className="bg-destructive/10 rounded-2xl p-4 mb-4">
                <RNText className="text-sm text-destructive leading-5 mb-4">
                  This deletes every note stored on this device. Notes synced to your account will
                  come back when you sign in. Notes written before you signed in will not.
                </RNText>
                <Pressable
                  accessibilityRole="button"
                  onPress={handleReset}
                  disabled={resetting}
                  className="py-3 rounded-full bg-destructive items-center active:opacity-80 disabled:opacity-50"
                >
                  {resetting ? (
                    <ActivityIndicator color={colors.background} />
                  ) : (
                    <RNText className="text-sm font-semibold text-background">
                      Delete local data and restart
                    </RNText>
                  )}
                </Pressable>
                <Pressable onPress={() => setConfirming(false)} className="items-center py-3">
                  <RNText className="text-sm text-muted-foreground">Cancel</RNText>
                </Pressable>
              </View>
            ) : (
              <Pressable
                accessibilityRole="button"
                onPress={() => setConfirming(true)}
                className="py-3.5 rounded-full bg-foreground/10 items-center active:opacity-60"
              >
                <RNText className="text-sm font-medium text-foreground">Reset this device</RNText>
              </Pressable>
            )}
          </>
        ) : null}
      </ScrollView>
    </SafeAreaView>
  );
}
