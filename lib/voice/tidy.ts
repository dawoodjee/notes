/**
 * Spoken words into written lines, by plain rules. It runs again over
 * everything said each time the recogniser changes its mind, so it has no
 * memory: the same words always give the same lines.
 *
 * Every rule must leave ordinary sentences alone. "A new line of shoes" is not
 * a command, so each one checks the words around it. When in doubt, the words
 * stay: a wrong word is easy to fix, a missing one is easy to miss.
 */
export type VoiceKind = 'p' | 'h1' | 'ul' | 'ol' | 'checkbox';
export interface VoiceLine {
  kind: VoiceKind;
  text: string;
  /** The capital is ours, not the recogniser's. Mid-sentence it goes again. */
  raised?: true;
}

const FILLERS = new Set(['um', 'umm', 'uh', 'uhm', 'erm', 'er', 'hmm']);
/** Said twice by accident. "had had", "that that" and "very very" are real English. */
const STUTTERS = new Set(['the', 'a', 'an', 'to', 'of', 'and', 'in', 'on', 'i', 'is', 'it', 'we', 'my', 'for', 'with', 'at']);
/** After one of these, "new line", "bullet" or "heading" is a thing, not a command. */
const NAMES_A_THING = new Set(['a', 'an', 'the', 'this', 'that', 'my', 'our', 'your', 'his', 'her', 'their', 'its', 'another', 'every', 'each', 'one', 'any', 'no', 'whole', 'brand', 'first', 'last', 'are', 'is', 'was', 'were', "i'm", "we're"]);
/** "bullet for…", "heading to…": a sentence that happens to start so. */
const CARRIES_ON = new Set(['of', 'to', 'for', 'is', 'are', 'was', 'were', 'has', 'have', 'home', 'back', 'out', 'over', 'into', 'towards', 'toward', 'down', 'up', 'north', 'south', 'east', 'west', 'off', 'and', 'or']);
/** "next week" inside a list item is a time, not the next item. */
const AFTER_NEXT = new Set(['week', 'weekend', 'month', 'year', 'time', 'day', 'door', 'to', 'step', 'steps', 'one', 'morning', 'evening', 'night', 'spring', 'summer', 'autumn', 'fall', 'winter', 'monday', 'tuesday', 'wednesday', 'thursday', 'friday', 'saturday', 'sunday', 'january', 'february', 'march', 'april', 'may', 'june', 'july', 'august', 'september', 'october', 'november', 'december']);
const SCRATCH_A_THING = new Set(['itch', 'surface', 'off', 'up', 'part', 'card', 'one', 'and']);
const CAN_SCRATCH = new Set(['to', 'can', 'could', 'will', 'would', 'might', 'must', 'you', 'they', 'we', 'i', "don't", 'not']);

interface Word {
  /** As heard, punctuation and all. */
  raw: string;
  /** Lower case, no punctuation, to compare by. */
  key: string;
  /** ',', '.', '?' … that the word ends with, or ''. */
  end: string;
  /** First word of what the recogniser finished in one go. */
  starts: boolean;
}

function wordsOf(heard: string[]): Word[] {
  return heard.flatMap((piece) =>
    piece
      .split(/\s+/)
      .filter(Boolean)
      .map((raw, i) => ({
        raw,
        key: raw.toLowerCase().replace(/’/g, "'").replace(/^[^\p{L}\p{N}]+|[^\p{L}\p{N}]+$/gu, ''),
        end: /[,.;:!?…]$/.exec(raw)?.[0] ?? '',
        starts: i === 0,
      }))
  );
}

const ends = (w: Word | undefined) => !w || /[.;:!?…]/.test(w.end);
const upperFirst = (s: string) => s.replace(/^([^\p{L}\p{N}]*)(\p{L})/u, (_, a, b) => a + b.toUpperCase());

interface Command {
  kind: 'line' | 'paragraph' | 'end' | 'scratch' | 'next' | Exclude<VoiceKind, 'p'>;
  length: number;
}

/** The command that starts at `i`, if the words there are one. */
function commandAt(words: Word[], i: number, listKind: VoiceKind | null, atStart: boolean): Command | null {
  const key = (n: number) => words[i + n]?.key ?? '';
  const before = words[i - 1]?.key ?? '';
  /** A new thought may begin here: after a stop, a comma, or a pause. */
  const fresh = atStart || !words[i - 1] || words[i - 1].end !== '' || words[i].starts;
  const plain = (length: number) => !NAMES_A_THING.has(before) && !(CARRIES_ON.has(key(length)) && !words[i + length - 1].end);
  const two = `${key(0)} ${key(1)}`;

  if (two === 'scratch that') {
    const stopped = words[i + 1].end !== '';
    if (!stopped && (SCRATCH_A_THING.has(key(2)) || CAN_SCRATCH.has(before))) return null;
    return { kind: 'scratch', length: 2 };
  }
  if (two === 'new line' && plain(2)) return { kind: 'line', length: 2 };
  if (two === 'new paragraph' && plain(2)) return { kind: 'paragraph', length: 2 };
  if (listKind && (two === 'end list' || two === 'end of' && key(2) === 'list')) return { kind: 'end', length: two === 'end list' ? 2 : 3 };
  if (listKind && key(0) === 'next' && !NAMES_A_THING.has(before) && !AFTER_NEXT.has(key(1)) && words[i + 1]) {
    return { kind: 'next', length: 1 };
  }
  if (!fresh && !(listKind && key(0) === 'bullet')) return null;
  if ((two === 'numbered list' || two === 'number list') && plain(2)) return { kind: 'ol', length: 2 };
  if ((two === 'bullet point' || two === 'bullet list' || two === 'bulleted list') && plain(2)) return { kind: 'ul', length: 2 };
  if (key(0) === 'bullet' && plain(1)) return { kind: 'ul', length: 1 };
  if (two === 'check list' && plain(2)) return { kind: 'checkbox', length: 2 };
  if (key(0) === 'checklist' && plain(1)) return { kind: 'checkbox', length: 1 };
  if (key(0) === 'heading' && plain(1) && words[i + 1]) return { kind: 'h1', length: 1 };
  return null;
}

/** Fillers and stutters. A filler's comma goes with it, and so does the one before: "I, uh, called". */
function clean(words: Word[]): Word[] {
  const out: Word[] = [];
  const dropComma = (w: Word) => ({ ...w, raw: w.raw.replace(/,$/, ''), end: '' });
  for (const w of words) {
    const last = out[out.length - 1];
    if (FILLERS.has(w.key) && w.raw !== w.raw.toUpperCase()) {
      if (last?.end === ',' && (w.end === ',' || w.end === '')) out[out.length - 1] = dropComma(last);
      else if (last && !last.end && ends(w)) out[out.length - 1] = { ...last, raw: last.raw + w.end, end: w.end };
      continue;
    }
    if (last && last.key === w.key && STUTTERS.has(w.key) && !ends(last)) {
      out[out.length - 1] = { ...w, raw: last.raw.replace(/,$/, '') + w.end, starts: last.starts };
      continue;
    }
    out.push(w);
  }
  return out;
}

export function tidy(heard: string[], lang = 'en'): VoiceLine[] {
  if (!/^en\b/i.test(lang)) {
    const text = heard.join(' ').replace(/\s+/g, ' ').trim();
    return text ? [{ kind: 'p', text }] : [];
  }
  const words = clean(wordsOf(heard));
  const lines: { kind: VoiceKind; words: Word[]; gap?: boolean }[] = [{ kind: 'p', words: [] }];
  const line = () => lines[lines.length - 1];
  const start = (kind: VoiceKind) => {
    if (line().words.length || line().gap) lines.push({ kind, words: [] });
    else line().kind = kind;
  };
  const listKind = () => (['ul', 'ol', 'checkbox'].includes(line().kind) ? line().kind : null);

  for (let i = 0; i < words.length; ) {
    const command = commandAt(words, i, listKind(), line().words.length === 0);
    if (!command) {
      const w = words[i++];
      line().words.push(w);
      if (line().kind === 'h1' && ends(w)) start('p');
      continue;
    }
    i += command.length;
    const list = listKind();
    switch (command.kind) {
      case 'scratch': {
        // The sentence just said, back to the stop or the pause before it.
        const said = line().words;
        if (!said.length && lines.length > 1) lines.pop();
        const from = line().words;
        let k = from.length;
        while (k > 0 && !(k < from.length && (ends(from[k - 1]) || from[k].starts))) k--;
        from.length = k;
        // What replaces a whole sentence is a sentence.
        if (k && ends(from[k - 1]) && words[i]) words[i] = { ...words[i], raw: upperFirst(words[i].raw) };
        break;
      }
      case 'next':
      case 'line':
        start(list ?? 'p');
        break;
      case 'end':
        start('p');
        break;
      case 'paragraph':
        // An empty line between paragraphs. After a list or heading the change shows by itself.
        if (line().words.length && line().kind === 'p') lines.push({ kind: 'p', words: [], gap: true });
        start('p');
        break;
      default:
        start(command.kind);
    }
  }

  const out = lines.map(({ kind, words: w, gap }) => {
    let text = w.map((x) => x.raw).join(' ').replace(/^[,;:.\s]+/, '').replace(/,$/, '');
    if (kind !== 'p') text = text.replace(/[.,;:]$/, '');
    const raised = upperFirst(text);
    return { gap, line: { kind, text: raised, ...(raised !== text ? { raised: true as const } : null) } };
  });
  return out.filter((l) => l.line.text || l.gap).map((l) => l.line);
}
