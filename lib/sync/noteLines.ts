/**
 * A note as a flat list of lines, and back to HTML.
 *
 * The merge (lib/sync/mergeNote.ts) works on lines and characters, never on
 * the HTML string: cutting a string can cut a tag in half, and then the note
 * is broken. Reading into lines and writing fresh tags can't.
 *
 * `readLines` returns null for anything it doesn't know. The caller then uses
 * the older string merge. Guessing here would silently drop what wasn't
 * understood.
 *
 * Nested lists become a `level` on each line, as in the editor's own list code
 * (vendor/react-native-enriched-html/src/web/formats/listLines.ts).
 * `data-indent` on a list is the number of levels it skips.
 */
import { decodeEntities, escapeAttr, escapeHtml } from '../dataio/htmlTree';
import { toEnrichedHtml } from '../notes/htmlMigrate';

/** One character (or picture) and the styles on it. */
export interface Unit {
  /** The character. For a picture or a line break inside a line, its tag. */
  ch: string;
  /** True when `ch` is a tag to be written as it is. */
  atom?: boolean;
  marks: Mark[];
}

export interface Mark {
  /** 'b', 'i', 'u', 's', 'code', 'a' or 'span'. A character has one of each at most. */
  tag: string;
  /** What to compare: the attributes, spelled one way. */
  key: string;
  /** The opening tag as it was written. */
  open: string;
}

export interface Line {
  /** 'p', 'h1' to 'h6', or a list: 'ul', 'ol', 'dash', 'checkbox'. */
  kind: string;
  /** Inside a quote or a code block. */
  box: '' | 'blockquote' | 'codeblock';
  /** Lists only: how deep. */
  level: number;
  checked: boolean;
  align: string;
  units: Unit[];
}

/** Written outermost first, always in this order. Links stay whole that way. */
const MARKS = ['a', 'span', 'b', 'i', 'u', 's', 'code'];
const LISTS: Record<string, string> = {
  ul: 'ul',
  ol: 'ol',
  dash: 'ul data-type="dash"',
  checkbox: 'ul data-type="checkbox"',
};
const MAX_LEVEL = 8;

export const isList = (line: Line) => line.kind in LISTS;

type Attrs = Map<string, string>;

function readAttrs(source: string): Attrs | null {
  const attrs: Attrs = new Map();
  const rest = source.replace(/([^\s=/>"]+)(?:="([^"]*)")?/g, (_, name: string, value?: string) => {
    attrs.set(name.toLowerCase(), decodeEntities(value ?? ''));
    return '';
  });
  return /^[\s/]*$/.test(rest) ? attrs : null;
}

export const linkAttrs = (mark: Mark) => readAttrs(mark.open.slice(2, -1))!;

export function linkMark(attrs: Attrs): Mark {
  const names = [...attrs.keys()].sort();
  const key = names.map((name) => `${name}=${attrs.get(name)}`).sort().join(' ');
  const open = ['href', ...names.filter((name) => name !== 'href')]
    .filter((name) => attrs.has(name))
    .map((name) => ` ${name}="${escapeAttr(attrs.get(name)!)}"`).join('');
  return { tag: 'a', key, open: `<a${open}>` };
}

/** Only `names` may be there: anything else would be lost in writing. */
const only = (attrs: Attrs, ...names: string[]) => [...attrs.keys()].every((k) => names.includes(k));

/** `style` as sorted declarations, so "a: 1; b: 2" equals "b:2;a:1;". */
function styleKey(style: string): string {
  return style
    .split(';')
    .map((d) => d.replace(/\s*:\s*/, ':').trim().toLowerCase())
    .filter(Boolean)
    .sort()
    .join(';');
}

/** The text-align of a block, '' for none, null when there is more to its style. */
function readAlign(attrs: Attrs): string | null {
  const style = attrs.get('style');
  if (!style) return '';
  return /^text-align:([a-z]+)$/.exec(styleKey(style))?.[1] ?? null;
}

export function readLines(body: string): Line[] | null {
  const html = toEnrichedHtml(body).trim();
  if (!html.startsWith('<html>') || !html.endsWith('</html>')) return null;
  const end = html.length - '</html>'.length;

  const lines: Line[] = [];
  const lists: { kind: string; level: number; align: string }[] = [];
  let box: Line['box'] = '';
  /** The line being read, and the tag that ends it. */
  let line: Line | null = null;
  let closer = '';
  let marks: Mark[] = [];
  /** Items whose text has ended, because a nested list began. */
  let openItems = 0;

  const start = (kind: string, level: number, checked: boolean, align: string) => {
    line = { kind, box, level, checked, align, units: [] };
    lines.push(line);
  };
  // Line ends inside a line are how the HTML is laid out, never its text.
  const endLine = () => {
    if (marks.length) return false;
    line = null;
    return true;
  };

  const tagRe = /<(\/?)([a-zA-Z][a-zA-Z0-9]*)((?:"[^"]*"|[^">])*)>/g;
  tagRe.lastIndex = '<html>'.length;
  let pos = tagRe.lastIndex;
  while (pos < end) {
    tagRe.lastIndex = pos;
    const m = tagRe.exec(html);
    if (!m) return null;

    const text = html.slice(pos, m.index);
    if (line) {
      for (const ch of decodeEntities(text.replace(/[\r\n]+/g, ''))) (line as Line).units.push({ ch, marks });
    } else if (text.trim()) return null;
    pos = m.index + m[0].length;
    if (m.index >= end) break;

    const closing = m[1] === '/';
    const tag = m[2].toLowerCase();
    const attrs = readAttrs(m[3]);
    if (!attrs) return null;

    if (tag === 'hr' && !closing) {
      if (attrs.size) return null;
      const rule = { ch: '<hr>', atom: true, marks };
      if (line) (line as Line).units.push(rule);
      else {
        if (lists.length) return null;
        start('p', 0, false, '');
        lines[lines.length - 1].units.push(rule);
        line = null;
      }
    } else if (tag === 'br' && !closing) {
      if (line) (line as Line).units.push({ ch: '<br>', atom: true, marks });
      else if (lists.length) return null;
      else {
        start('p', 0, false, '');
        line = null;
      }
    } else if (tag === 'img' && !closing) {
      if (!line) return null;
      (line as Line).units.push({ ch: m[0], atom: true, marks });
    } else if (tag === 'p' || /^h[1-6]$/.test(tag)) {
      if (closing) {
        if (!line || closer !== tag || !endLine()) return null;
      } else {
        const align = readAlign(attrs);
        if (line || lists.length || align === null || !only(attrs, 'style') || (box && tag !== 'p')) return null;
        start(tag, 0, false, align);
        closer = tag;
      }
    } else if (tag === 'blockquote' || tag === 'codeblock') {
      if (closing ? box !== tag || line : box || line || lists.length || attrs.size) return null;
      box = closing ? '' : tag;
    } else if (tag === 'ul' || tag === 'ol') {
      if (closing) {
        const list = lists.pop();
        if (!list || line || (list.kind === 'ol') !== (tag === 'ol') || openItems !== lists.length) return null;
      } else {
        if (box) return null;
        // A list sits at the top, or after an item's text.
        if (line) {
          const units = (line as Line).units;
          if (closer !== 'li' || !endLine()) return null;
          while (units.length && !units[units.length - 1].atom && /^[ \t]$/.test(units[units.length - 1].ch)) units.pop();
        }
        if (openItems !== lists.length) return null;
        const align = readAlign(attrs);
        const type = attrs.get('data-type');
        const kind = type ?? tag;
        if (align === null || !only(attrs, 'style', 'data-type', 'data-indent') || !(kind in LISTS)) return null;
        if (type && tag !== 'ul') return null;
        const skip = Math.max(0, parseInt(attrs.get('data-indent') ?? '0', 10) || 0);
        const above = lists[lists.length - 1];
        lists.push({ kind, align, level: Math.min((above ? above.level + 1 : 0) + skip, MAX_LEVEL) });
      }
    } else if (tag === 'li') {
      const list = lists[lists.length - 1];
      if (!list) return null;
      if (closing) {
        if (openItems !== lists.length || (line && !endLine())) return null;
        openItems--;
      } else {
        if (line || openItems !== lists.length - 1 || !only(attrs, 'checked')) return null;
        openItems++;
        start(list.kind, list.level, attrs.has('checked'), list.align);
        closer = 'li';
      }
    } else if (MARKS.includes(tag)) {
      if (!line) return null;
      if (closing) {
        if (marks[marks.length - 1]?.tag !== tag) return null;
        marks = marks.slice(0, -1);
      } else {
        const key = [...attrs]
          .map(([k, v]) => `${k}=${k === 'style' ? styleKey(v) : v}`)
          .sort()
          .join(' ');
        // One inside another of the same kind has no single answer.
        if (marks.some((x) => x.tag === tag)) return null;
        marks = [...marks, { tag, key, open: m[0] }];
      }
    } else return null;
  }
  return line || lists.length || box || marks.length ? null : lines;
}

function writeUnits(units: Unit[]): string {
  let out = '';
  let open: Mark[] = [];
  const to = (next: Mark[]) => {
    let same = 0;
    // Two neighbouring anchors can end up with identical fields after a merge.
    // Only characters belonging to the same anchor share its mark object.
    while (same < open.length && same < next.length &&
      (open[same].tag === 'a' ? open[same] === next[same] : sameMark(open[same], next[same]))) same++;
    for (let i = open.length - 1; i >= same; i--) out += `</${open[i].tag}>`;
    for (let i = same; i < next.length; i++) out += next[i].open;
    open = next;
  };
  for (const u of units) {
    to([...u.marks].sort((a, b) => MARKS.indexOf(a.tag) - MARKS.indexOf(b.tag)));
    out += u.atom ? u.ch : escapeHtml(u.ch);
  }
  to([]);
  return out;
}

export const sameMark = (a: Mark, b: Mark) => a.tag === b.tag && a.key === b.key;

export function writeLines(lines: Line[]): string {
  let out = '<html>\n';
  let box: Line['box'] = '';
  const open: { kind: string; level: number; align: string }[] = [];
  const top = () => open[open.length - 1];
  const closeList = () => {
    out += `</li>\n</${open.pop()!.kind === 'ol' ? 'ol' : 'ul'}>\n`;
  };

  for (const line of lines) {
    const list = isList(line);
    const style = line.align ? ` style="text-align: ${line.align}"` : '';
    while (
      open.length &&
      (!list ||
        top().level > line.level ||
        (top().level === line.level && (top().kind !== line.kind || top().align !== line.align)))
    ) {
      closeList();
    }
    const inBox = list ? '' : line.box;
    if (inBox !== box) {
      if (box) out += `</${box}>\n`;
      if (inBox) out += `<${inBox}>\n`;
      box = inBox;
    }
    const text = writeUnits(line.units);
    if (!list) {
      const tag = box ? 'p' : line.kind;
      if (!box && tag === 'p' && text === '<hr>') {
        out += '<hr>\n';
        continue;
      }
      out += text || tag !== 'p' || style ? `<${tag}${style}>${text}</${tag}>\n` : '<br>\n';
      continue;
    }
    if (top()?.level === line.level) out += '</li>\n';
    else {
      const skip = line.level - (open.length ? top().level + 1 : 0);
      const tag = LISTS[line.kind];
      out += `<${tag.slice(0, 2)}${skip ? ` data-indent="${skip}"` : ''}${tag.slice(2)}${style}>\n`;
      open.push({ kind: line.kind, level: line.level, align: line.align });
    }
    out += `<li${line.kind === 'checkbox' && line.checked ? ' checked' : ''}>${text}`;
  }
  while (open.length) closeList();
  if (box) out += `</${box}>\n`;
  return out + '</html>';
}

/** A character to compare by: a no-break space is a space (each phone picks its own). */
export const plain = (u: Unit) => (u.ch === '\u00a0' ? ' ' : u.ch);
export const textOf = (line: Line) => line.units.map(plain).join('');

const marksKey = (u: Unit) =>
  u.marks
    .map((m) => `${m.tag} ${m.key}`)
    .sort()
    .join('|');

/** Everything about a line that isn't its text. */
export const shapeOf = (l: Line) =>
  [l.kind, isList(l) ? '' : l.box, isList(l) ? l.level : 0, l.kind === 'checkbox' && l.checked, l.align].join(' ');

export function sameLine(a: Line, b: Line): boolean {
  return (
    shapeOf(a) === shapeOf(b) &&
    a.units.length === b.units.length &&
    a.units.every((u, i) => plain(u) === plain(b.units[i]) && marksKey(u) === marksKey(b.units[i]))
  );
}

export const sameLines = (a: Line[], b: Line[]) => a.length === b.length && a.every((l, i) => sameLine(l, b[i]));
