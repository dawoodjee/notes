import { editor, expect, openNotes, row, test } from '../fixtures';

test.use({ viewport: { width: 390, height: 844 }, hasTouch: true });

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
