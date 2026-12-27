import type { Recogniser } from './ears';

/**
 * A made-up speaker, only in builds made with EXPO_PUBLIC_VOICE_STANDIN=1.
 * Simulators have no recogniser, and the bar and the words still have to be
 * looked at there. Metro bakes the flag in, so a release holds `null`.
 */
const SCRIPT: [string, boolean][] = [
  ['Um so we', false],
  ['So we leave on', false],
  ['So we leave on Friday.', true],
  ['New line', false],
  ['New line. Bullet pack the chargers', false],
  ['New line. Bullet pack the chargers, next book the taxi.', true],
];

const script: Recogniser = {
  readiness: async () => 'ready',
  download: async () => {},
  async listen(_lang, ears) {
    let i = 0;
    const words = setInterval(() => {
      if (i < SCRIPT.length) ears.onWords(...SCRIPT[i++]);
    }, 900);
    const level = setInterval(() => ears.onLevel(0.2 + 0.7 * Math.abs(Math.sin(Date.now() / 260))), 80);
    const end = () => {
      clearInterval(words);
      clearInterval(level);
      ears.onEnd('done');
    };
    return { stop: end, abort: end };
  },
};

export const standIn: Recogniser | null = process.env.EXPO_PUBLIC_VOICE_STANDIN === '1' ? script : null;
