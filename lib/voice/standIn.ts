import type { Recogniser } from './ears';

/**
 * A made-up speaker, only in builds made with EXPO_PUBLIC_VOICE_STANDIN=1.
 * Simulators have no recogniser, and the bar and the words still have to be
 * looked at there. All of it is inside the condition, so that Metro, which
 * bakes the flag in, leaves it out of a real build.
 */
export const standIn: Recogniser | null =
  process.env.EXPO_PUBLIC_VOICE_STANDIN === '1'
    ? ((): Recogniser => {
        const lines: [string, boolean][] = [
          ['Um so we', false],
          ['So we leave on', false],
          ['So we leave on Friday.', true],
          ['New line', false],
          ['New line. Bullet pack the chargers', false],
          ['New line. Bullet pack the chargers, next book the taxi.', true],
        ];
        return {
          readiness: async () => 'ready',
          download: async () => {},
          async listen(_lang, ears) {
            let i = 0;
            const words = setInterval(() => {
              if (i < lines.length) ears.onWords(...lines[i++]);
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
      })()
    : null;
