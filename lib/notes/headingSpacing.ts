/**
 * Smart heading spacing (Stage 8 item 4; Adam chose "after the heading",
 * 2026-12-21).
 *
 * THE RULE. Press Return at the end of a heading. If each of the two headings
 * before it is followed by an empty line, that Return leaves an empty line and
 * then the cursor, so the note keeps the spacing it already has. Otherwise the
 * Return is an ordinary one. A note that never spaces its headings never sees
 * this, and one Undo takes back the whole Return.
 *
 * WHO RUNS IT. Web does it inside the editor, in one change
 * (vendor/react-native-enriched-html/src/web/formats/EnrichedHeading.ts, a
 * copy of `spacedHeadingsBefore`, since the editor package can't import the
 * app). iOS and Android have no "insert a line" command, so RichEditor asks
 * `spaceAfterReturn` once the Return has happened and writes the result back
 * with setValue -- soon enough that Undo counts both as one step.
 *
 * Pure: no React, no editor. tests/headingSpacing.test.ts pins it.
 */

export type LineKind = 'heading' | 'empty' | 'text';

/**
 * True when the two nearest headings above line `index` are each followed by
 * an empty line. Fewer than two headings above means no pattern to follow.
 */
export function spacedHeadingsBefore(kinds: readonly LineKind[], index: number): boolean {
  let found = 0;
  for (let i = index - 1; i >= 0 && found < 2; i--) {
    if (kinds[i] !== 'heading') continue;
    if (kinds[i + 1] !== 'empty') return false;
    found++;
  }
  return found === 2;
}

interface Line {
  kind: LineKind;
  /** For a top-level heading: where in the HTML its closing tag ends. */
  headingEnd?: number;
}

const LINE_TAGS = /^(h[1-6]|p|li)$/;

/**
 * A note's HTML as the lines the editor shows, one entry per line, in order.
 *
 * A heading, paragraph or list item starts a line; a `<br>` between blocks is
 * an empty line, and one inside a block starts a new line in it. Lists,
 * quotes and code blocks only hold lines. Text found outside any line (a code
 * block's raw text) starts one.
 */
function readLines(html: string): Line[] {
  const lines: Line[] = [];
  let open: { kind: LineKind; text: string; tag: string } | null = null;
  const close = () => {
    if (!open) return;
    const empty = open.text.replace(/[\u200B\n\r\t]|&#8203;/g, '') === '';
    lines.push({ kind: open.kind === 'heading' ? 'heading' : empty ? 'empty' : 'text' });
    open = null;
  };

  const token = /<(\/?)([a-zA-Z0-9]+)[^>]*>|([^<]+)/g;
  let m: RegExpExecArray | null;
  while ((m = token.exec(html)) !== null) {
    const [, slash, rawTag, text] = m;
    if (text !== undefined) {
      if (open) open.text += text;
      else if (/\S/.test(text.replace(/\u200B/g, ''))) {
        open = { kind: 'text', text, tag: '' };
      }
      continue;
    }
    const tag = rawTag!.toLowerCase();
    if (tag === 'br') {
      if (open) {
        const wasHeading = open.kind === 'heading';
        close();
        if (!wasHeading) open = { kind: 'text', text: '', tag: '' };
      } else {
        lines.push({ kind: 'empty' });
      }
      continue;
    }
    if (!LINE_TAGS.test(tag)) {
      // A container opening or closing ends the line before it.
      if (open && open.tag === '') close();
      if (open && slash === '' && open.tag === 'li') close();
      continue;
    }
    if (slash === '') {
      close();
      open = { kind: tag.startsWith('h') ? 'heading' : 'text', text: '', tag };
    } else if (open && open.tag === tag) {
      const kind = open.kind;
      close();
      if (kind === 'heading') lines[lines.length - 1]!.headingEnd = token.lastIndex;
    }
  }
  close();
  return lines;
}

/** The kind of each line of a note's HTML (exported for the tests). */
export function lineKinds(html: string): LineKind[] {
  return readLines(html).map((l) => l.kind);
}

/**
 * iOS and Android, right after a Return. `text` is the editor's plain text
 * now, `line` the line the cursor is on (counted from 0). Returns the note
 * with the extra empty line, or null to leave it alone.
 *
 * Only acts when the cursor sits on a new empty line just under a heading,
 * the line after it isn't already empty, and the rule above holds. And only
 * when the HTML's lines match the plain text's one for one: if they don't,
 * this can't be sure which line is which, so it does nothing.
 */
export function spaceAfterReturn(html: string, text: string, line: number): string | null {
  const lines = readLines(html);
  const textLines = text.split('\n');
  // The editor doesn't write a note's last line when it is empty (measured on
  // iOS: two Returns after "One" are stored as `<h2>One</h2><br>`). A Return
  // at the very end of a note leaves exactly that line unwritten -- and when
  // reading, a last `<br>` is taken as that unwritten line, not an extra one
  // (measured: setValue of `<h2>Three</h2><br>` changed nothing). So at the
  // end of a note both the new empty line and the cursor's line are written.
  const unwrittenLast = lines.length === textLines.length - 1 && textLines[textLines.length - 1] === '';
  if (unwrittenLast) lines.push({ kind: 'empty' });
  if (lines.length !== textLines.length) return null;
  const heading = lines[line - 1];
  if (heading?.kind !== 'heading' || heading.headingEnd === undefined) return null;
  if (lines[line]?.kind !== 'empty' || lines[line + 1]?.kind === 'empty') return null;
  if (!spacedHeadingsBefore(lines.map((l) => l.kind), line - 1)) return null;
  const added = unwrittenLast && line === lines.length - 1 ? '<br><br>' : '<br>';
  return html.slice(0, heading.headingEnd) + added + html.slice(heading.headingEnd);
}

/** The line a plain-text offset is on, counted from 0. */
export function lineAt(text: string, offset: number): number {
  let n = 0;
  for (let i = 0; i < offset && i < text.length; i++) if (text[i] === '\n') n++;
  return n;
}

/** Where line `line` starts in `text`. */
export function lineStart(text: string, line: number): number {
  let at = 0;
  for (let n = 0; n < line; n++) {
    const next = text.indexOf('\n', at);
    if (next < 0) return text.length;
    at = next + 1;
  }
  return at;
}
