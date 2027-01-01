import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { sameLines, readLines } from '../../lib/sync/noteLines';
import { editor, expect, openNotes, row, test, write, type Page } from '../fixtures';

/**
 * Editing a note here keeps what another device put in it.
 *
 * The notes are the shared samples (tests/fixtures/editorNotes.json), spelled
 * as Android writes them. They reach the real, encrypted database by swapping
 * a typed stand-in for the sample as the app encodes it, and what the app saves
 * is read at the same point.
 */
const NOTES: { name: string; html: string }[] = JSON.parse(
  readFileSync(join(process.cwd(), 'tests/fixtures/editorNotes.json'), 'utf8')
);

// Keep WebKit's service worker from bypassing the local picture stub.
test.use({ serviceWorkers: 'block', allowConsole: /blocked by Playwright/ });

async function listen(page: Page) {
  await page.addInitScript(() => {
    const w = window as any;
    w.swaps = {};
    w.saved = [];
    const real = TextEncoder.prototype.encode;
    TextEncoder.prototype.encode = function (text?: string) {
      if (text?.trimStart().startsWith('<html>')) {
        const key = Object.keys(w.swaps).find((k) => text!.includes(k));
        if (key) text = w.swaps[key];
        w.saved.push(text);
      }
      return real.call(this, text);
    };
  });
}

const saved = (page: Page): Promise<string[]> => page.evaluate(() => (window as any).saved);

/** Put `notes` in the database as another device wrote them, then start the app afresh. */
async function seed(page: Page, notes: { name: string; html: string }[]) {
  await listen(page);
  await openNotes(page);
  for (const [i, note] of notes.entries()) {
    const key = `Standin${i}x`;
    await page.evaluate(([k, html]) => void ((window as any).swaps[k] = html), [key, note.html]);
    const typed = async () => {
      await editor(page).click();
      await page.keyboard.type(key);
      await expect.poll(async () => (await saved(page)).includes(note.html)).toBe(true);
    };
    if (i > 0) {
      await page.getByRole('button', { name: 'New note', exact: true }).click();
      await expect(editor(page)).toHaveText('');
    }
    await typed();
  }
  await page.reload();
  await expect(editor(page)).toBeVisible({ timeout: 30_000 });
}

async function open(page: Page, name: string) {
  // The list steps aside while you type.
  const list = page.getByRole('button', { name: 'Show the note list' });
  await expect(list.or(row(page, name)).first()).toBeVisible();
  if (await list.isVisible()) await list.click();
  await row(page, name).click();
  await expect(editor(page).getByText(name, { exact: true })).toBeVisible();
}

/** Put the caret `offset` letters into `text`, where a click would be a guess. */
async function caretAt(page: Page, text: string, offset: number) {
  await editor(page).focus();
  await editor(page).evaluate((root, [t, n]) => {
    const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
    while (walker.nextNode()) {
      // A checkbox's hidden label repeats its item's text.
      if (walker.currentNode.parentElement!.closest('[contenteditable="false"]')) continue;
      const at = walker.currentNode.textContent!.indexOf(t as string);
      if (at >= 0) return getSelection()!.collapse(walker.currentNode, at + (n as number));
    }
    throw new Error(`no "${t}"`);
  }, [text, offset]);
}
const caretAfter = (page: Page, text: string) => caretAt(page, text, text.length);

const last = async (page: Page) => (await saved(page)).at(-1) ?? '';
const same = (a: string, b: string) => {
  const [x, y] = [readLines(a), readLines(b)];
  return !!x && !!y && sameLines(x, y);
};
const dividers = (page: Page) => editor(page).getByRole('separator');

const SIZE = 6;
for (let from = 0; from < NOTES.length; from += SIZE) {
  const some = NOTES.slice(from, from + SIZE);
  test(`a typed letter changes nothing else: ${some.map((n) => n.name).join(', ')}`, async ({ page }) => {
    test.setTimeout(120_000);
    await page.route(/^https:\/\/(images|example)\.test\//, route => route.fulfill({
      contentType: 'image/svg+xml', body: '<svg xmlns="http://www.w3.org/2000/svg" width="42" height="32"/>',
    }));
    await seed(page, some);
    for (const note of some) await open(page, note.name);
    await open(page, some[0].name);
    expect(await saved(page), 'opening a note must not write it').toEqual([]);

    for (const note of some) {
      await open(page, note.name);
      await expect(dividers(page)).toHaveCount(note.html.split('<hr>').length - 1);
      await caretAfter(page, 'Type here');
      // Or the last note's save would answer for this one.
      await page.evaluate(() => void ((window as any).saved = []));
      await page.keyboard.type('x');
      const want = note.html.replace('Type here', 'Type herex');
      await expect.poll(() => last(page), { message: note.name }).toContain('Type herex');
      const got = await last(page);
      expect.soft(same(got, want), `${note.name}\nwanted ${want}\ngot    ${got}`).toBe(true);
    }
  });
}

const DIVIDED = { name: 'Divided', html: '<html>\n<h1>Divided</h1>\n<p>Above</p>\n<hr>\n<p>Below fig</p>\n</html>' };

test('Backspace after a divider removes it, and undo brings it back', async ({ page }) => {
  await seed(page, [DIVIDED]);
  await open(page, 'Divided');
  await expect(dividers(page)).toHaveCount(1);
  await caretAt(page, 'Below fig', 0);
  await page.keyboard.press('Backspace');
  await expect(dividers(page)).toHaveCount(0);
  await expect.poll(() => last(page)).toContain('<p>Above</p>');
  expect(same(await last(page), DIVIDED.html.replace('<hr>\n', ''))).toBe(true);
  await page.keyboard.press('ControlOrMeta+z');
  await expect(dividers(page)).toHaveCount(1);
  await expect.poll(async () => same(await last(page), DIVIDED.html)).toBe(true);
});

test('text typed beside a divider goes on its own line', async ({ page }) => {
  await seed(page, [DIVIDED]);
  await open(page, 'Divided');
  await caretAfter(page, 'Above');
  await page.keyboard.press('ArrowRight');
  await page.keyboard.press('ArrowRight');
  await page.keyboard.type('new');
  await expect.poll(() => last(page)).toContain('new');
  const got = await last(page);
  expect(same(got, DIVIDED.html.replace('<hr>\n', '<hr>\n<p>new</p>\n')) || same(got, DIVIDED.html.replace('<hr>', '<p><hr>new</p>')), got).toBe(true);
});

test('copying and pasting keeps dividers and link styles, but not scripts', async ({ page }) => {
  await openNotes(page);
  await listen(page);
  await page.reload();
  await write(page, 'Pasted');
  await page.keyboard.press('Enter');
  const paste = (html: string) =>
    editor(page).evaluate((root, h) => {
      const data = new DataTransfer();
      data.setData('text/html', h);
      root.dispatchEvent(new ClipboardEvent('paste', { clipboardData: data, bubbles: true, cancelable: true }));
    }, html);
  await paste(
    '<p>a</p><hr><p><a href="https://example.org" data-notes-layout="pill" onclick="x()" data-other="1">ok</a>' +
      ' <a href="javascript:alert(1)" data-notes-layout="pill">bad</a></p>'
  );
  await expect.poll(() => last(page)).toContain('bad');
  const got = await last(page);
  expect(got).toMatch(/<p>a<\/p>\s*<hr>\s*<p>/);
  expect(got).toContain('<a href="https://example.org" data-notes-layout="pill">ok</a>');
  expect(got).not.toMatch(/javascript|onclick|data-other/);
});

test('Find paints the right word after a divider', async ({ page }) => {
  await seed(page, [DIVIDED]);
  await open(page, 'Divided');
  await page.keyboard.press('ControlOrMeta+f');
  await expect(page.getByRole('textbox', { name: 'Find' })).toBeFocused();
  await page.keyboard.type('fig');
  await expect
    .poll(() =>
      page.evaluate(() => {
        for (const highlight of (CSS as any).highlights.values()) for (const range of highlight) return String(range);
        return '';
      })
    )
    .toBe('fig');
});

test('a typed address links, extends and unlinks when broken', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Typing');
  await page.keyboard.press('Enter');
  const address = 'https://example.org';
  const link = editor(page).locator('a');
  await page.keyboard.type(address);
  await expect(link).toHaveAttribute('href', address);
  await page.keyboard.type('/path');
  await expect(link).toHaveAttribute('href', address + '/path');
  await caretAt(page, address, address.indexOf('.'));
  await page.keyboard.press('Delete');
  await expect(link).toHaveCount(0);
  await expect(editor(page)).toContainText('https://exampleorg/path');
});

test('editing the same line keeps pasted addresses and their titles', async ({ page }) => {
  await listen(page);
  await openNotes(page);
  await write(page, 'Addresses');
  await page.keyboard.press('Enter');
  const links = '<a href="https://example.org/a" data-notes-title=" A --&gt; B ]&gt; &lt;/title&gt; ">https://example.org/a</a>' +
    '<a href="https://example.org/b">https://example.org/b</a>, and';
  await editor(page).evaluate((el, html) => {
    const data = new DataTransfer();
    data.setData('text/html', html);
    el.dispatchEvent(new ClipboardEvent('paste', { clipboardData: data, bubbles: true, cancelable: true }));
  }, links);
  await caretAfter(page, 'and');
  await page.keyboard.type(' more');
  await expect.poll(() => last(page)).toContain('and more');
  expect(await last(page)).toContain(links + ' more');
});
