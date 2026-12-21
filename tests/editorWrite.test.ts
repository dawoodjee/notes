import { describe, it, expect } from './harness';
import { resolveEditorWrite } from '../lib/notes/editorWrite';

const doc = (alpha: string, line14: string) =>
  `<html>\n<p>Alpha${alpha}</p>\n<p>filler one</p>\n<p>filler two</p>\n<p>filler three</p>\n<p>line 14${line14}</p>\n</html>`;

describe('editorWrite — the open editor saving over a row that may have moved', () => {
  it('writes the editor text as-is when the row is the version it knows', () => {
    const known = { raw: doc('', ''), base: doc('', '') };
    const r = resolveEditorWrite({ row: doc('', ''), html: doc('', ' mine'), known });
    expect(r).toEqual({ body: doc('', ' mine'), outcome: 'plain' });
  });

  it("keeps the other device's edit that landed while the editor held it back", () => {
    // The measured revert: the row has " ww" (from Android), the editor's text
    // was built before it and adds " mine" on another line.
    const known = { raw: doc('', ''), base: doc('', '') };
    const r = resolveEditorWrite({ row: doc(' ww', ''), html: doc('', ' mine'), known });
    expect(r.outcome).toBe('merged');
    expect(r.body).toBe(doc(' ww', ' mine'));
  });

  it("never duplicates the other device's text", () => {
    const known = { raw: doc(' zz', ''), base: doc(' zz', '') };
    const r = resolveEditorWrite({ row: doc(' zz yy', ''), html: doc(' zz', ' e'), known });
    expect(r.body).toBe(doc(' zz yy', ' e'));
    expect(r.body.split('zz').length - 1).toBe(1);
  });

  it("the editor's own previous write is not a remote change", () => {
    const known = { raw: doc('', ' a'), base: doc('', ' a') };
    const r = resolveEditorWrite({ row: doc('', ' a'), html: doc('', ' ab'), known });
    expect(r.outcome).toBe('plain');
  });

  it('a row stored in another serialisation of the same version is not a change', () => {
    // raw is what was stored (another platform's markup); base is the editor's
    // rendition. Either matching the row means nothing moved.
    const known = { raw: '<p>Alpha</p>', base: '<html>\n<p>Alpha</p>\n</html>' };
    const r = resolveEditorWrite({ row: '<p>Alpha</p>', html: '<html>\n<p>Alpha!</p>\n</html>', known });
    expect(r.outcome).toBe('plain');
  });

  it('both sides rewriting the same words is reported, not hidden', () => {
    const known = { raw: '<p>the cat sat</p>', base: '<p>the cat sat</p>' };
    const r = resolveEditorWrite({
      row: '<p>a completely different sentence now</p>',
      html: '<p>the dog sat</p>',
      known,
    });
    expect(r.outcome).toBe('partial');
  });

  it('writers outside the editor (no known version) behave as before', () => {
    const r = resolveEditorWrite({ row: doc(' ww', ''), html: doc('', ''), known: undefined });
    expect(r).toEqual({ body: doc('', ''), outcome: 'plain' });
  });

  it('a new note with no row yet is a plain write', () => {
    const r = resolveEditorWrite({ row: null, html: '<p>x</p>', known: { raw: '', base: '' } });
    expect(r.outcome).toBe('plain');
  });
});

describe('editorWrite — a save is never merged into itself (2026-12-21, iOS sim)', () => {
  // The measured bodies. B1 was saved; two Backspaces made B2. Between the two
  // saves a Fast Refresh re-ran RichEditor's mount report, which put the
  // layout's known version back to the new-note seed. The save of B2 then
  // treated everything typed since the note was created as new typing.
  const seed = '<html>\n<h1></h1>\n</html>';
  const B1 =
    '<html>\n<h1>Spacing test</h1>\n<br>\n<h2>One</h2>\n<br>\n<p>a</p>\n<h2>Two</h2>\n<p>x</p>\n</html>';
  const B2 = '<html>\n<h1>Spacing test</h1>\n<br>\n<h2>One</h2>\n<br>\n<p>a</p>\n<h2>Two</h2>\n</html>';
  const spliced =
    '<html>\n<h1>Spacing testSpacing test</h1>\n<br>\n<h2>One</h2>\n<br>\n<p>a</p>\n<h2>Two</h2>\n' +
    '<br>\n<h2>One</h2>\n<br>\n<p>a</p>\n<h2>Two</h2>\n<p>x</p>\n</html>';
  const staleKnown = { raw: '', base: seed };

  it('reproduces the splice: a stale known version merges the row into itself', () => {
    // Exactly what the editor reported on reopen -- and the merge calls it
    // 'merged', so nothing was logged.
    expect(resolveEditorWrite({ row: B1, html: B2, known: staleKnown })).toEqual({
      body: spliced,
      outcome: 'merged',
    });
  });

  it("the row being the editor's own last write means nothing to merge, whatever `known` says", () => {
    const r = resolveEditorWrite({ row: B1, html: B2, known: staleKnown, lastWritten: B1 });
    expect(r).toEqual({ body: B2, outcome: 'plain' });
  });

  it('second repro (live, no quit): known stuck at an early version, the same splice, the same guard', () => {
    // Metro, 2026-12-21 ~19:04: after a heading Return the editor showed the
    // tail after the title twice without a key being pressed -- the save's
    // merge result coming back through the watch as a "remote" version.
    const W = (b: string[]) => `<html>\n${b.join('\n')}\n</html>`;
    const s1 = ['<h1></h1>', '<br>', '<p>a</p>', '<h2>Two</h2>', '<br>', '<p>b</p>', '<h2>Three</h2>'];
    const s2 = [...s1, '<br>'];
    const known = { raw: '', base: W(['<h1></h1>', '<br>']) };
    expect(resolveEditorWrite({ row: W(s1), html: W(s2), known }).body).toBe(
      W([...s2, '<p>a</p>', '<h2>Two</h2>', '<br>', '<p>b</p>', '<h2>Three</h2>'])
    );
    expect(resolveEditorWrite({ row: W(s1), html: W(s2), known, lastWritten: W(s1) })).toEqual({
      body: W(s2),
      outcome: 'plain',
    });
  });

  it("an older write of the editor's does not hide another device's edit", () => {
    // The row moved on from what the editor last wrote: that is a real
    // remote change, and it is still merged.
    const known = { raw: doc('', ''), base: doc('', '') };
    const r = resolveEditorWrite({
      row: doc(' ww', ''),
      html: doc('', ' mine'),
      known,
      lastWritten: doc('', ''),
    });
    expect(r).toEqual({ body: doc(' ww', ' mine'), outcome: 'merged' });
  });
});
