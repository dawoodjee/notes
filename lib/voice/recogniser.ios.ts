import { requireOptionalNativeModule, type EventSubscription } from 'expo-modules-core';

import { NotAllowed, type Readiness, type Recogniser } from './ears';
import { standIn } from './standIn';

/** modules/voice-listener: Apple's newer recogniser (iOS 26), which only works on the device. */
interface VoiceListener {
  readiness(lang: string): Promise<Readiness>;
  download(lang: string): Promise<void>;
  askForMicrophone(): Promise<boolean>;
  start(lang: string): Promise<void>;
  stop(): Promise<void>;
  abort(): Promise<void>;
  addListener(name: 'words', on: (e: { text: string; final: boolean }) => void): EventSubscription;
  addListener(name: 'level', on: (e: { level: number }) => void): EventSubscription;
  addListener(name: 'end', on: (e: { error?: string }) => void): EventSubscription;
}
const native = requireOptionalNativeModule<VoiceListener>('VoiceListener');

const apple: Recogniser = {
  readiness: async (lang) => (native ? native.readiness(lang) : 'no'),
  download: async (lang) => native?.download(lang),
  async listen(lang, ears) {
    if (!native) throw new Error('No recogniser in this build');
    if (!(await native.askForMicrophone())) throw new NotAllowed('The microphone was refused');
    let open = true;
    const close = (error?: string) => {
      if (!open) return;
      open = false;
      for (const sub of subs) sub.remove();
      ears.onEnd(error ? 'failed' : 'done', error ? new Error(error) : undefined);
    };
    const subs = [
      native.addListener('words', (e) => open && ears.onWords(e.text, e.final)),
      native.addListener('level', (e) => ears.onLevel(e.level)),
      native.addListener('end', (e) => close(e.error)),
    ];
    try {
      await native.start(lang);
    } catch (err) {
      open = false;
      for (const sub of subs) sub.remove();
      throw err;
    }
    return {
      stop: () => void native.stop().catch(() => close()),
      abort: () => {
        void native.abort().catch(() => {});
        close();
      },
    };
  },
};

export const recogniser: Recogniser = standIn ?? apple;
