import type { Page } from '@playwright/test';

import { editor, expect, openNotes, row, test } from '../fixtures';

test.use({ viewport: { width: 390, height: 844 }, hasTouch: true });

/** To another app and back, as the page hears it. */
async function switchApps(page: Page) {
  for (const state of ['hidden', 'visible']) {
    await page.evaluate((v) => {
      Object.defineProperty(document, 'visibilityState', { value: v, configurable: true });
      document.dispatchEvent(new Event('visibilitychange'));
    }, state);
  }
  // Until the app has settled: its saving asks the database, which answers in turn.
  await page.evaluate(() => new Promise((done) => requestAnimationFrame(() => requestAnimationFrame(done))));
}

test('phone-sized: write, go back to the list, search, open, reload', async ({ page }) => {
  await openNotes(page);
  await editor(page).tap();
  await page.keyboard.type('Pocket note');
  await page.getByRole('button', { name: 'Back to list' }).tap();
  await expect(row(page, 'Pocket note')).toBeVisible();

  await page.getByRole('textbox', { name: 'Search notes' }).fill('nothing like it');
  await expect(row(page, 'Pocket note')).toBeHidden();
  await page.getByRole('textbox', { name: 'Search notes' }).fill('pocket');
  await row(page, 'Pocket note').tap();
  await expect(editor(page)).toContainText('Pocket note');

  await page.reload();
  await expect(editor(page)).toContainText('Pocket note', { timeout: 30_000 });
});

// An empty note used to be thrown away when you switched apps, which left a
// phone on "Select a note or create a new one." with no way back.
test('phone-sized: a new note is still there after a look at another app', async ({ page }) => {
  await openNotes(page);
  await editor(page).tap();
  await page.keyboard.type('Pocket note');
  await page.getByRole('button', { name: 'Back to list' }).tap();
  await page.getByRole('button', { name: 'New note', exact: true }).tap();
  await expect(editor(page)).not.toContainText('Pocket note');
  await switchApps(page);
  await editor(page).tap();
  await page.keyboard.type('Looked it up');
  await page.getByRole('button', { name: 'Back to list' }).tap();
  await expect(row(page, 'Looked it up')).toBeVisible();

  // Left empty, it still goes when you go back to the list.
  await page.getByRole('button', { name: 'New note', exact: true }).tap();
  await expect(editor(page)).not.toContainText('Looked it up');
  await switchApps(page);
  await page.getByRole('button', { name: 'Back to list' }).tap();
  await expect(row(page, 'Looked it up')).toBeVisible();
  await expect(row(page, 'New Note')).toBeHidden();
});
