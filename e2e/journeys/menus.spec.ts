import { editor, expect, newNote, openNotes, row, test, write } from '../fixtures';

// Safari sends one when it settles the view around the text cursor. It used to
// close the menu under the finger: the press was lost, and nothing said so.
test('a menu press counts when the page sends a stray scroll', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Keep me');
  await newNote(page, 'Bin me');
  await row(page, 'Bin me').click({ button: 'right' });
  const remove = page.getByRole('menuitem', { name: 'Delete', exact: true });
  await remove.hover();
  await page.mouse.down();
  await page.evaluate(() => document.dispatchEvent(new Event('scroll', { bubbles: true })));
  await page.mouse.up();
  await expect(row(page, 'Bin me')).toBeHidden();
  await expect(row(page, 'Keep me')).toBeVisible();
});

test('a menu press counts while words are selected in the note', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Keep me');
  await newNote(page, 'Bin me');
  await editor(page).click();
  await page.keyboard.press('ControlOrMeta+a');
  await row(page, 'Bin me').click({ button: 'right' });
  await page.getByRole('menuitem', { name: 'Delete', exact: true }).click();
  await expect(row(page, 'Bin me')).toBeHidden();
});

test('a note’s menu opens where it was clicked, with the folders showing', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Plan');
  await page.getByRole('button', { name: 'Show folders' }).click();
  // Playwright waits for the row to stop sliding before it clicks.
  await row(page, 'Plan').click({ button: 'right', position: { x: 60, y: 20 } });
  const clickedAt = (await row(page, 'Plan').boundingBox())!.x + 60;
  const first = page.getByRole('menuitem', { name: 'Pin Note', exact: true });
  await expect.poll(async () => Math.abs(((await first.boundingBox())?.x ?? 9999) - clickedAt)).toBeLessThan(24);
});
