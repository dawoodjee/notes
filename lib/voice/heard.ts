/** What was heard so far. `guess` may still change, `sure` won't. */
export interface Heard {
  sure: string[];
  guess: string;
}
export const nothingHeard: Heard = { sure: [], guess: '' };

const wordsIn = (s: string) => s.toLowerCase().match(/[\p{L}\p{N}']+/gu) ?? [];

/**
 * After a pause the iPhone sometimes starts over with the next sentence, with
 * no final result for the last one. Then the new guess is shorter and shares
 * nothing with the old: keep the old words, or they would vanish mid-sentence.
 */
function startsOver(old: string, next: string): boolean {
  const before = wordsIn(old);
  const now = wordsIn(next);
  if (before.length < 3 || now.length * 2 > before.length) return false;
  return !now.some((w, i) => before[i] === w);
}

export function hear(h: Heard, text: string, final: boolean): Heard {
  const said = text.trim();
  const last = h.sure[h.sure.length - 1];
  if (final) {
    const words = said || h.guess;
    return { sure: words && !(words === last && !h.guess) ? [...h.sure, words] : h.sure, guess: '' };
  }
  if (said === last && !h.guess) return h;
  if (startsOver(h.guess, said)) return { sure: [...h.sure, h.guess], guess: said };
  return { ...h, guess: said };
}
