import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { readLines, sameLines } from '../../lib/sync/noteLines';
import { editor, expect, openNotes, test, type Page } from '../fixtures';

const notes: { name: string; html: string }[] = JSON.parse(
  readFileSync(join(process.cwd(), 'tests/fixtures/editorNotes.json'), 'utf8')
);

async function seed(page: Page, html: string) {
  await page.addInitScript((body) => {
    const encode = TextEncoder.prototype.encode;
    TextEncoder.prototype.encode = function (value?: string) {
      if (value?.startsWith('<html>')) {
        if (value.includes('Standin')) value = body;
        (window as any).lastBody = value;
      }
      return encode.call(this, value);
    };
  }, html);
  await openNotes(page);
  await editor(page).click();
  await page.keyboard.type('Standin');
  await expect.poll(() => saved(page)).toBe(html);
  await page.reload();
  await expect(editor(page).getByRole('separator').first()).toBeVisible();
  expect(await saved(page)).toBeUndefined();
}

const saved = (page: Page): Promise<string | undefined> => page.evaluate(() => (window as any).lastBody);

async function expectBody(page: Page, html: string) {
  const want = readLines(html)!;
  await expect.poll(async () => {
    const got = readLines((await saved(page)) ?? '');
    return got && sameLines(got, want);
  }).toBe(true);
}

for (const { name, html: sample } of notes.filter((n) =>
  ['Nested lists', 'Empty list items', 'Indented list', 'Images'].includes(n.name)
)) {
  test(`a divider survives typing in the editable paragraph of ${name}`, async ({ page }) => {
    // WebKit also loads images in detached documents, outside page.route.
    const html = sample.replace('https://example.test/a.png', '/icons/icon-192.png');
    await seed(page, html);
    await editor(page).focus();
    // Checkbox labels also contain their descendants' text.
    await editor(page).locator('p').filter({ hasText: /^Type here$/ }).evaluate((p) => getSelection()!.collapse(p.firstChild, 9));
    await page.keyboard.type('x');
    await expectBody(page, html.replace('Type here', 'Type herex'));
  });
}

test('inline rules survive editing, copy, forward delete and undo', async ({ page }) => {
  const html = '<html><h1>Rules</h1><p><hr>After</p><hr><ul><li>A<hr>B</li></ul></html>';
  await seed(page, html);
  const root = editor(page);
  await expect(root.getByRole('separator')).toHaveCount(3);
  await root.focus();
  await root.getByText('After', { exact: true }).evaluate((p) => getSelection()!.collapse(p.lastChild, 5));
  await page.keyboard.press('Delete');
  await expectBody(page, html.replace('</p><hr>', '</p>'));
  await page.keyboard.press('ControlOrMeta+z');
  await expectBody(page, html);
  await page.keyboard.press('ControlOrMeta+a');
  const copied = await root.evaluate((el) => {
    const data = new DataTransfer();
    el.dispatchEvent(new ClipboardEvent('copy', { clipboardData: data, bubbles: true, cancelable: true }));
    return data.getData('text/html');
  });
  expect(copied.match(/<hr\b/g)).toHaveLength(3);
  expect(copied).not.toContain('notes-divider');
});

for (const side of ['before', 'after']) {
  test(`paste plain text ${side} a divider`, async ({ page }) => {
    const html = '<html><h1>Paste</h1><hr><p>End</p></html>';
    await seed(page, html);
    const root = editor(page);
    await root.focus();
    await root.getByRole('separator').evaluate((rule, before) => {
      const range = document.createRange();
      if (before) range.setStartBefore(rule);
      else range.setStartAfter(rule);
      getSelection()!.collapse(range.startContainer, range.startOffset);
    }, side === 'before');
    await expect.poll(() => root.evaluate(() => getSelection()?.anchorNode?.nodeName)).toBe('P');
    await root.evaluate((el) => {
      const data = new DataTransfer();
      data.setData('text/plain', 'Hello');
      el.dispatchEvent(new ClipboardEvent('paste', { clipboardData: data, bubbles: true, cancelable: true }));
    });
    await expectBody(page, html.replace('<hr>', side === 'before' ? '<p>Hello</p><hr>' : '<hr><p>Hello</p>'));
  });
}

test('editing a link beside a rule keeps empty and unknown fields', async ({ page }) => {
  const html = '<html><h1>Styled</h1><hr><p><a href="https://example.org" data-notes-empty="" ' +
    'data-notes-style="color: red" data-notes-label="A &amp; &quot;B&quot;">Link</a></p></html>';
  await seed(page, html);
  const root = editor(page);
  await root.focus();
  await root.getByText('Link', { exact: true }).evaluate((a) => getSelection()!.collapse(a.firstChild, 2));
  await page.keyboard.type('x');
  await expectBody(page, html.replace('Link', 'Lixnk'));
});

test('Backspace removes a divider item without joining its neighbours', async ({ page }) => {
  const html = '<html><h1>Items</h1><ul><li>One</li><li><hr></li><li>Two</li></ul></html>';
  await seed(page, html);
  const root = editor(page);
  await root.focus();
  await root.getByText('Two', { exact: true }).evaluate((p) => getSelection()!.collapse(p.firstChild, 0));
  await page.keyboard.press('Backspace');
  await expectBody(page, html.replace('<li><hr></li>', ''));
  await page.keyboard.press('ControlOrMeta+z');
  await expectBody(page, html);
});
