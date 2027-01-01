/**
 * Two devices' versions of a note into one, line by line and word by word.
 *
 * Given the last version both agreed on, it works out what each device changed
 * and keeps both. The rule for every situation, and why (Adam, 2026-12-26,
 * "keep both"), is in dev-docs/iteration-5-plan.md; each has a test in
 * tests/mergeNote.test.ts.
 *
 * TWO PROMISES
 * - Words somebody typed are never dropped. When the same existing words were
 *   changed to different things, the line is there twice, once each way.
 * - The answer doesn't depend on which device asks. The two versions are put
 *   in a fixed order first, so whichever uploads first, the note is the same.
 */
import { linkAttrs, linkMark, plain, readLines, sameLine, sameLines, sameMark, shapeOf, textOf, writeLines, type Line, type Mark, type Unit } from './noteLines';

/**
 * The merged note, or null when one of the three can't be read as lines (the
 * caller has an older merge for that). `clean` means one side had nothing to
 * add, and `body` is the other's, exactly as it was written.
 */
export function mergeNote(base: string, local: string, server: string): { body: string; clean: boolean } | null {
  const b = readLines(base);
  const l = readLines(local);
  const s = readLines(server);
  if (!b || !l || !s) return null;
  if (sameLines(l, s)) {
    // The same fields can arrive in different orders. Normalize the anchors
    // on the same rendition whichever device uploaded first.
    if (local !== server && l.some(hasLink)) {
      const first = local < server ? l : s;
      return { body: writeLines(first.map(canonicalLinks)), clean: true };
    }
    return { body: local, clean: true };
  }
  if (sameLines(b, s)) return { body: local, clean: true };
  if (sameLines(b, l)) return { body: server, clean: true };

  // By code unit, not localeCompare: two phones may be set to two languages.
  // The first line that differs decides; there is one, or they'd be the same.
  const differing = l.findIndex((line, i) => !s[i] || !sameLine(line, s[i]));
  const at = differing < 0 ? l.length : differing;
  const written = (lines: Line[]) => (lines[at] ? writeLines([lines[at]]) : '');
  const swap = written(l) > written(s);
  const merged = mergeLines(b, swap ? s : l, swap ? l : s);
  if (merged.some(hasLink)) return { body: writeLines(merged), clean: false };
  if (sameLines(merged, l)) return { body: local, clean: false };
  if (sameLines(merged, s)) return { body: server, clean: false };
  return { body: writeLines(merged), clean: false };
}

// ------------------------------------------------------------------- lines

/** Where each base line went on one side. */
interface Side {
  lines: Line[];
  /** Base line -> its line here, or -1 when it was deleted. */
  at: number[];
  /** Base lines that were carried to another place. */
  moved: Set<number>;
  /** New (and moved) lines, by the base line they come before. */
  slots: { line: number; from: number }[][];
}

function mergeLines(base: Line[], x: Line[], y: Line[]): Line[] {
  const X = sideOf(base, x);
  const Y = sideOf(base, y);
  const out: Line[] = [];

  /** Base line `i`, with what both did to it. */
  const emit = (i: number) => {
    const lx = X.at[i] < 0 ? null : x[X.at[i]];
    const ly = Y.at[i] < 0 ? null : y[Y.at[i]];
    if (lx && ly) out.push(...mergeLine(base[i], lx, ly));
    else {
      // Deleted by one. New words from the other bring it back; a tick or a
      // style on its own doesn't.
      const left = lx ?? ly;
      if (left && textOf(left) !== textOf(base[i])) out.push(left);
    }
  };

  for (let i = 0; i <= base.length; i++) {
    // The same new line on both sides is one line.
    const theirs = new Map<string, number>();
    for (const n of Y.slots[i]) if (n.from < 0) bump(theirs, lineKey(y[n.line]), 1);
    const twins = new Map<string, number>();
    for (const n of X.slots[i]) {
      if (n.from >= 0) {
        emit(n.from);
        continue;
      }
      const key = lineKey(x[n.line]);
      if (theirs.get(key)) {
        bump(theirs, key, -1);
        bump(twins, key, 1);
      }
      out.push(x[n.line]);
    }
    for (const n of Y.slots[i]) {
      // Moved by both: it goes where the first side put it.
      if (n.from >= 0) {
        if (!X.moved.has(n.from)) emit(n.from);
        continue;
      }
      const key = lineKey(y[n.line]);
      if (twins.get(key)) bump(twins, key, -1);
      else out.push(y[n.line]);
    }
    if (i < base.length && !X.moved.has(i) && !Y.moved.has(i)) emit(i);
  }
  return out;
}

const bump = (m: Map<string, number>, k: string, by: number) => m.set(k, (m.get(k) ?? 0) + by);
const lineKey = (l: Line) => `${shapeOf(l)}\n${textOf(l)}`;

function sideOf(base: Line[], lines: Line[]): Side {
  const at: number[] = base.map(() => -1);
  const taken = new Set<number>();
  const moved = new Set<number>();
  const pair = (i: number, j: number) => {
    at[i] = j;
    taken.add(j);
  };

  // 1. Lines whose text is unchanged, in order.
  const bt = base.map(textOf);
  const lt = lines.map(textOf);
  const bs = base.map(shapeOf);
  const ls = lines.map(shapeOf);
  const same = align(bt, lt, (i, j) => (bt[i].trim() ? 8 : 1) + (bs[i] === ls[j] ? 1 : 0));
  for (const [i, j] of same) pair(i, j);

  // 2. Lines carried elsewhere: the same words, gone here and new there. Only
  // when there is one of each, or it would be a guess.
  const gone = new Map<string, number[]>();
  const fresh = new Map<string, number[]>();
  base.forEach((_, i) => at[i] < 0 && bt[i].trim() && gone.set(bt[i], [...(gone.get(bt[i]) ?? []), i]));
  lines.forEach((_, j) => !taken.has(j) && gone.has(lt[j]) && fresh.set(lt[j], [...(fresh.get(lt[j]) ?? []), j]));
  for (const [text, js] of fresh) {
    const is = gone.get(text)!;
    if (is.length !== 1 || js.length !== 1) continue;
    pair(is[0], js[0]);
    moved.add(is[0]);
  }

  // 3. Between those, lines that were edited: the most alike, in order.
  let bi = 0;
  let li = 0;
  for (const [i, j] of [...same, [base.length, lines.length] as const]) {
    const is = range(bi, i).filter((k) => at[k] < 0);
    const js = range(li, j).filter((k) => !taken.has(k));
    for (const [p, q] of alignAlike(is.map((k) => base[k]), js.map((k) => lines[k]))) pair(is[p], js[q]);
    bi = i + 1;
    li = j + 1;
  }

  // What is new here, and the base line it comes before: the one after the
  // last line that kept its place.
  const from = new Map<number, number>();
  at.forEach((j, i) => j >= 0 && from.set(j, i));
  const slots: Side['slots'] = range(0, base.length + 1).map(() => []);
  let slot = 0;
  lines.forEach((_, j) => {
    const i = from.get(j);
    if (i !== undefined && !moved.has(i)) slot = i + 1;
    else slots[slot].push({ line: j, from: i ?? -1 });
  });
  return { lines, at, moved, slots };
}

const range = (a: number, b: number) => Array.from({ length: Math.max(0, b - a) }, (_, i) => a + i);

function alignAlike(a: Line[], b: Line[]): [number, number][] {
  if (!a.length || !b.length || a.length * b.length > 40_000) return [];
  const ba = a.map(bag);
  const bb = b.map(bag);
  const score = ba.map((p, i) =>
    bb.map((q, j) => {
      const alike = likeness(p, q);
      return alike < 0.5 ? 0 : alike + (a[i].kind === b[j].kind ? 0.05 : 0);
    })
  );
  return best(a.length, b.length, (i, j) => score[i][j]);
}

interface Bag {
  href?: string;
  text: string;
  list: string[];
  words: Map<string, number>;
  size: number;
}

function bag(line: Line): Bag {
  const list: string[] = [];
  const words = new Map<string, number>();
  let size = 0;
  for (const t of tokens(line.units)) {
    if (!t.word) continue;
    list.push(t.text);
    bump(words, t.text, 1);
    size += t.text.length;
  }
  const links = runs(line.units);
  const href = links.length === 1 ? linkAttrs(links[0].mark!).get('href') : undefined;
  return { text: textOf(line), href, list, words, size };
}

/** 0 for nothing in common, 1 for the same: by words, or by a shared start and end. */
function likeness(a: Bag, b: Bag): number {
  if (!a.text || !b.text) return 0;
  let common = 0;
  for (const [w, n] of a.words) common += w.length * Math.min(n, b.words.get(w) ?? 0);
  const byWords = a.size + b.size ? (2 * common) / (a.size + b.size) : 0;
  const { start, end } = ends(a.text, b.text);
  // All of it is still there, however much was added; or it was cut short.
  // Without this, "milk" that became a whole sentence looks like a new line.
  const whole = start + end === Math.min(a.text.length, b.text.length) || grewInto(a.list, b.list) || grewInto(b.list, a.list);
  const within = whole ? 0.6 : a.href && a.href === b.href ? 0.5 : 0;
  return Math.max(within, byWords, (2 * (start + end)) / (a.text.length + b.text.length));
}

/** Every word is still there, in order, finished or as it was: "mi, eg" in "milk and eggs". */
function grewInto(short: string[], long: string[]): boolean {
  let i = 0;
  for (const w of long) if (i < short.length && w.startsWith(short[i])) i++;
  return short.length > 0 && i === short.length;
}

/** How much two strings share at their start, and then at their end. */
function ends(a: string, b: string): { start: number; end: number } {
  const most = Math.min(a.length, b.length);
  let start = 0;
  while (start < most && a[start] === b[start]) start++;
  let end = 0;
  while (end < most - start && a[a.length - 1 - end] === b[b.length - 1 - end]) end++;
  return { start, end };
}

// ---------------------------------------------------------------- one line

/** One line both sides still have: one line, or two when they truly clash. */
function mergeLine(b: Line, x: Line, y: Line): Line[] {
  const either = <T>(vb: T, vx: T, vy: T): T => (vx === vb ? vy : vx);
  const kind = either(b.kind, x.kind, y.kind);
  const shape = {
    kind,
    box: either(b.box, x.box, y.box),
    level: either(b.level, x.level, y.level),
    checked: either(b.checked, x.checked, y.checked),
    align: either(b.align, x.align, y.align),
  };
  const X = changes(b.units, x.units);
  const Y = changes(b.units, y.units);
  const linked = (twice: boolean) => mergeLinks(b.units, x.units, y.units, X, Y, twice);
  const [xu, yu] = linked(false);
  const units = mergeUnits(b.units, xu, yu, X, Y);
  return units ? [{ ...shape, units }] : linked(true).map((own) => ({ ...shape, units: own }));
}

const link = (u: Unit) => u.marks.find((m) => m.tag === 'a');
const hasLink = (line: Line) => line.units.some(link);

interface Run {
  from: number;
  to: number;
  mark?: Mark;
}

function runs(units: Unit[]): Run[] {
  const all: Run[] = [];
  for (let from = 0; from < units.length;) {
    const mark = link(units[from]);
    let to = from + 1;
    while (to < units.length && link(units[to]) === mark) to++;
    if (mark) all.push({ from, to, mark });
    from = to;
  }
  return all;
}

function canonicalLinks(line: Line): Line {
  const units = line.units.slice();
  for (const r of runs(units)) applyLink(units, r, linkMark(linkAttrs(r.mark!)));
  return { ...line, units };
}

// Project each label through the word diff. A replacement still occupies its
// old slot even if not one letter survived. Expand to the whole new anchor,
// but skip splits and joins: neither has a unique counterpart.
function counterparts(base: Run[], side: Unit[], diff: ReturnType<typeof changes>) {
  const links = runs(side);
  // Touching links can share one word replacement. Unchanged addresses in
  // the same order disambiguate them even when both labels were retyped.
  const sameOrder = base.length === links.length && base.every((r, i) =>
    linkAttrs(r.mark!).get('href') === linkAttrs(links[i].mark!).get('href'));
  const used = new Set<Run>();
  const shared = new Set<Run>();
  const matches = base.map(({ from, to }, index) => {
    let start = side.length;
    let end = 0;
    for (let i = from; i < to; i++) {
      const j = diff.at[i];
      if (j >= 0) {
        start = Math.min(start, j);
        end = Math.max(end, j + 1);
      }
    }
    for (const h of diff.hunks) {
      if (h.from >= to || h.to <= from || h.mine === h.mineTo) continue;
      start = Math.min(start, h.mine);
      end = Math.max(end, h.mineTo);
    }
    const hits = links.filter((r) => r.from < end && r.to > start);
    if (hits.length > 1 && sameOrder && hits.includes(links[index])) return links[index];
    for (const r of hits) {
      if (used.has(r)) shared.add(r);
      used.add(r);
    }
    if (hits.length > 1) return null;
    return hits[0] ?? { from: start, to: end };
  });
  return matches.map((r) => r && !shared.has(r) ? r : null);
}

function applyLink(units: Unit[], run: Run, mark?: Mark) {
  for (let i = run.from; i < run.to; i++) {
    const marks = units[i].marks.filter((m) => m.tag !== 'a');
    if (mark) marks.push(mark);
    units[i] = { ...units[i], marks };
  }
}

/**
 * Both sides, with each link's fields merged. When the line is to be there
 * `twice`, each copy keeps its own address and what was read from it: only the
 * style is shared, or one line would point where the other one should.
 */
function mergeLinks(b: Unit[], xs: Unit[], ys: Unit[], X: ReturnType<typeof changes>, Y: ReturnType<typeof changes>, twice: boolean): [Unit[], Unit[]] {
  const base = runs(b);
  if (!base.length) return [xs, ys];
  const [x, y] = [xs.slice(), ys.slice()];
  const left = counterparts(base, x, X);
  const right = counterparts(base, y, Y);
  const text = (units: Unit[], r: Run) => units.slice(r.from, r.to).map(plain).join('');
  base.forEach((r, i) => {
    const mine = left[i];
    const theirs = right[i];
    if (!mine || !theirs) return;
    const old = r.mark!;
    if (mine.mark && theirs.mark) {
      const merged = mergeLink(old, mine.mark, theirs.mark);
      const own = (m: Mark) => (twice && linkAttrs(m).get('href') !== linkAttrs(merged).get('href') ? restyled(m, merged) : merged);
      applyLink(x, mine, own(mine.mark));
      applyLink(y, theirs, own(theirs.mark));
    } else if (!twice) {
      // Taken away by one. The other's new style keeps it, but not on words
      // typed in its place.
      const kept = mine.mark ?? theirs.mark;
      const same = mine.mark ? text(y, theirs) : text(x, mine);
      const merged = kept && !sameMark(old, kept) && same === text(b, r) ? linkMark(linkAttrs(kept)) : undefined;
      applyLink(x, mine, merged);
      applyLink(y, theirs, merged);
    }
  });
  return [x, y];
}

/** `mark` with the style of `from`. */
function restyled(mark: Mark, from: Mark): Mark {
  const attrs = new Map(linkAttrs(mark));
  const layout = linkAttrs(from).get('data-notes-layout');
  if (layout === undefined) attrs.delete('data-notes-layout');
  else attrs.set('data-notes-layout', layout);
  return linkMark(attrs);
}

function mergeLink(base: Mark, x: Mark, y: Mark): Mark {
  const [b, a, c] = [base, x, y].map(linkAttrs);
  const changedX = a.get('href') !== b.get('href');
  const changedY = c.get('href') !== b.get('href');
  const page = changedX === changedY ? null : changedX ? a : c;
  const attrs = new Map<string, string>();
  for (const name of new Set([...a.keys(), ...c.keys()])) {
    const source = page && name.startsWith('data-notes-') && name !== 'data-notes-layout'
      ? page : a.get(name) === b.get(name) ? c : a;
    const value = source.get(name);
    if (value !== undefined) attrs.set(name, value);
  }
  return linkMark(attrs);
}

interface Token {
  text: string;
  word: boolean;
  from: number;
  to: number;
}

/**
 * Is this a character words are made of? Written out, because the phones' JS
 * engine may not know `\p{L}`. Chinese, Japanese and Korean don't put spaces
 * between words, so there each character counts by itself.
 */
function inWord(ch: string): boolean {
  const c = ch.codePointAt(0)!;
  if (ch.length > 2) return false;
  if (c < 0x80) return /[A-Za-z0-9'_]/.test(ch);
  if (c < 0xc0 || c === 0xd7 || c === 0xf7) return false;
  if (c >= 0x2000 && c <= 0x206f) return c === 0x2019 || c === 0x200c || c === 0x200d;
  return !(c >= 0x20a0 && c <= 0x2bff) && !standsAlone(ch);
}
const standsAlone = (ch: string) => {
  const c = ch.codePointAt(0)!;
  return (c >= 0x2e80 && c <= 0xa4cf) || (c >= 0xac00 && c <= 0xd7af) || (c >= 0xf900 && c <= 0xfaff) || (c >= 0xfe30 && c <= 0xfe4f) || (c >= 0xff00 && c <= 0xffef) || c >= 0x20000;
};
/** Emoji are built from several characters; one must never be cut. */
const inEmoji = (ch: string) => {
  const c = ch.codePointAt(0)!;
  return (c >= 0x1f000 && c <= 0x1ffff) || (c >= 0x2600 && c <= 0x27bf) || c === 0x200d || c === 0xfe0f || c === 0x20e3 || (c >= 0xe0020 && c <= 0xe007f);
};

function tokens(units: Unit[]): Token[] {
  const out: Token[] = [];
  let i = 0;
  while (i < units.length) {
    const u = units[i];
    const run = u.atom ? null : inEmoji(u.ch) ? inEmoji : inWord(u.ch) ? inWord : null;
    let to = i + 1;
    while (run && to < units.length && !units[to].atom && run(units[to].ch)) to++;
    out.push({ text: units.slice(i, to).map(plain).join(''), word: !/^\s$/.test(plain(u)), from: i, to });
    i = to;
  }
  return out;
}

/** One change: base characters [from, to) became this side's [mine, mineTo). */
interface Hunk {
  from: number;
  to: number;
  mine: number;
  mineTo: number;
  text: string;
}

/** Each side's changes, and where each unchanged base character is on it. */
function changes(b: Unit[], s: Unit[]): { hunks: Hunk[]; at: number[] } {
  const bt = tokens(b);
  const st = tokens(s);
  let pairs = align(
    bt.map((t) => t.text),
    st.map((t) => t.text),
    (i) => (bt[i].word ? 4 + Math.min(bt[i].text.length, 8) : 1)
  );
  // A space alone between two rewritten words is no real agreement: "Ann at"
  // -> "Bob or" is one change, not two that happen to share a space.
  const full = pairs;
  pairs = full.filter(([i, j], k) => {
    if (bt[i].word) return true;
    const [pi, pj] = full[k - 1] ?? [-1, -1];
    const [ni, nj] = full[k + 1] ?? [bt.length, st.length];
    return !(i - pi > 1 && j - pj > 1 && ni - i > 1 && nj - j > 1);
  });

  const at: number[] = b.map(() => -1);
  const hunks: Hunk[] = [];
  let from = 0;
  let mine = 0;
  const until = (to: number, mineTo: number) => {
    if (to > from || mineTo > mine) hunks.push({ from, to, mine, mineTo, text: s.slice(mine, mineTo).map(plain).join('') });
  };
  for (const [i, j] of pairs) {
    until(bt[i].from, st[j].from);
    for (let k = 0; k < bt[i].to - bt[i].from; k++) at[bt[i].from + k] = st[j].from + k;
    from = bt[i].to;
    mine = st[j].to;
  }
  until(b.length, s.length);
  return { hunks, at };
}

/** A character of the result, and where it stands in each version. */
interface Piece {
  unit: Unit;
  x: number;
  y: number;
  /** Goes on in the word before it, whatever the versions say. */
  tight?: boolean;
}

/** Null when the same words became different things: then both lines are kept. */
function mergeUnits(b: Unit[], x: Unit[], y: Unit[], X: ReturnType<typeof changes>, Y: ReturnType<typeof changes>): Unit[] | null {
  const out: Piece[] = [];
  const skipY = new Set<Hunk>();
  /** Hunks written as a joined word instead. */
  const joined = new Map<Hunk, Piece[]>();

  for (const hx of X.hunks) {
    for (const hy of Y.hunks) {
      if (hx.from === hy.from && hx.text && hy.text) {
        // The same change on both sides is made once.
        if (hx.text === hy.text && (hx.to === hy.to || hx.to > hx.from === hy.to > hy.from)) {
          skipY.add(hy);
          continue;
        }
      }
      const overlap = hx.from < hy.to && hy.from < hx.to;
      if (!overlap || !hx.text.trim() || !hy.text.trim() || hx.from === hx.to || hy.from === hy.to) continue;
      const word = joinWord(b, x, y, hx, hy);
      if (!word) return null;
      joined.set(hx, word);
      skipY.add(hy);
    }
  }

  const put = (h: Hunk, units: Unit[], isX: boolean) => {
    const word = joined.get(h);
    if (word) out.push(...word);
    else for (let k = h.mine; k < h.mineTo; k++) out.push({ unit: units[k], x: isX ? k : -1, y: isX ? -1 : k });
  };
  const gone = (hunks: Hunk[], i: number) => hunks.some((h) => h.from <= i && i < h.to);
  for (let i = 0; i <= b.length; i++) {
    const hx = X.hunks.filter((h) => h.from === i);
    const hy = Y.hunks.filter((h) => h.from === i && !skipY.has(h));
    // Words added in front of a word come before what that word became.
    for (const added of [true, false]) {
      const here = [
        ...hx.map((h) => ({ h, units: x, isX: true })),
        ...hy.map((h) => ({ h, units: y, isX: false })),
      ].filter(({ h }) => (h.from === h.to) === added);
      if (here.length === 2 && added && hugs(b, here[1].h) < hugs(b, here[0].h)) here.reverse();
      for (const { h, units, isX } of here) put(h, units, isX);
    }
    if (i < b.length && !gone(X.hunks, i) && !gone(Y.hunks, i)) {
      const ux = x[X.at[i]];
      const uy = y[Y.at[i]];
      out.push({ unit: { ...ux, marks: mergeMarks(b[i].marks, ux.marks, uy.marks) }, x: X.at[i], y: Y.at[i] });
    }
  }

  // Two words that no version had stuck together get a space.
  const units: Unit[] = [];
  out.forEach((p, i) => {
    const before = out[i - 1];
    if (before && !p.tight && isWordy(before.unit) && isWordy(p.unit)) {
      const together = (before.x >= 0 && p.x === before.x + 1) || (before.y >= 0 && p.y === before.y + 1);
      if (!together) units.push({ ch: ' ', marks: before.unit.marks.filter((m) => p.unit.marks.some((n) => sameMark(m, n))) });
    }
    units.push(p.unit);
  });
  return units;
}

/**
 * Which way an addition leans: -1 when it goes on from the text before it (the
 * "." of "hello."), 1 when it runs into the text after it, 0 for neither. The
 * other device's words must not come between.
 */
function hugs(b: Unit[], h: Hunk): number {
  const solid = (u: Unit | undefined) => !!u && plain(u) !== ' ';
  const before = solid(b[h.from - 1]) && !h.text.startsWith(' ');
  const after = solid(b[h.from]) && !h.text.endsWith(' ');
  return before === after ? 0 : before ? -1 : 1;
}

const isWordy = (u: Unit) => !u.atom && inWord(u.ch);

/**
 * Both only added letters to the same word (two people typing in it at once):
 * all the letters, in one word. Null when either replaced any.
 */
function joinWord(b: Unit[], x: Unit[], y: Unit[], hx: Hunk, hy: Hunk): Piece[] | null {
  if (hx.from !== hy.from || hx.to !== hy.to) return null;
  const was = b.slice(hx.from, hx.to).map(plain);
  const added = (units: Unit[], h: Hunk) => {
    const now = units.slice(h.mine, h.mineTo);
    const text = now.map(plain);
    let start = 0;
    while (start < was.length && was[start] === text[start]) start++;
    const extra = now.length - was.length;
    if (extra <= 0 || was.slice(start).some((c, i) => c !== text[start + extra + i])) return null;
    return { start, units: now.slice(start, start + extra) };
  };
  const ax = added(x, hx);
  const ay = added(y, hy);
  if (!ax || !ay) return null;
  const out: Unit[] = [];
  for (let i = 0; i <= was.length; i++) {
    if (ax.start === i) out.push(...ax.units);
    if (ay.start === i) out.push(...ay.units);
    if (i < was.length) out.push(b[hx.from + i]);
  }
  // Its first letter still meets its neighbour as the versions had it.
  return out.map((unit, i) => ({
    unit,
    x: i === 0 ? hx.mine : i === out.length - 1 ? hx.mineTo - 1 : -1,
    y: i === 0 ? hy.mine : i === out.length - 1 ? hy.mineTo - 1 : -1,
    tight: i > 0,
  }));
}

/** Styles each side added or took away. For one of its kind (a colour), the first side's. */
function mergeMarks(b: Mark[], x: Mark[], y: Mark[]): Mark[] {
  if (x === y) return x;
  const out: Mark[] = [];
  for (const tag of new Set([...x, ...y].map((m) => m.tag))) {
    const find = (ms: Mark[]) => ms.find((m) => m.tag === tag);
    const [mb, mx, my] = [find(b), find(x), find(y)];
    const kept = (mb && mx && sameMark(mb, mx)) || (!mb && !mx) ? my : mx;
    if (kept) out.push(kept);
  }
  return out;
}

// --------------------------------------------------------------- alignment

const MAX_TABLE = 1_000_000;

/**
 * Which of `a` is which of `b`: equal ones, in order, the heaviest choice.
 * Long stretches are first cut at things that appear once on both sides, so a
 * long note never needs a huge table.
 */
function align(a: string[], b: string[], weight: (i: number, j: number) => number): [number, number][] {
  const out: [number, number][] = [];
  const part = (a0: number, a1: number, b0: number, b1: number, cut: boolean) => {
    while (a0 < a1 && b0 < b1 && a[a0] === b[b0]) out.push([a0++, b0++]);
    const tail: [number, number][] = [];
    while (a0 < a1 && b0 < b1 && a[a1 - 1] === b[b1 - 1]) tail.push([--a1, --b1]);
    if (a0 < a1 && b0 < b1) {
      if ((a1 - a0) * (b1 - b0) <= MAX_TABLE) {
        for (const [i, j] of best(a1 - a0, b1 - b0, (i, j) => (a[a0 + i] === b[b0 + j] ? weight(a0 + i, b0 + j) : 0))) out.push([a0 + i, b0 + j]);
      } else if (cut) {
        let i = a0;
        let j = b0;
        for (const [ni, nj] of [...anchors(a, b, a0, a1, b0, b1), [a1, b1] as [number, number]]) {
          part(i, ni, j, nj, false);
          if (ni < a1) out.push([ni, nj]);
          i = ni + 1;
          j = nj + 1;
        }
      }
    }
    out.push(...tail.reverse());
  };
  part(0, a.length, 0, b.length, true);
  return out;
}

/** Things that are there once on each side, in the longest order they share. */
function anchors(a: string[], b: string[], a0: number, a1: number, b0: number, b1: number): [number, number][] {
  const where = (list: string[], from: number, to: number) => {
    const at = new Map<string, number>();
    for (let i = from; i < to; i++) at.set(list[i], at.has(list[i]) ? -1 : i);
    return at;
  };
  const inB = where(b, b0, b1);
  const pairs: [number, number][] = [];
  for (const [text, i] of where(a, a0, a1)) {
    const j = inB.get(text) ?? -1;
    if (i >= 0 && j >= 0) pairs.push([i, j]);
  }
  pairs.sort((p, q) => p[0] - q[0]);
  // Longest rising run of the second numbers.
  const ends: number[] = [];
  const back: number[] = [];
  pairs.forEach(([, j], k) => {
    let lo = 0;
    let hi = ends.length;
    while (lo < hi) {
      const mid = (lo + hi) >> 1;
      if (pairs[ends[mid]][1] < j) lo = mid + 1;
      else hi = mid;
    }
    back[k] = lo ? ends[lo - 1] : -1;
    ends[lo] = k;
  });
  const out: [number, number][] = [];
  for (let k = ends.length ? ends[ends.length - 1] : -1; k >= 0; k = back[k]) out.push(pairs[k]);
  return out.reverse();
}

/** The pairs, in order on both sides, with the highest total score. */
function best(n: number, m: number, score: (i: number, j: number) => number): [number, number][] {
  const w = m + 1;
  const table = new Float64Array((n + 1) * w);
  for (let i = n - 1; i >= 0; i--) {
    for (let j = m - 1; j >= 0; j--) {
      const s = score(i, j);
      const skip = Math.max(table[(i + 1) * w + j], table[i * w + j + 1]);
      table[i * w + j] = s > 0 ? Math.max(skip, s + table[(i + 1) * w + j + 1]) : skip;
    }
  }
  const out: [number, number][] = [];
  let i = 0;
  let j = 0;
  while (i < n && j < m) {
    const here = table[i * w + j];
    const s = score(i, j);
    if (s > 0 && here === s + table[(i + 1) * w + j + 1]) out.push([i++, j++]);
    else if (here === table[(i + 1) * w + j]) i++;
    else j++;
  }
  return out;
}
