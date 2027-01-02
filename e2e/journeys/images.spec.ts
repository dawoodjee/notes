import { editor, expect, openNotes, row, test, write, type Page } from '../fixtures';

import { readFileSync } from 'node:fs';
import { unzipSync, strFromU8 } from 'fflate';

async function add(page: Page, bad = false) {
  const chooser = page.waitForEvent('filechooser');
  await page.getByRole('button', { name: 'Add image' }).click();
  await (await chooser).setFiles({
    name: 'photo.png', mimeType: 'image/png',
    buffer: bad ? Buffer.from('not a picture') : await editor(page).screenshot(),
  });
}

test('add, undo, redo, describe, reload offline and remove', async ({ page, context }) => {
  await openNotes(page);
  await page.evaluate(() => {
    const real = TextEncoder.prototype.encode;
    (window as any).saved = [];
    TextEncoder.prototype.encode = function(text) {
      if (text?.includes('<html>')) (window as any).saved.push(text);
      return real.call(this, text);
    };
  });
  await write(page, 'Gallery', 'Before');
  await context.setOffline(true);
  await add(page);
  const image = editor(page).locator('img[src^="blob:"]');
  await expect(image).toBeVisible();
  await expect(page.getByText('Only in your browser')).toBeVisible();
  await page.keyboard.press('ControlOrMeta+z');
  await expect(image).toHaveCount(0);
  await page.keyboard.press('ControlOrMeta+Shift+z');
  await image.click();
  const dialog = page.getByRole('dialog');
  await dialog.getByRole('button', { name: 'Zoom in' }).click();
  const download = page.waitForEvent('download');
  await dialog.getByRole('link', { name: 'Save' }).click();
  expect((await download).suggestedFilename()).toMatch(/\.(png|jpeg|webp)$/);
  await dialog.getByLabel('Description').fill('A <fox> & "水"');
  await page.keyboard.press('Escape');
  await expect(dialog).toHaveCount(0);
  await expect(image).toHaveAttribute('alt', 'A <fox> & "水"');
  await expect.poll(() => page.evaluate(() => (window as any).saved.at(-1))).toContain('alt="A &lt;fox&gt; &amp; &quot;水&quot;"');
  const saved: string[] = await page.evaluate(() => (window as any).saved);
  expect(saved.join('')).not.toMatch(/(?:blob|data|file):/);
  await context.setOffline(false);
  await page.reload();
  await expect(image).toHaveAttribute('alt', 'A <fox> & "水"');
  await editor(page).getByRole('button', { name: 'A <fox> & "水"' }).press('Enter');
  await dialog.getByRole('button', { name: 'Remove' }).click();
  await expect(image).toHaveCount(0);
  await expect(editor(page)).toContainText('Before');
});

test('unsupported file, paste and drop', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Clippings');
  await add(page, true);
  await expect(page.getByText('This browser can’t open that image.')).toBeVisible();
  for (const kind of ['paste', 'drop']) {
    await editor(page).evaluate(async (root, kind) => {
      const canvas = document.createElement('canvas');
      const blob = await new Promise<Blob>(resolve => canvas.toBlob(b => resolve(b!)));
      const data = new DataTransfer();
      data.items.add(new File([blob], 'a.png', { type: blob.type }));
      const event = new Event(kind, { bubbles: true, cancelable: true });
      Object.defineProperty(event, kind === 'paste' ? 'clipboardData' : 'dataTransfer', { value: data });
      root.dispatchEvent(event);
    }, kind);
    const pictures = editor(page).locator('img[src^="blob:"]');
    await expect(pictures).toHaveCount(kind === 'paste' ? 1 : 2);
    expect(await pictures.last().evaluate(async (el: HTMLImageElement) => {
      await el.decode();
      const ctx = document.createElement('canvas').getContext('2d')!;
      ctx.drawImage(el, 0, 0);
      return ctx.getImageData(0, 0, 1, 1).data[3];
    })).toBe(0);
  }
});

test('text copied with a picture of itself, as spreadsheets do, pastes as text', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Numbers');
  await page.keyboard.press('Enter');
  await editor(page).evaluate((root) => {
    const data = new DataTransfer();
    data.setData('text/plain', 'copied cells');
    data.setData('text/html', '<p>copied cells</p>');
    data.items.add(new File([new Uint8Array([1])], 'cells.png', { type: 'image/png' }));
    const event = new Event('paste', { bubbles: true, cancelable: true });
    Object.defineProperty(event, 'clipboardData', { value: data });
    root.dispatchEvent(event);
  });
  await expect(editor(page)).toContainText('copied cells');
  await expect(editor(page).locator('img')).toHaveCount(0);
  await expect(page.getByText('This browser can’t open that image.')).toBeHidden();
});

async function data(page: Page) {
  await page.getByRole('button', { name: 'More' }).last().click();
  await page.getByRole('menuitem', { name: 'Settings' }).click();
  await page.getByText('Data', { exact: true }).click();
}

test('an exported image opens after importing into a fresh browser', async ({ page, context }) => {
  await openNotes(page);
  await write(page, 'Postcard');
  await add(page);
  await expect(row(page, 'Postcard')).toContainText('Image');
  await data(page);
  await page.getByText('Export', { exact: true }).click();
  const download = page.waitForEvent('download');
  await page.getByText('Export', { exact: true }).last().click();
  const path = await (await download).path();
  const zip = unzipSync(readFileSync(path));
  const markdown = strFromU8(zip['Postcard.md']);
  const link = /!\[\]\(([^)]+)\)/.exec(markdown)![1];
  expect(zip[link].length).toBeGreaterThan(50);
  // WebKit's default private context cannot open the app's OPFS database.
  // A new origin in the fixture's persistent profile has independent storage.
  const otherDevice = await context.newPage();
  const fresh = new URL('/', page.url());
  fresh.hostname = 'import-' + crypto.randomUUID() + '.localhost';
  await otherDevice.goto(fresh.href);
  await expect(editor(otherDevice)).toBeVisible({ timeout: 30000 });
  await data(otherDevice);
  await otherDevice.getByText('Import', { exact: true }).click();
  const picker = otherDevice.waitForEvent('filechooser');
  await otherDevice.getByText('Choose a .zip…').click();
  await (await picker).setFiles({ name: 'cards.zip', mimeType: 'application/zip', buffer: readFileSync(path) });
  await expect(otherDevice.getByText(/Created 1,/)).toBeVisible();
  await otherDevice.reload();
  await row(otherDevice, 'Postcard').click();
  await expect(editor(otherDevice).locator('img[src^="blob:"]')).toBeVisible();
});

test('an image alone survives leaving the note and a reload', async ({ page }) => {
  await openNotes(page);
  await add(page);
  await expect(row(page, 'Image')).toBeVisible();
  await page.getByRole('button', { name: 'New note', exact: true }).click();
  await expect(editor(page)).toHaveText('');
  await page.reload();
  await row(page, 'Image').click();
  const image = editor(page).locator('img[src^="blob:"]');
  await expect(image).toBeVisible();
  expect(await image.evaluate(el => el.getBoundingClientRect().width)).toBeLessThanOrEqual(480);
});

test('a rotated camera photo goes after code, resized and stripped of EXIF', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Camera');
  await page.keyboard.press('Enter');
  await editor(page).evaluate(root => {
    const data = new DataTransfer();
    data.setData('text/html', '<codeblock><p>const count = 1</p></codeblock>');
    root.dispatchEvent(new ClipboardEvent('paste', { clipboardData: data, bubbles: true, cancelable: true }));
  });
  await editor(page).locator('codeblock').click();
  const jpeg = await page.evaluate(() => {
    const canvas = document.createElement('canvas');
    canvas.width = 3200;
    canvas.height = 1600;
    return canvas.toDataURL('image/jpeg').split(',')[1];
  });
  const bytes = Buffer.from(jpeg, 'base64');
  // APP1, little-endian TIFF, one orientation entry (6 = 90 degrees).
  const exif = Buffer.from('ffe1002245786966000049492a0008000000010012010300010000000600000000000000', 'hex');
  const picker = page.waitForEvent('filechooser');
  await page.getByRole('button', { name: 'Add image' }).click();
  await (await picker).setFiles({ name: 'camera.jpg', mimeType: 'image/jpeg',
    buffer: Buffer.concat([bytes.subarray(0, 2), exif, bytes.subarray(2)]) });
  const image = editor(page).locator('codeblock + p img[src^="blob:"]');
  await expect(image).toBeVisible();
  expect(await image.evaluate(async (el: HTMLImageElement) => {
    await el.decode();
    const file = await (await fetch(el.src)).blob();
    return [el.naturalWidth, el.naturalHeight, (await file.text()).includes('Exif')];
  })).toEqual([1024, 2048, false]);
});
