import { Platform } from 'react-native';

import { onDeviceOnly, realTrouble } from './onDevice';
import { NotAllowed, type Recogniser } from './ears';
import { standIn } from './standIn';

type Library = typeof import('expo-speech-recognition');
/** Loaded on use: a native module that is missing would stop the app at startup. */
const library = () => (require('expo-speech-recognition') as Library).ExpoSpeechRecognitionModule;

/** A recogniser that is broken says nothing at all: no error, no end. */
const READY_MS = 8000;

/** Google's recogniser on the phone itself, Android 13 and newer. */
const google: Recogniser = {
  async readiness(lang) {
    const speech = library();
    if (!onDeviceOnly({ os: 'android', version: Number(Platform.Version), supportsOnDevice: speech.supportsOnDeviceRecognition() })) return 'no';
    const { installedLocales, locales } = await speech.getSupportedLocales({});
    const same = (l: string) => l.replace('_', '-').toLowerCase() === lang.toLowerCase();
    if (installedLocales.some(same)) return 'ready';
    // Some phones don't list languages at all. Then asking is the only way to know.
    return locales.some(same) || !locales.length ? 'download' : 'no';
  },

  async download(lang) {
    await library().androidTriggerOfflineModelDownload({ locale: lang });
  },

  async listen(lang, ears) {
    const speech = library();
    const answer = await speech.requestMicrophonePermissionsAsync();
    if (!answer.granted) throw new NotAllowed('The microphone was refused');

    let open = true;
    let began = false;
    /** ✓ or ✕ was pressed. */
    let asked = false;
    let failure: { reason: 'not-allowed' | 'failed'; error: Error } | null = null;
    /** Called when the phone is ready to hear, or when it turns out it won't be. */
    let settle: (err?: Error) => void = () => {};
    const ready = new Promise<void>((resolve, reject) => {
      const late = setTimeout(() => settle(new Error('The recogniser never became ready')), READY_MS);
      settle = (err) => {
        clearTimeout(late);
        if (err) reject(err);
        else resolve();
      };
    });
    const subs = [
      speech.addListener('start', () => settle()),
      speech.addListener('result', (e) => open && ears.onWords(e.results[0]?.transcript ?? '', e.isFinal)),
      speech.addListener('volumechange', (e) => ears.onLevel(Math.max(0, Math.min(1, e.value / 10)))),
      speech.addListener('error', (e) => {
        const reason = realTrouble(e.error, asked);
        if (reason) failure = { reason, error: new Error(`${e.error}: ${e.message}`) };
      }),
      speech.addListener('end', () => close()),
    ];
    const close = () => {
      if (!open) return;
      open = false;
      for (const sub of subs) sub.remove();
      if (began) return ears.onEnd(failure?.reason ?? 'done', failure?.error);
      settle(failure?.reason === 'not-allowed' ? new NotAllowed(failure.error.message) : (failure?.error ?? new Error('It ended before it was ready')));
    };
    try {
      speech.start({
        lang,
        interimResults: true,
        continuous: true,
        requiresOnDeviceRecognition: true,
        addsPunctuation: true,
        maxAlternatives: 1,
        volumeChangeEventOptions: { enabled: true, intervalMillis: 80 },
      });
      await ready;
    } catch (err) {
      if (open) speech.abort();
      close();
      throw err;
    }
    began = true;
    return {
      stop: () => {
        asked = true;
        speech.stop();
      },
      abort: () => {
        asked = true;
        speech.abort();
        close();
      },
    };
  },
};

export const recogniser: Recogniser = standIn ?? google;
