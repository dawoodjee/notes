/**
 * Merging two devices' versions of a note line by line
 * (lib/sync/mergeNote.ts; the table is in dev-docs/iteration-5-plan.md,
 * stage 5a). Everything goes through mergeBody, which is what the app calls.
 *
 * Every case runs both ways round, because either device may upload first and
 * the note has to come out the same.
 */
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { describe, it, expect } from './harness';
import { mergeBody } from '../lib/powersync/mergeBody';
import { isWellFormedHtml } from '../lib/notes/canonicalHtml';

const doc = (...blocks: string[]) => `<html>\n${blocks.join('\n')}\n</html>`;
const flat = (html: string) => html.replace(/\n/g, '');

/** Merge both ways round; they must agree. Whitespace between tags is not compared. */
function both(base: string, a: string, b: string): string {
  const one = mergeBody(base, a, b);
  const two = mergeBody(base, b, a);
  expect(flat(two.body)).toBe(flat(one.body));
  expect(isWellFormedHtml(one.body)).toBe(true);
  return flat(one.body);
}
const oneOf = (got: string, ...wants: string[]) => expect(wants.map(flat).includes(got) ? 'as wanted' : got).toBe('as wanted');

describe('mergeNote: the table', () => {
  const base = doc('<h1>List</h1>', '<p>buy milk today</p>', '<p>call the bank</p>');

  it('different lines changed: both', () => {
    expect(both(base, base.replace('milk', 'oat milk'), base.replace('bank', 'bank again'))).toBe(
      flat(doc('<h1>List</h1>', '<p>buy oat milk today</p>', '<p>call the bank again</p>'))
    );
  });

  it('one ticks a line, the other edits it: both', () => {
    const b = doc('<ul data-type="checkbox">', '<li>buy milk</li>', '</ul>');
    expect(both(b, b.replace('<li>', '<li checked>'), b.replace('milk', 'milk and eggs'))).toBe(
      flat(doc('<ul data-type="checkbox">', '<li checked>buy milk and eggs</li>', '</ul>'))
    );
  });

  it('one makes it a heading, the other edits it: both', () => {
    expect(both(base, base.replace('<p>call the bank</p>', '<h2>call the bank</h2>'), base.replace('the bank', 'the big bank'))).toBe(
      flat(doc('<h1>List</h1>', '<p>buy milk today</p>', '<h2>call the big bank</h2>'))
    );
  });

  it('one makes a word bold, the other adds a word: both', () => {
    expect(both(base, base.replace('milk', '<b>milk</b>'), base.replace('today', 'today please'))).toBe(
      flat(doc('<h1>List</h1>', '<p>buy <b>milk</b> today please</p>', '<p>call the bank</p>'))
    );
  });

  it('one makes a word bold, the other makes it italic: both', () => {
    const got = both(base, base.replace('milk', '<b>milk</b>'), base.replace('milk', '<i>milk</i>'));
    expect(got.includes('<b><i>milk</i></b>') || got.includes('<i><b>milk</b></i>')).toBe(true);
  });

  it('different words in one line: both, in one line', () => {
    expect(both(base, base.replace('buy', 'get'), base.replace('today', 'tomorrow'))).toBe(
      flat(doc('<h1>List</h1>', '<p>get milk tomorrow</p>', '<p>call the bank</p>'))
    );
  });

  it('both add words at the same spot: one after the other, in the same line', () => {
    oneOf(
      both(base, base.replace('today', 'today mine'), base.replace('today', 'today theirs')),
      base.replace('today', 'today mine theirs'),
      base.replace('today', 'today theirs mine')
    );
  });

  it('the same existing words changed differently: both lines, one under the other', () => {
    oneOf(
      both(base, base.replace('today', 'tomorrow'), base.replace('today', 'on Friday')),
      base.replace('<p>buy milk today</p>', '<p>buy milk tomorrow</p>\n<p>buy milk on Friday</p>'),
      base.replace('<p>buy milk today</p>', '<p>buy milk on Friday</p>\n<p>buy milk tomorrow</p>')
    );
  });

  it('the same words changed the same way: once', () => {
    const same = base.replace('today', 'tomorrow');
    expect(both(base, same.replace('List', 'My list'), same)).toBe(flat(same.replace('List', 'My list')));
  });

  it('one deletes a line, the other edits it: the edited line stays', () => {
    expect(both(base, doc('<h1>List</h1>', '<p>call the bank</p>'), base.replace('milk', 'oat milk'))).toBe(
      flat(base.replace('milk', 'oat milk'))
    );
  });

  it('one deletes a line the other left alone, or only ticked: it stays deleted', () => {
    expect(both(base, doc('<h1>List</h1>', '<p>call the bank</p>'), base.replace('bank', 'bank now'))).toBe(
      flat(doc('<h1>List</h1>', '<p>call the bank now</p>'))
    );
    const b = doc('<ul data-type="checkbox">', '<li>one</li>', '<li>two</li>', '</ul>');
    expect(both(b, b.replace('<li>one</li>\n', ''), b.replace('<li>one', '<li checked>one'))).toBe(
      flat(b.replace('<li>one</li>\n', ''))
    );
  });

  it('both add lines at the same spot: both, once each', () => {
    const add = (t: string) => base.replace('\n</html>', `\n<p>${t}</p>\n</html>`);
    oneOf(
      both(base, add('from A'), add('from B')),
      base.replace('\n</html>', '\n<p>from A</p>\n<p>from B</p>\n</html>'),
      base.replace('\n</html>', '\n<p>from B</p>\n<p>from A</p>\n</html>')
    );
    expect(both(base, add('the same'), add('the same').replace('milk', 'oat milk'))).toBe(flat(add('the same').replace('milk', 'oat milk')));
  });

  it('one moves a line, the other edits it: moved and edited, once', () => {
    const moved = doc('<h1>List</h1>', '<p>call the bank</p>', '<p>buy milk today</p>');
    expect(both(base, moved, base.replace('the bank', 'the big bank'))).toBe(flat(moved.replace('the bank', 'the big bank')));
  });
});

describe('mergeNote: typing at the same moment', () => {
  it('both go on with the same half-written word: the line is not doubled', () => {
    const b = doc('<p>say hel</p>');
    const got = both(b, doc('<p>say hello</p>'), doc('<p>say help</p>'));
    expect(got.split('say').length - 1).toBe(1);
  });

  it('40 rounds in one line, letter by letter: one line, every word once', () => {
    let base = doc('<p>shared line</p>');
    const at = (html: string, end: boolean, t: string) => (end ? html.replace('</p>', `${t}</p>`) : html.replace('<p>', `<p>${t}`));
    const back = [..."first second third fourth fifth sixth one "].reverse();
    const front = [...' alpha beta gamma delta epsilon zeta eta'];
    for (let i = 0; i < 40; i++) base = mergeBody(base, at(base, true, front[i]), at(base, false, back[i])).body;
    expect(base.match(/<p>/g)!.length).toBe(1);
    for (const w of ['alpha', 'beta', 'gamma', 'delta', 'epsilon', 'zeta', 'second', 'third', 'fourth', 'fifth', 'sixth'])
      expect(`${w} ${base.split(w).length - 1}`).toBe(`${w} 1`);
  });

  it('both add a lot to a short line: still one line', () => {
    const b = doc('<p>milk</p>');
    oneOf(
      both(b, doc('<p>milk and eggs for the weekend</p>'), doc('<p>milk from the farm shop please</p>')),
      doc('<p>milk and eggs for the weekend from the farm shop please</p>'),
      doc('<p>milk from the farm shop please and eggs for the weekend</p>')
    );
  });

  it('what goes on from a word stays on it, before what the other added', () => {
    const b = doc('<p>say hello</p>');
    expect(both(b, doc('<p>say hello!) now</p>'), doc('<p>say hello world</p>'))).toBe(flat(doc('<p>say hello!) now world</p>')));
    expect(both(doc('<p>say hello</p>'), doc('<p>say (hello</p>'), doc('<p>say again hello</p>'))).toBe(flat(doc('<p>say again (hello</p>')));
  });

  it('two deletes that meet do not glue the words around them together', () => {
    const b = doc('<p>one two three</p>');
    expect(both(b, doc('<p>one three</p>'), doc('<p>one<b> </b>three</p>')).replace(/<\/?b>/g, '')).toBe(flat(doc('<p>one three</p>')));
  });
});

describe('mergeNote: what a note is made of', () => {
  it('nested lists, kinds, skipped levels, quotes, code, links and colours come through', () => {
    const base = doc(
      '<h1>T</h1>',
      '<ul>\n<li>a<ul data-type="dash">\n<li>b</li>\n<li>c<ul data-indent="1">\n<li>deep</li>\n</ul>\n</li>\n</ul>\n</li>\n</ul>',
      '<p>then</p>',
      '<ol data-indent="2">\n<li>num</li>\n</ol>',
      '<br>',
      '<blockquote>\n<p>said</p>\n<br>\n<p>again</p>\n</blockquote>',
      '<codeblock>\n<p>x = 1</p>\n</codeblock>',
      '<p>see <a href="https://e.com/?a=1&amp;b=2">this <b>link</b></a> and <span style="color: #111111; background-color: #EEEEEE;">colour</span> &lt;b&gt; 😀</p>',
      '<p>last</p>'
    );
    const a = base.replace('last', 'last one');
    const b = base.replace('<h1>T</h1>', '<h1>Title</h1>').replace('<li>deep', '<li>very deep');
    expect(both(base, a, b)).toBe(flat(b.replace('last', 'last one')));
  });

  it('one indents an item while the other edits it', () => {
    const base = doc('<ul>\n<li>one</li>\n<li>two</li>\n</ul>');
    const nested = doc('<ul>\n<li>one<ul>\n<li>two</li>\n</ul>\n</li>\n</ul>');
    expect(both(base, nested, base.replace('two', 'two more'))).toBe(flat(nested.replace('two', 'two more')));
  });

  it('the same note in the other phone’s spelling is not an edit', () => {
    const base = doc('<p>plain😀&nbsp; x</p>', '<br>', '<p><i><b>w</b></i> end</p>');
    const android = '<html>\n<p>plain&#128512;&#160; x</p>\n<br>\n<p><b><i>w</i></b> end</p>\n</html>';
    const web = '<html><p>plain😀&nbsp; x</p><p></p><p><i><b>w</b></i> end now</p></html>';
    expect(mergeBody(base, android, web)).toEqual({ body: web, outcome: 'clean' });
  });

  it('HTML it cannot read falls back to the old merge', () => {
    const base = doc('<p>one</p>', '<table><tr><td>x</td></tr></table>', '<p>two</p>');
    const r = mergeBody(base, base.replace('one', 'one a'), base.replace('two', 'two b'));
    expect(r.body).toBe(base.replace('one', 'one a').replace('two', 'two b'));
  });
});

// ------------------------------------------------------------ random edits

type L = { id: string; k: string; lv: number; on: boolean; t: string[]; q: boolean };
const WORDS = 'milk bread call bank plan week home work idea list tea eggs notes read write walk sleep think'.split(' ');
const TAG: Record<string, string> = { ul: 'ul', ol: 'ol', dash: 'ul data-type="dash"', box: 'ul data-type="checkbox"' };

function rng(seed: number) {
  let s = (seed * 2654435761) >>> 0 || 1;
  return (n: number) => {
    s ^= s << 13; s >>>= 0;
    s ^= s >>> 17;
    s ^= s << 5; s >>>= 0;
    return s % n;
  };
}

/** Lines as the editors write them, nested lists and all. */
function write(ls: L[]): string {
  let out = '<html>\n';
  const open: { lv: number; k: string }[] = [];
  const close = () => { out += `</li>\n</${open.pop()!.k === 'ol' ? 'ol' : 'ul'}>\n`; };
  let quote = false;
  for (const l of ls) {
    const list = l.k in TAG;
    while (open.length && (!list || open[open.length - 1].lv > l.lv || (open[open.length - 1].lv === l.lv && open[open.length - 1].k !== l.k))) close();
    const q = !list && l.q;
    if (q !== quote) out += q ? '<blockquote>\n' : '</blockquote>\n';
    quote = q;
    if (!list) { const k = q ? 'p' : l.k; out += l.t.length ? `<${k}>${l.t.join(' ')}</${k}>\n` : '<br>\n'; continue; }
    const top = open[open.length - 1];
    if (top && top.lv === l.lv) out += '</li>\n';
    else {
      const skip = l.lv - (top ? top.lv + 1 : 0);
      const [name, ...rest] = TAG[l.k].split(' ');
      out += `<${name}${skip ? ` data-indent="${skip}"` : ''}${rest.length ? ' ' + rest.join(' ') : ''}>\n`;
      open.push({ lv: l.lv, k: l.k });
    }
    out += `<li${l.k === 'box' && l.on ? ' checked' : ''}>${l.t.join(' ')}`;
  }
  while (open.length) close();
  if (quote) out += '</blockquote>\n';
  return out + '</html>';
}

type Edit = (ls: L[], r: (n: number) => number, tag: string) => void;
const KINDS = ['p', 'p', 'ul', 'dash', 'box', 'ol', 'h2'];
const pick = (ls: L[], r: (n: number) => number) => ls[r(ls.length)];
const EDITS: Edit[] = [
  (ls, r, g) => { const l = pick(ls, r); if (l) l.t.splice(r(l.t.length + 1), 0, g); },
  (ls, r, g) => { const l = pick(ls, r); if (l) l.t.splice(l.t.length, 0, g); },
  (ls, r, g) => { const l = pick(ls, r); if (l?.t.length) l.t[r(l.t.length)] = g; },
  (ls, r) => { const l = pick(ls, r); if (l && l.t.length > 1) l.t.splice(r(l.t.length), 1); },
  (ls, r, g) => { ls.splice(r(ls.length + 1), 0, { id: g, k: KINDS[r(7)], lv: r(3), on: false, t: [g], q: false }); },
  (ls, r) => { const l = pick(ls, r); if (l) l.k = KINDS[r(7)]; },
  (ls, r) => { const l = pick(ls, r); if (l) l.lv = r(4); },
  (ls, r) => { const l = pick(ls, r); if (l) l.on = !l.on; },
  (ls, r) => { const l = pick(ls, r); if (l?.t.length) { const i = r(l.t.length); if (!l.t[i].includes('<')) l.t[i] = `<b>${l.t[i]}</b>`; } },
  (ls, r) => { if (ls.length < 2) return; const [l] = ls.splice(r(ls.length), 1); ls.splice(r(ls.length + 1), 0, l); },
  (ls, r) => { if (ls.length > 1) ls.splice(r(ls.length), 1); },
  // Enter in the middle of a line.
  (ls, r, g) => { const i = r(ls.length), l = ls[i]; if (l && l.t.length > 2) ls.splice(i + 1, 0, { ...l, id: g, t: l.t.splice(1 + r(l.t.length - 1)) }); },
];

const words = (html: string) => html.replace(/<\/?b>/g, '').replace(/<[^>]*>/g, ' ').split(/\s+/);
const count = (list: string[], w: string) => list.reduce((n, x) => n + (x === w ? 1 : 0), 0);

function randomProblem(seed: number, edits: number): string | null {
  const r = rng(seed * 31 + edits);
  const base: L[] = Array.from({ length: 6 + r(20) }, (_, i) => ({
    id: `id${i}`, k: KINDS[r(7)], lv: r(3), on: r(3) === 0, q: r(6) === 0,
    t: r(8) === 0 ? [] : [`id${i}`, ...Array.from({ length: 1 + r(6) }, () => WORDS[r(WORDS.length)])],
  }));
  const copy = (): L[] => base.map((l) => ({ ...l, t: [...l.t] }));
  const a = copy(), b = copy();
  for (let j = 0; j < edits; j++) {
    EDITS[r(EDITS.length)](a, r, `aa${j}zz`);
    EDITS[r(EDITS.length)](b, r, `bb${j}zz`);
  }
  const [H, A, B] = [write(base), write(a), write(b)];
  const m = mergeBody(H, A, B);
  if (!isWellFormedHtml(m.body)) return 'broken HTML';
  if (flat(mergeBody(H, B, A).body) !== flat(m.body)) return 'depends on who uploads first';
  if (m.outcome !== 'merged' && m.outcome !== 'clean') return `outcome ${m.outcome}`;
  const got = words(m.body), inA = words(A), inB = words(B);
  for (const w of new Set([...inA, ...inB])) {
    if (!/^(aa|bb)\d+zz$/.test(w)) continue;
    const n = count(got, w);
    if (n !== 1) return `typed word ${w} is there ${n} times`;
  }
  // A line neither device removed is still there. One that a device deleted,
  // and the other did not write in, is gone.
  const plain = (l: L) => l.t.join(' ').replace(/<\/?b>/g, '');
  for (const l of base) {
    if (!l.t.length) continue;
    const n = count(got, l.id);
    if (count(inA, l.id) && count(inB, l.id) && !n) return `line ${l.id} vanished`;
    const la = a.find((x) => x.id === l.id), lb = b.find((x) => x.id === l.id);
    // Deleted means its id is nowhere: Enter can carry a line's words into a new one.
    const goneA = !la && !count(inA, l.id), goneB = !lb && !count(inB, l.id);
    if (n && ((goneA && lb && plain(lb) === plain(l)) || (goneB && la && plain(la) === plain(l)))) return `deleted line ${l.id} came back`;
  }
  return null;
}

describe('mergeNote: 4,000 random notes, edited on both devices', () => {
  for (const edits of [1, 5, 20])
    it(`${edits} edit(s) on each: no word lost or repeated, whole HTML, same whoever uploads first`, () => {
      const kinds: Record<string, number> = {};
      const first: string[] = [];
      for (let seed = 1; seed <= 4000; seed++) {
        const p = randomProblem(seed, edits);
        if (!p) continue;
        const k = p.replace(/\S*\d\S*/, '…').replace(/(\d+) times/, '$1 times');
        kinds[k] = (kinds[k] ?? 0) + 1;
        if (first.length < 3) first.push(`seed ${seed}: ${p}`);
      }
      expect({ kinds, first }).toEqual({ kinds: {}, first: [] });
    });
});

/**
 * A link's address, style and page title are merged one by one, and apply to
 * the whole link. Android's NoteMerger.kt is held to the same cases: the two
 * must agree, or devices keep correcting each other.
 */
describe('mergeNote: links', () => {
  const cases: { name: string; base: string; a: string; b: string; want: string }[] = JSON.parse(
    readFileSync(join(__dirname, 'fixtures/linkMerges.json'), 'utf8')
  );
  for (const c of cases) it(c.name, () => expect(both(doc(c.base), doc(c.a), doc(c.b))).toBe(flat(doc(c.want))));

  it('two styles picked at once: one of them, the same on both devices', () => {
    const link = (layout: string) => doc(`<p><a href="https://example.org" data-notes-layout="${layout}">Example</a></p>`);
    oneOf(both(link('title'), link('pill'), link('square')), link('pill'), link('square'));
  });

  it('kept twice, each line keeps its own address', () => {
    const line = (href: string, text: string, layout = '') => doc(`<p><a href="https://${href}"${layout}>${text}</a></p>`);
    const got = both(line('a.org', 'Example'), line('b.org', 'First'), line('a.org', 'Second', ' data-notes-layout="pill"'));
    expect(/b\.org"[^>]*>First</.test(got) && /a\.org"[^>]*>Second</.test(got) ? 'own' : got).toBe('own');
  });

  it('a label changed two ways keeps both lines, both with the new style', () => {
    const link = (text: string, layout: string) => doc(`<p><a href="https://example.org" data-notes-layout="${layout}">${text}</a></p>`);
    const got = both(link('Example', 'title'), link('First', 'pill'), link('Second', 'title'));
    expect(got.split('data-notes-layout="pill"').length - 1).toBe(2);
    expect(got).toContain('>First<');
    expect(got).toContain('>Second<');
  });
});
