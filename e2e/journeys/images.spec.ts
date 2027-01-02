import { editor, expect, openNotes, test, write, type Page } from '../fixtures';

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
  await write(page, 'Gallery', 'Before');
  await context.setOffline(true);
  await add(page);
  const image = editor(page).locator('img[src^="blob:"]');
  await expect(image).toBeVisible();
  await expect(page.getByText('Only in this browser')).toBeVisible();
  await page.keyboard.press('Control+z');
  await expect(image).toHaveCount(0);
  await page.keyboard.press('Control+Shift+z');
  await image.click();
  const dialog = page.getByRole('dialog');
  await dialog.getByRole('button', { name: 'Zoom in' }).click();
  await dialog.getByLabel('Description').fill('A <fox> & "水"');
  await page.keyboard.press('Escape');
  await expect(dialog).toHaveCount(0);
  await expect(image).toHaveAttribute('alt', 'A <fox> & "水"');
  await context.setOffline(false);
  await page.reload();
  await expect(image).toHaveAttribute('alt', 'A <fox> & "水"');
  await image.click();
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
    await expect(editor(page).locator('img[src^="blob:"]')).toHaveCount(kind === 'paste' ? 1 : 2);
  }
});
