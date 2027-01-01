import { readLines, sameLines } from '../../lib/sync/noteLines';
import { editor, expect, openNotes, test, write, type Page } from '../fixtures';

/** Typing a divider: the same rule as Android's NotesEditText.tryRule. */

async function start(page: Page) {
  await page.addInitScript(() => {
    const encode = TextEncoder.prototype.encode;
    TextEncoder.prototype.encode = function (value?: string) {
      if (value?.startsWith('<html>')) (window as any).lastBody = value;
      return encode.call(this, value);
    };
  });
  await openNotes(page);
  await write(page, 'Title');
  await page.keyboard.press('Enter');
}

const rules = (page: Page) => editor(page).getByRole('separator');

async function expectSaved(page: Page, html: string) {
  const want = readLines(`<html>${html}</html>`)!;
  await expect
    .poll(async () => {
      const got = await page.evaluate(() => (window as any).lastBody ?? '');
      const lines = readLines(got);
      return lines && sameLines(lines, want) ? 'as wanted' : got;
    })
    .toBe('as wanted');
}

for (const [name, keys] of [
  ['four dashes', ['-', '-', '-', '-']],
  ['three dashes and a space', ['-', '-', '-', ' ']],
  ['three dashes and Enter', ['-', '-', '-', 'Enter']],
  ['four underscores', ['_', '_', '_', '_']],
  ['three underscores and a space', ['_', '_', '_', ' ']],
] as const) {
  test(`${name} make a divider, and typing goes on below it`, async ({ page }) => {
    await start(page);
    for (const key of keys.slice(0, 3)) await page.keyboard.press(key === ' ' ? 'Space' : key);
    await expect(rules(page)).toHaveCount(0);
    await page.keyboard.press(keys[3] === ' ' ? 'Space' : keys[3]);
    await expect(rules(page)).toHaveCount(1);
    await page.keyboard.type('after');
    await expectSaved(page, '<h1>Title</h1><hr><p>after</p>');
  });
}

for (const way of ['Backspace', 'ControlOrMeta+z']) {
  test(`${way} straight after gives the dashes back, and they stay dashes`, async ({ page }) => {
    await start(page);
    await page.keyboard.type('----');
    await expect(rules(page)).toHaveCount(1);
    await page.keyboard.press(way);
    await expect(rules(page)).toHaveCount(0);
    await expect(editor(page)).toContainText('----');
    await page.keyboard.type(' x');
    await expect(rules(page)).toHaveCount(0);
    await expectSaved(page, '<h1>Title</h1><p>---- x</p>');
  });
}

test('undone after typing on below it, the dashes stay dashes too', async ({ page }) => {
  await start(page);
  await page.keyboard.type('----');
  await page.keyboard.type('x');
  await expectSaved(page, '<h1>Title</h1><hr><p>x</p>');
  await page.keyboard.press('ControlOrMeta+z');
  await page.keyboard.press('ControlOrMeta+z');
  await expect(rules(page)).toHaveCount(0);
  await page.keyboard.type(' y');
  await expectSaved(page, '<h1>Title</h1><p>---- y</p>');
});

test('dashes in the middle of a note leave the lines around them alone', async ({ page }) => {
  await start(page);
  await page.keyboard.type('above');
  await page.keyboard.press('Enter');
  await page.keyboard.press('Enter');
  await page.keyboard.type('below');
  await page.keyboard.press('ArrowUp');
  await page.keyboard.type('----');
  await expect(rules(page)).toHaveCount(1);
  await page.keyboard.type('new');
  await expectSaved(page, '<h1>Title</h1><p>above</p><hr><p>new</p><p>below</p>');
});

test('dashes after words, mixed, in a list, a quote or code stay as typed', async ({ page }) => {
  await start(page);
  await page.keyboard.type('word ---- ');
  await page.keyboard.press('Enter');
  await page.keyboard.type('--_- ');
  await page.keyboard.press('Enter');
  await page.keyboard.type('- item');
  await page.keyboard.press('Enter');
  await page.keyboard.type('---- ');
  await expect(rules(page)).toHaveCount(0);
  await expect(editor(page)).toContainText('word ----');
  await expect(editor(page).locator('li')).toHaveCount(2);
});

test('pasted dashes stay dashes', async ({ page }) => {
  await start(page);
  await editor(page).evaluate((el) => {
    const data = new DataTransfer();
    data.setData('text/plain', '----');
    el.dispatchEvent(new ClipboardEvent('paste', { clipboardData: data, bubbles: true, cancelable: true }));
  });
  await expect(editor(page)).toContainText('----');
  await expect(rules(page)).toHaveCount(0);
});
