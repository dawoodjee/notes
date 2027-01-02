import { allowAgain, editor, expect, letTheBrowserRefuse, openNotes, refuseFromNextLoad, row, test, write, type Page } from '../fixtures';

/**
 * The key that opens this device's notes, when the browser won't hand it over.
 * Notes may only be deleted by someone choosing to.
 */

const couldNotStart = (page: Page) => page.getByText('Notes couldn’t start');

test('the browser refuses the key: Try again opens the notes', async ({ page }) => {
  await letTheBrowserRefuse(page);
  await openNotes(page);
  await write(page, 'Not to be lost');

  await refuseFromNextLoad(page);
  await page.reload();
  await expect(couldNotStart(page)).toBeVisible({ timeout: 30_000 });
  await allowAgain(page);
  await page.getByText('Try again', { exact: true }).click();
  await expect(row(page, 'Not to be lost')).toBeVisible({ timeout: 30_000 });
});

test('the browser refuses the key once: the notes are still there next time', async ({ page }) => {
  await letTheBrowserRefuse(page);
  await openNotes(page);
  await write(page, 'Not to be lost');

  await refuseFromNextLoad(page);
  await page.reload();
  await expect(couldNotStart(page)).toBeVisible({ timeout: 30_000 });
  await page.evaluate(() => sessionStorage.clear());
  await page.reload();
  await expect(row(page, 'Not to be lost')).toBeVisible({ timeout: 30_000 });
});

/** Swap the saved key ring for nonsense. */
async function damageKeys(page: Page) {
  await page.evaluate(async () => {
    const wait = <T>(r: IDBRequest<T>) =>
      new Promise<T>((ok, no) => ((r.onsuccess = () => ok(r.result)), (r.onerror = () => no(r.error))));
    const db = await wait(indexedDB.open('notes-secure-store', 1));
    const items = db.transaction('items', 'readwrite').objectStore('items');
    const good: any = await wait(items.get('notes.vault.v2'));
    await wait(items.put({ iv: good.iv, data: new Uint8Array(64).buffer }, 'notes.vault.v2'));
    db.close();
  });
}

test('damaged keys: nothing is deleted until the person chooses it', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Only copy');
  const picker = page.waitForEvent('filechooser');
  await page.getByRole('button', { name: 'Add image' }).click();
  await (await picker).setFiles({ name: 'only.png', mimeType: 'image/png', buffer: await editor(page).screenshot() });
  await expect(row(page, 'Only copy')).toContainText('Image');
  const stored = () => page.evaluate(async () => {
    const wait = <T>(r: IDBRequest<T>) => new Promise<T>((resolve, reject) => {
      r.onsuccess = () => resolve(r.result);
      r.onerror = () => reject(r.error);
    });
    const db = await wait(indexedDB.open('notes-images'));
    const files: Uint8Array[] = await wait(db.transaction('files').objectStore('files').getAll());
    db.close();
    return files.map(bytes => new TextDecoder().decode(bytes.slice(0, 4)));
  });
  expect(await stored()).toEqual(['NIM1']);
  await damageKeys(page);
  await page.reload();
  await expect(couldNotStart(page)).toBeVisible({ timeout: 30_000 });
  const files = () =>
    page.evaluate(async () => {
      const names: string[] = [];
      for await (const name of ((await navigator.storage.getDirectory()) as any).keys()) names.push(name);
      return names;
    });
  expect(await files()).toContain('notes-v2.db');

  await page.getByRole('button', { name: 'More options' }).click();
  await page.getByText('Reset this device', { exact: true }).click();
  await page.getByText('Delete local data and restart').click();
  await expect(editor(page)).toBeVisible({ timeout: 30_000 });
  await expect(row(page, 'Only copy')).toBeHidden();
  expect(await stored()).toEqual([]);

  // And it is a working app again, not just an open one.
  await write(page, 'Fresh start');
  await page.reload();
  await expect(row(page, 'Fresh start')).toBeVisible({ timeout: 30_000 });
});
