import { readLines, writeLines } from '../sync/noteLines';

/** '#8A8A8E', '#8a8a8eff' and 'rgb(138, 138, 142)' are one colour. */
function sameColour(style: string, colour: string): boolean {
  const [r, g, b] = [1, 3, 5].map((i) => parseInt(colour.slice(i, i + 2), 16));
  const s = style.toLowerCase().replace(/\s/g, '');
  return new RegExp(`(^|[=;])color:(${colour.toLowerCase()}(ff)?|rgba?\\(${r},${g},${b}(,1)?\\))`).test(s);
}

/** The note without the colour of a guess. Someone typed before it was settled. */
export function unmute(html: string, colour: string): string {
  const lines = readLines(html);
  if (!lines) return html;
  return writeLines(
    lines.map((l) => ({
      ...l,
      units: l.units.map((u) => ({ ...u, marks: u.marks.filter((m) => m.tag !== 'span' || !sameColour(m.key, colour)) })),
    }))
  );
}
