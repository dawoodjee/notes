/**
 * Spoken lines into a note at the cursor: the note's own lines in, new lines
 * out, never a cut in the HTML itself (lib/sync/noteLines.ts).
 *
 * Always from the note as it was when listening began, with everything said
 * since. A changed guess is then a fresh insert, not a repair of the last one.
 */
import { escapeHtml } from '../dataio/htmlTree';
import { isList, linkAttrs, readLines, writeLines, type Line, type Mark, type Unit } from '../sync/noteLines';
import type { VoiceLine } from './tidy';

export interface Place {
  html: string;
  /** The editor's plain text, and the selection counted in it. */
  text: string;
  start: number;
  end: number;
}

export interface Spoken {
  /** What to save. */
  html: string;
  /** What to show: the same, with the words that may still change muted. */
  shown: string;
  /** Where the cursor goes, in the new plain text. */
  caret: number;
}

/** Openers a recogniser capitalises only because it thinks a sentence begins. */
const SMALL = new Set('a an and are as at but by can do for from get have he her his how if in is it its just let me my no not now of on one or our she so some that the their then there they this to was we what when where which who will with would you your'.split(' '));

const units = (text: string, marks: Mark[]): Unit[] => [...text].map((ch) => ({ ch, marks }));
const sizeOf = (line: Line) => line.units.reduce((n, u) => n + (u.atom ? 1 : u.ch.length), 0);
const blank = (kind: string): Line => ({ kind, box: '', level: 0, checked: false, align: '', units: [] });

/** Which line an offset is on, and how many units into it. */
function find(lines: Line[], offset: number): { line: number; unit: number } {
  let left = offset;
  for (let i = 0; i < lines.length; i++) {
    const size = sizeOf(lines[i]);
    if (left <= size || i === lines.length - 1) {
      let unit = 0;
      while (unit < lines[i].units.length && left > 0) {
        const u = lines[i].units[unit++];
        left -= u.atom ? 1 : u.ch.length;
      }
      return { line: i, unit };
    }
    left -= size + 1;
  }
  return { line: 0, unit: 0 };
}

/** The first sentence, for a title. A dot inside "2.5" or "e.g." isn't its end. */
function splitSentence(text: string): [string, string] {
  const m = /^(.{3,}?)[.!?…]\s+(?=\p{Lu})/u.exec(text);
  return m ? [m[1], text.slice(m[0].length)] : [text.replace(/\.$/, ''), ''];
}

export function insertSpoken(
  place: Place,
  spoken: VoiceLine[],
  guess?: { sure: VoiceLine[]; colour: string }
): Spoken {
  const same = { html: place.html, shown: place.html, caret: Math.min(place.end, place.text.length) };
  if (!spoken.some((l) => l.text)) return same;

  const lines = readLines(place.html);
  if (!lines) {
    const added = spoken.map((l) => `<p>${escapeHtml(l.text)}</p>\n`).join('');
    const html = place.html.replace(/(<\/html>)?\s*$/, (end) => added + end);
    return { html, shown: html, caret: place.text.length + 1 + spoken.map((l) => l.text).join('\n').length };
  }
  if (!lines.length) lines.push(blank('p'));
  // No cursor in the note yet: after everything, on a line of its own.
  if (place.start === Infinity && lines[lines.length - 1].units.length) lines.push(blank('p'));

  const from = find(lines, Math.min(place.start, place.end));
  const to = find(lines, Math.max(place.start, place.end));
  // Beside a divider alone on its line: a line of its own, as when typing there.
  if (place.start === place.end && lines[from.line].units.length === 1 && lines[from.line].units[0].ch === '<hr>') {
    const line = from.line + from.unit;
    lines.splice(line, 0, blank('p'));
    from.line = to.line = line;
    from.unit = to.unit = 0;
  }
  const here = lines[from.line];
  // The editor reports offsets in the label, but the edges of a Pill are
  // word boundaries. Never advance into a card or add a space to its label.
  const pill = (unit?: Unit) => {
    const link = unit?.marks.find((m) => m.tag === 'a');
    return link && linkAttrs(link).get('data-notes-layout') === 'pill' ? link : undefined;
  };
  if (place.start === place.end) {
    // Inside a word: after it, not through it.
    const letter = (u?: Unit) => !!u && !u.atom && /[\p{L}\p{N}'’]/u.test(u.ch);
    const previous = here.units[from.unit - 1];
    if (letter(previous)) {
      const card = pill(previous);
      while (letter(here.units[from.unit]) && pill(here.units[from.unit]) === card) from.unit++;
    }
    to.unit = from.unit;
  }
  const before = here.units.slice(0, from.unit);
  const after = lines[to.line].units.slice(to.unit);

  let said = spoken;
  // A new note's title: the first sentence, not everything said.
  if (from.line === 0 && here.kind === 'h1' && !before.length && !after.length && said[0].kind === 'p') {
    const [title, rest] = splitSentence(said[0].text);
    said = [{ ...said[0], text: title }, ...(rest ? [{ kind: 'p' as const, text: rest }] : []), ...said.slice(1)];
  }

  const last = before[before.length - 1];
  const adjacent = last ?? after[0];
  const marks = pill(adjacent) ? [] : adjacent?.marks.filter((m) => m.tag !== 'a' && m.tag !== 'code') ?? [];
  const nextLike: Line = { ...here, kind: isList(here) || here.kind === 'p' ? here.kind : 'p', checked: false, units: [] };

  const out: Line[] = [];
  /** Units that came from speech, in order, to mute the end of them. */
  const fresh: Unit[] = [];
  said.forEach((line, i) => {
    let text = line.text;
    const ownLine = line.kind !== 'p';
    if (i === 0 && !ownLine) {
      const sofar = before.map((u) => u.ch).join('');
      if (sofar && !/[\s([{"“‘]$/.test(sofar)) text = ` ${text}`;
      // Mid-sentence, "And" is "and". A name keeps its capital.
      if (/[^\s.!?…:]\s*$/.test(sofar)) {
        text = text.replace(/^(\s*)(\p{L}+)/u, (all, gap, word) => (line.raised || SMALL.has(word.toLowerCase()) ? gap + word[0].toLowerCase() + word.slice(1) : all));
      }
      const added = units(text, marks);
      fresh.push(...added);
      out.push({ ...here, units: [...before, ...added] });
      return;
    }
    // A list or heading takes over an empty line, else starts its own.
    if (i === 0 && before.length) out.push({ ...here, units: before });
    const added = units(text, []);
    fresh.push(...added);
    out.push(ownLine ? { ...blank(line.kind), units: added } : { ...nextLike, ...(text ? {} : blank('p')), units: added });
  });

  const end = out[out.length - 1];
  const caret =
    lines.slice(0, from.line).reduce((n, l) => n + sizeOf(l) + 1, 0) +
    out.reduce((n, l) => n + sizeOf(l) + 1, 0) -
    1;
  if (after.length) {
    const gap = end.units.length > 0 && !after[0].atom && /[\p{L}\p{N}]/u.test(after[0].ch);
    end.units = [...end.units, ...(gap ? units(' ', pill(after[0]) ? [] : after[0].marks) : []), ...after];
  }
  const all = [...lines.slice(0, from.line), ...out, ...lines.slice(to.line + 1)];
  const html = writeLines(all);
  if (!guess) return { html, shown: html, caret };

  // What the sure words alone already say, letter by letter, stays unmuted.
  const now = spoken.map((l) => l.text).join('');
  const settled = guess.sure.map((l) => l.text).join('');
  let same_ = 0;
  while (same_ < settled.length && settled[same_] === now[same_]) same_++;
  const muted = new Set(fresh.slice(Math.max(0, fresh.length - [...now.slice(same_)].length)));
  const mute: Mark = { tag: 'span', key: `style=color:${guess.colour}`, open: `<span style="color: ${guess.colour}">` };
  const shown = writeLines(
    all.map((l) => ({
      ...l,
      units: l.units.map((u) => (muted.has(u) ? { ...u, marks: [...u.marks.filter((m) => m.tag !== 'span'), mute] } : u)),
    }))
  );
  return { html, shown, caret };
}
