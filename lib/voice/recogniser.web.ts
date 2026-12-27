import { NotAllowed, type Ears, type Listening, type Recogniser } from './ears';

/**
 * Chrome 139 and newer can recognise speech on the computer itself
 * (`processLocally`). Older Chrome and Safari send the sound to a server and
 * have no `available()`, so a browser without it has no microphone here.
 */
interface ChromeRecogniser extends EventTarget {
  lang: string;
  continuous: boolean;
  interimResults: boolean;
  processLocally: boolean;
  start(track?: MediaStreamTrack): void;
  stop(): void;
  abort(): void;
}
interface ChromeRecogniserClass {
  new (): ChromeRecogniser;
  available?(o: { langs: string[]; processLocally: true }): Promise<string>;
  install?(o: { langs: string[]; processLocally: true }): Promise<boolean>;
}

const engine = (): ChromeRecogniserClass | undefined => {
  if (typeof window === 'undefined') return undefined;
  const w = window as unknown as Record<string, ChromeRecogniserClass | undefined>;
  return w.SpeechRecognition ?? w.webkitSpeechRecognition;
};
const locally = (lang: string) => ({ langs: [lang], processLocally: true as const });

/**
 * The Chrome version, on a computer. Other browsers built from the same source
 * have `available()` too, but without Google's speech part behind it the whole
 * page crashes when it is called.
 */
function chromeVersion(): string | undefined {
  const data = (navigator as { userAgentData?: { mobile: boolean; brands: { brand: string; version: string }[] } }).userAgentData;
  if (!data || data.mobile) return undefined;
  return data.brands.find((b) => b.brand === 'Google Chrome')?.version;
}

/** The Chrome version being asked. Still there on the next start: the page died asking. */
const ASKING = 'notes:asking-voice';
async function askSafely(ask: () => Promise<string>): Promise<string> {
  const version = chromeVersion();
  if (!version) return 'unavailable';
  try {
    if (localStorage.getItem(ASKING) === version) return 'unavailable';
    localStorage.setItem(ASKING, version);
  } catch {
    // No storage, no way to know next time: better no microphone.
    return 'unavailable';
  }
  const answer = await ask().catch(() => 'unavailable');
  try {
    localStorage.removeItem(ASKING);
  } catch {
    // Then the microphone is missing until Chrome updates. Nothing is lost.
  }
  return answer;
}

/** Loudness from the same microphone track, for the wave. */
function hearLevel(stream: MediaStream, onLevel: (level: number) => void): () => void {
  const audio = new AudioContext();
  const meter = audio.createAnalyser();
  meter.fftSize = 512;
  audio.createMediaStreamSource(stream).connect(meter);
  const samples = new Float32Array(meter.fftSize);
  const timer = setInterval(() => {
    meter.getFloatTimeDomainData(samples);
    const loud = Math.sqrt(samples.reduce((sum, s) => sum + s * s, 0) / samples.length);
    onLevel(Math.min(1, loud * 6));
  }, 80);
  return () => {
    clearInterval(timer);
    void audio.close().catch(() => {});
  };
}

export const recogniser: Recogniser = {
  async readiness(lang) {
    const Engine = engine();
    if (!Engine?.available || !Engine.install || !navigator.mediaDevices) return 'no';
    const status = await askSafely(() => Engine.available!(locally(lang)));
    if (status === 'available') return 'ready';
    return status === 'downloadable' || status === 'downloading' ? 'download' : 'no';
  },

  async download(lang) {
    if (!(await engine()?.install?.(locally(lang)))) throw new Error('Chrome could not fetch the language');
  },

  async listen(lang, ears: Ears): Promise<Listening> {
    const Engine = engine();
    if (!Engine) throw new Error('No recogniser in this browser');
    const stream = await navigator.mediaDevices.getUserMedia({ audio: true }).catch((err) => {
      throw err?.name === 'NotAllowedError' ? new NotAllowed(err.message) : err;
    });
    const stopLevel = hearLevel(stream, ears.onLevel);
    const speech = new Engine();
    speech.lang = lang;
    speech.continuous = true;
    speech.interimResults = true;
    speech.processLocally = true;

    let open = true;
    const close = (reason: 'done' | 'not-allowed' | 'failed', error?: unknown) => {
      if (!open) return;
      open = false;
      stopLevel();
      for (const track of stream.getTracks()) track.stop();
      ears.onEnd(reason, error);
    };
    speech.addEventListener('result', (event) => {
      if (!open) return;
      const { results, resultIndex } = event as Event & {
        resultIndex: number;
        results: ArrayLike<ArrayLike<{ transcript: string }> & { isFinal: boolean }>;
      };
      let guess = '';
      for (let i = resultIndex; i < results.length; i++) {
        if (results[i].isFinal) ears.onWords(results[i][0].transcript, true);
        else guess += results[i][0].transcript;
      }
      if (guess) ears.onWords(guess, false);
    });
    speech.addEventListener('error', (event) => {
      const { error } = event as Event & { error?: string };
      // Silence isn't an error to a person thinking.
      if (error === 'no-speech' || error === 'aborted') return;
      close(error === 'not-allowed' ? 'not-allowed' : 'failed', new Error(`Speech: ${error}`));
    });
    speech.addEventListener('end', () => close('done'));
    try {
      speech.start(stream.getAudioTracks()[0]);
    } catch (err) {
      open = false;
      stopLevel();
      for (const track of stream.getTracks()) track.stop();
      throw err;
    }
    return {
      stop: () => speech.stop(),
      abort: () => {
        speech.abort();
        close('done');
      },
    };
  },
};
