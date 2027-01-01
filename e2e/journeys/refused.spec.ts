import { expect, editor, openNotes, row, test, write, type Page } from '../fixtures';

/**
 * Safari now and then refuses its own storage for a moment: "unknown transient
 * reason (e.g. out of memory)". Seen on two Macs on 2027-01-01, while the app
 * read its key, before the database was opened. Here it refuses on demand.
 */
async function refuse(page: Page, what: 'keys' | 'files', from: number, times: number) {
  await page.addInitScript(
    ([kind, first, times]) => {
      let count = times;
      const refusal = () =>
        new DOMException('The operation failed for an unknown transient reason (e.g. out of memory).', 'UnknownError');
      let asked = 0;
      const refused = () => ++asked >= first && asked < first + count;
      (window as any).asked = () => asked;
      (window as any).relent = () => void (count = 0);
      if (kind === 'keys') {
        const open = IDBFactory.prototype.open;
        IDBFactory.prototype.open = function (name, version) {
          if (name !== 'notes-secure-store' || !refused()) return open.call(this, name, version);
          const request = { error: refusal(), onerror: null as null | (() => void) };
          setTimeout(() => request.onerror?.());
          return request as unknown as IDBOpenDBRequest;
        };
      } else {
        const files = StorageManager.prototype.getDirectory;
        StorageManager.prototype.getDirectory = function () {
          return refused() ? Promise.reject(refusal()) : files.call(this);
        };
      }
    },
    [what, from, times] as const
  );
}

for (const at of [1, 3]) {
  test(`the key store refused for a moment, at question ${at}: Notes opens, with the notes in it`, async ({ page }) => {
    await openNotes(page);
    await write(page, 'Kept');
    await refuse(page, 'keys', at, 2);
    await page.reload();
    await expect(editor(page)).toBeVisible({ timeout: 30_000 });
    await expect(row(page, 'Kept')).toBeVisible();
  });
}

test('files refused for a moment on a first start: Notes opens', async ({ page }) => {
  // The first question is the check for private windows; the second clears the way for a new database.
  await refuse(page, 'files', 2, 2);
  await openNotes(page);
  expect(await page.evaluate(() => (window as any).asked())).toBeGreaterThan(3);
});

test('refused for good: Notes says so, deletes nothing, and Try again works', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Kept');
  await refuse(page, 'keys', 1, 1e9);
  await page.reload();
  await expect(page.getByText('Notes couldn’t start')).toBeVisible({ timeout: 30_000 });
  await page.evaluate(() => (window as any).relent());
  await page.getByRole('button', { name: 'Try again' }).click();
  await expect(editor(page)).toBeVisible({ timeout: 30_000 });
  await expect(row(page, 'Kept')).toBeVisible();
});
