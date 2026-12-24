import { expect, fromMenu, newNote, openNotes, row, test, write, type Page } from '../fixtures';

async function makeFolder(page: Page, name: string) {
  await page.getByRole('button', { name: 'Folder options' }).click();
  await page.getByRole('menuitem', { name: 'New Folder' }).click();
  await page.getByRole('textbox', { name: 'Folder name' }).fill(name);
  await page.getByRole('button', { name: 'Create' }).click();
  await expect(page.getByRole('button', { name: `${name}, 0 notes` })).toBeVisible();
}

test('make a folder, move a note into it, and find it there after a reload', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Flights');
  await newNote(page, 'Groceries');
  await page.getByRole('button', { name: 'Show folders' }).click();
  await makeFolder(page, 'Travel');

  await fromMenu(page, 'Flights', 'Move to');
  await page.getByRole('menuitem', { name: 'Travel', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Travel, 1 note' })).toBeVisible();

  await page.reload();
  await page.getByRole('button', { name: 'Show folders' }).or(page.getByRole('button', { name: 'Hide folders' })).waitFor();
  if (await page.getByRole('button', { name: 'Show folders' }).isVisible()) {
    await page.getByRole('button', { name: 'Show folders' }).click();
  }
  await page.getByRole('button', { name: 'Travel, 1 note' }).click();
  await expect(row(page, 'Flights')).toBeVisible();
  await expect(row(page, 'Groceries')).toBeHidden();
});

test('deleting a folder never loses its notes', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Flights');
  await page.getByRole('button', { name: 'Show folders' }).click();
  await makeFolder(page, 'Travel');
  await fromMenu(page, 'Flights', 'Move to');
  await page.getByRole('menuitem', { name: 'Travel', exact: true }).click();

  await fromMenu(page, 'Travel, 1 note', 'Delete Folder');
  await page.getByRole('button', { name: /^Delete/ }).last().click();
  await expect(page.getByRole('button', { name: /^Travel, / })).toBeHidden();
  await page.getByRole('button', { name: /^(All Notes|Recently Deleted), 1 note$/ }).click();
  await expect(page.getByText('Flights').first()).toBeVisible();
});
