import { editor, expect, newNote, openNotes, row, test, write } from '../fixtures';

test('two tabs take turns with the same notes', async ({ page, context }) => {
  await openNotes(page);
  await write(page, 'From tab one');

  const second = await context.newPage();
  await openNotes(second);
  await expect(row(second, 'From tab one')).toBeVisible();
  await newNote(second, 'From tab two');

  await page.reload();
  await expect(row(page, 'From tab one')).toBeVisible();
  await expect(row(page, 'From tab two')).toBeVisible();
});

test('offline, the app opens, saves, and keeps it once back online', async ({ page, context }) => {
  await openNotes(page);
  await write(page, 'Written online');
  // The part that works offline is ready once it controls the page.
  await page.evaluate(() => navigator.serviceWorker.ready.then(() => undefined));
  await page.reload();
  await expect.poll(() => page.evaluate(() => !!navigator.serviceWorker.controller)).toBe(true);
  // Let this load finish: the next reload would cut it off half-way.
  await expect(row(page, 'Written online')).toBeVisible({ timeout: 30_000 });

  await context.setOffline(true);
  await page.reload();
  await expect(row(page, 'Written online')).toBeVisible({ timeout: 30_000 });
  await newNote(page, 'Written offline');
  await page.reload();
  await expect(row(page, 'Written offline')).toBeVisible({ timeout: 30_000 });

  await context.setOffline(false);
  await page.reload();
  await expect(row(page, 'Written offline')).toBeVisible();
});

test.describe('Back', () => {
  // Safari's engine brings the old page out of the freezer, and that page
  // restarts itself (lib/powersync/openDatabase.web.ts), cutting off whatever
  // it had just begun to load.
  test.use({
    allowConsole:
      /Importing a module script is canceled|wasm streaming compile failed: TypeError: Load failed|falling back to ArrayBuffer instantiation|NetworkError:\s+A network error occurred/,
  });

  test('leaving for another page and pressing Back brings the notes back', async ({ page }) => {
    await openNotes(page);
    await write(page, 'Still here');
    await page.goto('/sign-in-return.html?from=test');
    await page.goBack();
    await expect(row(page, 'Still here')).toBeVisible({ timeout: 30_000 });
    await expect(editor(page)).toContainText('Still here');
  });
});
