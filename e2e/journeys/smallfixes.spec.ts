import { editor, expect, openNotes, row, test, write } from '../fixtures';

test('Find goes to the first match while you type, and Return to the next', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Garden', 'plant a fig, water the fig, prune the fig');
  await page.keyboard.press('ControlOrMeta+f');
  const find = page.getByRole('textbox', { name: 'Find' });
  await expect(find).toBeFocused();
  await page.keyboard.type('fi');
  await expect(page.getByText('1 of 3')).toBeVisible();
  // Still in the Find field: the rest of the word goes there, not in the note.
  await page.keyboard.type('g');
  await expect(find).toHaveValue('fig');
  await expect(page.getByText('1 of 3')).toBeVisible();
  await page.keyboard.press('Enter');
  await expect(page.getByText('2 of 3')).toBeVisible();
  await expect(editor(page)).toContainText('plant a fig, water the fig, prune the fig');
});

test('About names who made Notes, with a link', async ({ page }) => {
  await openNotes(page);
  await page.getByRole('button', { name: 'More options' }).last().click();
  await page.getByRole('menuitem', { name: /^About Notes/ }).click();
  await expect(page.getByText('Made by Adam Dawoodjee')).toBeVisible();
  await expect(page.getByText('adam.dawoodjee.com')).toBeVisible();
});

test.describe('on a phone', () => {
  test.use({ viewport: { width: 390, height: 844 }, hasTouch: true });

  test('choosing the folder you are in only closes the folders', async ({ page }) => {
    await openNotes(page);
    await editor(page).tap();
    await page.keyboard.type('Pocket note');
    await page.getByRole('button', { name: 'Back to list' }).tap();
    const folders = page.getByRole('button', { name: 'Back to folders' });
    await expect(row(page, 'Pocket note')).toBeVisible();
    // Count what changes in the list while the same folder is chosen again.
    await page.evaluate(() => {
      const note = Array.from(document.querySelectorAll('[role="button"]')).find((el) => el.getAttribute('aria-label') === 'Pocket note')!;
      (window as any).listed = note;
      (window as any).redrawn = 0;
      new MutationObserver((all) => ((window as any).redrawn += all.filter((m) => m.type === 'childList').length)).observe(
        note.parentElement!.parentElement!, { childList: true, subtree: true });
    });
    await folders.tap();
    await expect(row(page, 'Pocket note')).toBeHidden();
    await page.getByRole('button', { name: /^All Notes, 1 note/ }).tap();
    await expect(row(page, 'Pocket note')).toBeInViewport();
    expect(await page.evaluate(() => ({ same: (window as any).listed.isConnected, redrawn: (window as any).redrawn }))).toEqual({ same: true, redrawn: 0 });
  });
});
