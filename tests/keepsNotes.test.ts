/**
 * Dividers and link styles outside the editor: blank notes, the sync merge,
 * the edit gate, and Markdown. The editors themselves are covered by
 * e2e/journeys/keeps.spec.ts, the Android app's SharedNotesTest.kt and
 * /dev-roundtrip, all on the same notes: tests/fixtures/editorNotes.json.
 */
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { describe, it, expect } from './harness';
import { isBlankNote, noteToPlainText, parseNoteContent } from '../types/note';
import { readLines, writeLines } from '../lib/sync/noteLines';
import { mergeBody } from '../lib/powersync/mergeBody';
import { sameWords } from '../lib/notes/editGate';
import { htmlToMarkdown } from '../lib/dataio/htmlToMarkdown';
import { markdownToHtml } from '../lib/dataio/markdownToHtml';


const NOTES: { name: string; html: string }[] = JSON.parse(
  readFileSync(join(__dirname, 'fixtures/editorNotes.json'), 'utf8')
);
const wrap = (body: string) => `<html>\n${body}\n</html>`;

describe('shared sample notes', () => {
  for (const { name, html } of NOTES) {
    it(`the merge reads and writes: ${name}`, () => {
      const lines = readLines(html);
      expect(lines === null).toBe(false);
      expect(writeLines(lines!)).toBe(html);
    });
  }
});

describe('a divider counts', () => {
  it('a note holding only a divider is not blank', () => {
    expect(isBlankNote(wrap('<h1></h1>\n<hr>'))).toBe(false);
    expect(isBlankNote(wrap('<h1></h1>\n<br>'))).toBe(true);
  });

  it('a divider beside text on one line is kept', () => {
    const html = wrap('<p><hr>After</p>');
    expect(writeLines(readLines(html)!)).toBe(html);
  });

  it('removing one is a change of words', () => {
    expect(sameWords(wrap('<p>a</p>\n<hr>\n<p>b</p>'), wrap('<p>a</p>\n<p>b</p>'))).toBe(false);
  });

  it('two devices: one adds a divider, the other types and styles a link', () => {
    const link = (style: string) => `<p><a href="https://example.org"${style}>Example</a></p>`;
    const merged = mergeBody(
      wrap(`<h1>T</h1>\n<p>one</p>\n<p>mid</p>\n${link('')}`),
      wrap(`<h1>T</h1>\n<p>one</p>\n<hr>\n<p>mid</p>\n${link('')}`),
      wrap(`<h1>T</h1>\n<p>one more</p>\n<p>mid</p>\n${link(' data-notes-layout="pill"')}`)
    );
    expect(merged.body).toBe(
      wrap(`<h1>T</h1>\n<p>one more</p>\n<hr>\n<p>mid</p>\n${link(' data-notes-layout="pill"')}`)
    );
  });

  it('goes out to Markdown and comes back', () => {
    const md = htmlToMarkdown(wrap('<p>a</p>\n<hr>\n<p>b</p>')).markdown;
    expect(md).toBe('a\n\n---\n\nb\n');
    const back = markdownToHtml(md);
    expect(back.html).toBe(wrap('<p>a</p>\n<hr>\n<p>b</p>'));
    expect(back.degraded.length).toBe(0);
  });

  it('beside text it goes out to Markdown on its own line', () => {
    const out = (body: string) => htmlToMarkdown(wrap(body));
    expect(out('<p>A<hr>B</p>').markdown).toBe('A\n\n---\n\nB\n');
    expect(out('<h2>A<hr>B</h2>').markdown).toBe('## A\n\n---\n\n## B\n');
    expect(out('<blockquote><p>A<hr>B</p></blockquote>').markdown).toBe('> A\n>\n> ---\n>\n> B\n');
    expect(out('<p>A<hr>B</p>').unmappedTags).toEqual([]);
  });

  it('where Markdown has no divider, the export and import say so', () => {
    for (const body of ['<ul><li>A<hr>B</li></ul>', '<codeblock><p>a<hr>b</p></codeblock>', '<p><b>A<hr>B</b></p>'])
      expect(htmlToMarkdown(wrap(body)).unmappedTags).toEqual(['hr']);
    expect(markdownToHtml('* a\n\n  ---\n').degraded).toEqual(['divider in a list']);
  });

  it('inside a quote it stays text: a quote holds only paragraphs', () => {
    expect(markdownToHtml('> a\n>\n> ---\n').html).toBe(wrap('<blockquote><p>a</p><p>---</p></blockquote>'));
  });
});
describe('image-only notes', () => {
  const picture = NOTES.find(n => n.name === 'Image alone')!.html.match(/<img[^>]+>/)![0];
  const body = wrap('<h1></h1>\n<p>' + picture + '</p>');
  it('survives blank-note removal', () => expect(isBlankNote(body)).toBe(false));
  it('has a preview', () => expect(parseNoteContent(body).preview).toBe('Image'));
  it('has readable shared text', () => expect(noteToPlainText(body)).toBe('Image'));
  it('taking the picture away counts as an edit', () =>
    expect(sameWords(body, body.replace(picture, ''))).toBe(false));
});

it('a whitespace-only description cannot make a picture blank', () => {
  const body = wrap('<p><img src="notes-image:3f0c9a52-6a1e-4c0b-9a57-0d6a1a2b3c4d" alt="  " width="24" height="32"/></p>');
  expect(isBlankNote(body)).toBe(false);
  expect(parseNoteContent(body).preview).toBe('Image');
});
