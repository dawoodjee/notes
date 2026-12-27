/**
 * Whether listening here keeps the sound on the device.
 *
 * Asked before every start, because the library doesn't refuse by itself: on an
 * iPhone without the language it listens through Apple's servers instead, and
 * on Android 12 and older through Google's. Then there is no microphone button.
 */
export function onDeviceOnly(d: { os: string; version?: number; supportsOnDevice: boolean }): boolean {
  if (!d.supportsOnDevice) return false;
  return d.os === 'ios' || (d.os === 'android' && (d.version ?? 0) >= 33);
}

/**
 * What an Android error means to the person, or null when it means nothing.
 * After ✓ or ✕ the recogniser may "fail" just because it was closed.
 */
export function realTrouble(error: string, asked: boolean): 'not-allowed' | 'failed' | null {
  if (asked || error === 'no-speech' || error === 'speech-timeout' || error === 'aborted') return null;
  return error === 'not-allowed' ? 'not-allowed' : 'failed';
}
