import { Schema, type Node as PMNode } from '@tiptap/pm/model';
import { EditorState, TextSelection, type Transaction } from '@tiptap/pm/state';

import {
  backspaceAtLineStart,
  deleteAtLineEnd,
  enterOnEmptyLine,
  moveLine, setKind,
  shiftLines,
} from '../vendor/react-native-enriched-html/src/web/formats/listLines';
import { describe, it, expect } from './harness';

/*
 * Enter, Backspace and Delete in lists, against what Apple Notes on the Mac
 * does (checked by hand 2026-12-20, dev-docs/editor-moves.md).
 *
 * Documents are written as lines: "- one", two spaces per level, "#" for a
 * numbered list, "[ ]" for a checklist, no marker for ordinary text. "|" is
 * the caret.
 */

const inner = 'paragraph (unorderedList | orderedList | checkboxList)*';
const schema = new Schema({
  nodes: {
    doc: { content: 'block+' },
    paragraph: { group: 'block', content: 'text*' },
    unorderedList: { group: 'block', content: 'listItem+', attrs: { indent: { default: 0 } } },
    orderedList: { group: 'block', content: 'listItem+', attrs: { indent: { default: 0 } } },
    checkboxList: { group: 'block', content: 'checkboxItem+', attrs: { indent: { default: 0 } } },
    listItem: { content: inner },
    checkboxItem: { content: inner, attrs: { checked: { default: false } } },
    text: {},
  },
});
const KINDS = { '-': 'unorderedList', '#': 'orderedList', '[ ]': 'checkboxList', '[x]': 'checkboxList' } as const;
type Marker = keyof typeof KINDS;

interface Row { level: number; marker: Marker | null; text: string }

function parse(source: string): Row[] {
  return source.split('\n').map((line) => {
    const m = /^( *)(?:(-|#|\[ \]|\[x\]) ?)?(.*)$/.exec(line)!;
    return { level: m[1].length / 2, marker: (m[2] as Marker) ?? null, text: m[3] };
  });
}

function build(rows: Row[]): PMNode {
  let i = 0;
  // A list inside an item at level base - 1; it skips the levels down to its first line.
  const list = (base: number): PMNode => {
    const kind = KINDS[rows[i].marker!];
    const level = rows[i].level;
    const items: PMNode[] = [];
    while (i < rows.length && rows[i].marker && rows[i].level === level && KINDS[rows[i].marker!] === kind) {
      const row = rows[i++];
      const children = [para(row.text)];
      while (i < rows.length && rows[i].marker && rows[i].level > level) children.push(list(level + 1));
      items.push(
        kind === 'checkboxList'
          ? schema.nodes.checkboxItem.create({ checked: row.marker === '[x]' }, children)
          : schema.nodes.listItem.create(null, children)
      );
    }
    return schema.nodes[kind].create({ indent: level - base }, items);
  };
  const para = (text: string) => schema.nodes.paragraph.create(null, text ? schema.text(text) : null);
  const blocks: PMNode[] = [];
  while (i < rows.length) blocks.push(rows[i].marker ? list(0) : para(rows[i++].text));
  const doc = schema.nodes.doc.create(null, blocks);
  doc.check();
  return doc;
}

function print(doc: PMNode): string {
  const out: string[] = [];
  const walk = (node: PMNode, level: number) => {
    node.forEach((child) => {
      if (child.type.name === 'paragraph') out.push(child.textContent);
      else
        child.forEach((item) => {
          const marker =
            child.type.name === 'checkboxList'
              ? item.attrs.checked ? '[x]' : '[ ]'
              : child.type.name === 'orderedList' ? '#' : '-';
          const at0 = level + child.attrs.indent;
          out.push(`${'  '.repeat(at0)}${marker} ${item.child(0).textContent}`);
          if (item.childCount > 1) {
            const at = out.length;
            walk(schema.nodes.doc.create(null, item.content.cut(item.child(0).nodeSize)), at0 + 1);
            if (out.length === at) throw new Error('empty list');
          }
        });
    });
  };
  walk(doc, 0);
  return out.join('\n');
}

function caretPos(doc: PMNode): number {
  let found = -1;
  doc.descendants((node, pos) => {
    if (node.isText && node.text!.includes('|')) found = pos + node.text!.indexOf('|');
  });
  return found;
}

function stateFrom(source: string): EditorState {
  const marked = EditorState.create({ doc: build(parse(source)) });
  const pos = caretPos(marked.doc);
  const tr = marked.tr.delete(pos, pos + 1);
  return marked.apply(tr.setSelection(TextSelection.create(tr.doc, pos)));
}

type Move = (state: EditorState) => Transaction | null;

function after(source: string, move: Move): string {
  const state = stateFrom(source);
  const tr = move(state);
  if (!tr) return 'left to the editor';
  tr.doc.check();
  return print(tr.insertText('|').doc);
}

const lines = (...all: string[]) => all.join('\n');

describe('moving a line up or down', () => {
  const up: Move = (state) => moveLine(state, -1);
  const down: Move = (state) => moveLine(state, 1);

  it('swaps with the line at its level, sub-items and caret included', () => {
    const start = lines('- one', '  - a', '- t|wo', '  - b', '- three');
    expect(after(start, up)).toBe(lines('- t|wo', '  - b', '- one', '  - a', '- three'));
    expect(after(start, down)).toBe(lines('- one', '  - a', '- three', '- t|wo', '  - b'));
  });
  it('keeps a sub-item under its parent', () => {
    expect(after(lines('- one', '  - |a', '- two'), up)).toBe('left to the editor');
    expect(after(lines('- one', '  - |a', '- two'), down)).toBe('left to the editor');
  });
});

describe('Backspace at the start of a bullet, as Apple Notes', () => {
  it('joins the bullet above, and nothing else moves', () => {
    expect(after(lines('- one', '- |two', '  - a', '  - b', '- three'), backspaceAtLineStart)).toBe(
      lines('- one|two', '  - a', '  - b', '- three')
    );
  });
  it('joins a first sub-bullet to its parent; the next one stays a sub-bullet', () => {
    expect(after(lines('- two', '  - |a', '  - b', '- three'), backspaceAtLineStart)).toBe(
      lines('- two|a', '  - b', '- three')
    );
  });
  it('leaves its own sub-bullets where they are when it joins its parent', () => {
    expect(after(lines('- two', '  - |a', '    - x', '    - y', '  - b'), backspaceAtLineStart)).toBe(
      lines('- two|a', '    - x', '    - y', '  - b')
    );
  });
  it('joins the line above even when that is a sub-bullet', () => {
    expect(after(lines('- two', '  - a', '  - b', '- |three'), backspaceAtLineStart)).toBe(
      lines('- two', '  - a', '  - b|three')
    );
  });
  it('takes the first bullet out of the list', () => {
    expect(after(lines('Title', '- |one', '- two', '  - a'), backspaceAtLineStart)).toBe(
      lines('Title', '|one', '- two', '  - a')
    );
  });
  it('removes an empty sub-bullet', () => {
    expect(after(lines('- two', '  - |', '- three'), backspaceAtLineStart)).toBe(lines('- two|', '- three'));
  });
  it('joins across a change of list, keeping ticks', () => {
    expect(after(lines('- one', '[x] |two', '[x] three'), backspaceAtLineStart)).toBe(
      lines('- one|two', '[x] three')
    );
  });
  it('leaves the middle of a line to the editor', () => {
    expect(after(lines('- one', '- t|wo'), backspaceAtLineStart)).toBe('left to the editor');
  });
});

describe('Delete at the end of a bullet', () => {
  it('pulls the next bullet up instead of indenting it', () => {
    expect(after(lines('- one|', '- two', '  - a', '- three'), deleteAtLineEnd)).toBe(
      lines('- one|two', '  - a', '- three')
    );
  });
  it('pulls up a first sub-bullet', () => {
    expect(after(lines('- two|', '  - a', '  - b'), deleteAtLineEnd)).toBe(lines('- two|a', '  - b'));
  });
  it('pulls ordinary text into the last bullet', () => {
    expect(after(lines('- one', '  - a|', 'text', 'more'), deleteAtLineEnd)).toBe(
      lines('- one', '  - a|text', 'more')
    );
  });
  it('pulls the first bullet up into ordinary text', () => {
    expect(after(lines('text|', '- one', '- two'), deleteAtLineEnd)).toBe(lines('text|one', '- two'));
  });
  it('does nothing special at the end of the note', () => {
    expect(after(lines('- one', '- two|'), deleteAtLineEnd)).toBe('left to the editor');
  });
});

describe('Enter on an empty bullet', () => {
  it('leaves the list, and the bullets below stay a list', () => {
    expect(after(lines('- one', '- |', '- two', '  - a'), enterOnEmptyLine)).toBe(
      lines('- one', '|', '- two', '  - a')
    );
  });
  it('leaves the list even when the empty bullet has sub-bullets', () => {
    expect(after(lines('- one', '- |', '  - a', '  - b', '- two'), enterOnEmptyLine)).toBe(
      lines('- one', '|', '  - a', '  - b', '- two')
    );
  });
  it('comes out one level from a sub-bullet; those below keep their indent', () => {
    expect(after(lines('- one', '  - a', '  - |', '  - b', '- two'), enterOnEmptyLine)).toBe(
      lines('- one', '  - a', '- |', '  - b', '- two')
    );
  });
});

const shift = (by: 1 | -1): Move => (state) => shiftLines(state, state.selection.from, state.selection.to, by);

describe('a list that starts indented', () => {
  it('keeps sub-bullets where they are when their parent becomes text', () => {
    expect(after(lines('- |one', '  - a', '    - x', '- two'), backspaceAtLineStart)).toBe(
      lines('|one', '  - a', '    - x', '- two')
    );
  });
  it('keeps sub-bullets indented below a blank line, and lets them join again', () => {
    const blank = lines('- one', '|', '  - a', '  - b');
    expect(after(lines('- one', '- |', '  - a', '  - b'), enterOnEmptyLine)).toBe(blank);
  });
  it('indents the first bullet; its sub-bullet stays put', () => {
    expect(after(lines('Title', '- |one', '  - a', '- two'), shift(1))).toBe(
      lines('Title', '  - |one', '  - a', '- two')
    );
  });
  it('brings it back out, and the list is one list again', () => {
    expect(after(lines('  - |one', '- two'), shift(-1))).toBe(lines('- |one', '- two'));
    const state = stateFrom(lines('  - |one', '- two'));
    expect(shift(-1)(state)!.doc.childCount).toBe(1);
  });
  it('goes one deeper than the line above, no further', () => {
    expect(after(lines('- one', '- |two'), shift(1))).toBe(lines('- one', '  - |two'));
    expect(after(lines('- one', '  - |two'), shift(1))).toBe('left to the editor');
  });
  it('stops at the top level and at the deepest start', () => {
    expect(after('- |one', shift(-1))).toBe('left to the editor');
    expect(after(`${'  '.repeat(8)}- |one`, shift(1))).toBe('left to the editor');
  });
  it('outdents a bullet, and the ones below it stay', () => {
    expect(after(lines('- one', '  - a', '  - |b', '  - c'), shift(-1))).toBe(
      lines('- one', '  - a', '- |b', '  - c')
    );
  });
  it('keeps each kind when bullets and checkboxes share a level', () => {
    expect(after(lines('- one', '  - a', '[x] |b', '[ ] c'), shift(1))).toBe(
      lines('- one', '  - a', '  [x] |b', '[ ] c')
    );
  });
  it('leaves the list from an indented first bullet', () => {
    expect(after(lines('  - |one', '  - two'), backspaceAtLineStart)).toBe(lines('|one', '  - two'));
  });
});

describe('a sub-item only moves when you act on it (patch 0019)', () => {
  it('outdents a parent and leaves its sub-items two levels under it', () => {
    expect(after(lines('- one', '  - |a', '    - x', '    - y', '- two'), shift(-1))).toBe(
      lines('- one', '- |a', '    - x', '    - y', '- two')
    );
  });
  it('indents it back, and the gap closes', () => {
    expect(after(lines('- one', '- |a', '    - x', '- two'), shift(1))).toBe(
      lines('- one', '  - |a', '    - x', '- two')
    );
  });
  it('indents a parent alone: its sub-item becomes its sibling', () => {
    expect(after(lines('- one', '- |a', '  - x'), shift(1))).toBe(lines('- one', '  - |a', '  - x'));
  });
  it('moves every line in a selection, keeping their shape', () => {
    const state = stateFrom(lines('- one', '  - |a', '    - x', '  - b'));
    let to = -1;
    state.doc.descendants((node, pos) => { if (node.text === "b") to = pos + 1; });
    const tr = shiftLines(state, state.selection.from, to, -1)!;
    expect(print(tr.doc)).toBe(lines('- one', '- a', '  - x', '- b'));
  });
  it('keeps a gap through Enter on an empty line above it', () => {
    expect(after(lines('- one', '  - |', '    - x'), enterOnEmptyLine)).toBe(lines('- one', '- |', '    - x'));
  });
  it('keeps a gap under a line of another kind', () => {
    expect(after(lines('# one', '# |two', '      [ ] x', '    - y', '# three'), shift(1))).toBe(
      lines('# one', '  # |two', '      [ ] x', '    - y', '# three')
    );
  });
  it('moves a line with its gapped sub-items, gap kept', () => {
    expect(after(lines('- one', '- |two', '    - x', '- three'), (s) => moveLine(s, 1))).toBe(
      lines('- one', '- three', '- |two', '    - x')
    );
  });
  it('stops a sub-item from indenting past the line above', () => {
    expect(after(lines('- one', '    - |x'), shift(1))).toBe('left to the editor');
  });
});

describe('changing the kind of a line', () => {
  const kind = (list: string | null, item: string | null = 'listItem'): Move => (state) => setKind(state, list, item);
  it('changes a parent and leaves its sub-bullets', () => {
    expect(after(lines('- o|ne', '  - a', '- two'), kind('orderedList'))).toBe(lines('# o|ne', '  - a', '- two'));
  });
  it('changes a sub-bullet in the middle; every indent stays', () => {
    expect(after(lines('- one', '  - a', '  - b|', '  - c'), kind('checkboxList', 'checkboxItem'))).toBe(
      lines('- one', '  - a', '  [ ] b|', '  - c')
    );
  });
  it('keeps sub-points of several kinds inside their parent, as the phone stores them', () => {
    const doc = after(lines('- one|', '  [ ] a', '  - b', '    # deep', '    - deeper', '  # c', '- two'), kind('orderedList'));
    expect(doc).toBe(lines('# one|', '  [ ] a', '  - b', '    # deep', '    - deeper', '  # c', '- two'));
  });
  it('turns a parent into text and leaves its sub-bullets', () => {
    expect(after(lines('- o|ne', '  - a', '- two'), kind(null, null))).toBe(lines('o|ne', '  - a', '- two'));
  });
  it('leaves ordinary text to the editor', () => {
    expect(after(lines('te|xt', '- one'), kind('orderedList'))).toBe('left to the editor');
  });
});

describe('every move, on random lists', () => {
  it('never loses text and never changes lines outside the one it acts on', () => {
    let seed = 7;
    // The high bits: the low ones of this kind of generator repeat quickly.
    const rand = (n: number) => {
      seed = (seed * 16807) % 2147483647;
      return Math.floor((seed / 2147483647) * n);
    };
    const bad: string[] = [];
    for (let round = 0; round < 3000; round++) {
      const rows: Row[] = [];
      let level = 0;
      for (let i = 0; i < 3 + rand(6); i++) {
        // Mostly one deeper at most, sometimes a gap.
        level = i === 0 ? rand(3) : rand(4) === 0 ? level + 2 : rand(level + 2);
        rows.push({ level, marker: '-', text: rand(4) === 0 ? '' : `t${i}` });
      }
      const at = rand(rows.length);
      const move = [backspaceAtLineStart, deleteAtLineEnd, enterOnEmptyLine][rand(3)];
      const before = rows.map((r) => ({ ...r }));
      rows[at].text = move === deleteAtLineEnd ? `${rows[at].text}|` : `|${rows[at].text}`;
      const source = rows.map((r) => `${'  '.repeat(r.level)}- ${r.text}`).join('\n');
      const result = after(source, move);
      if (result === 'left to the editor') continue;

      // The line that goes, and the end of its sub-bullets.
      const gone = move === deleteAtLineEnd ? at + 1 : at;
      let end = gone + 1;
      while (end < before.length && before[end].level > before[gone].level) end++;
      const tail = (all: string[]) => all.slice(all.length - (before.length - end));
      const plain = before.map((r) => `${'  '.repeat(r.level)}- ${r.text}`);
      const got = result.split('\n');
      const sameText = got.join('').replace(/[- |]/g, '') === plain.join('').replace(/[- |]/g, '');
      const sameBelow = end >= before.length || tail(got).join('\n') === tail(plain).join('\n');
      const sameAbove = got.slice(0, Math.max(gone - 1, 0)).join('\n') === plain.slice(0, Math.max(gone - 1, 0)).join('\n');
      // Its sub-bullets stay exactly where they were (patch 0019).
      const fromEnd = (i: number) => got.length - (before.length - i);
      const indent = (line: string) => /^ */.exec(line)![0].length / 2;
      const lifts = before.slice(gone + 1, end).map((r, i) => r.level - indent(got[fromEnd(gone + 1 + i)]));
      const sameShape = lifts.every((by) => by === 0);
      if (!sameText || !sameBelow || !sameAbove || !sameShape) bad.push(`${source}\n=>\n${result}`);
    }
    expect(bad.slice(0, 2).join('\n\n')).toBe('');
  });
});
