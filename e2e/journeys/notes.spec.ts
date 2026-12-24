import { editor, expect, fromMenu, newNote, openNotes, row, test, write } from '../fixtures';

test('a note is still there after a reload', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Shopping', 'milk and eggs');
  await page.reload();
  await expect(row(page, 'Shopping')).toContainText('milk and eggs');
  await expect(editor(page)).toContainText('milk and eggs');
});

test('an edit is kept, and undo takes it back', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Shopping', 'milk');
  await page.keyboard.type(' and bread');
  await expect(row(page, 'Shopping')).toContainText('milk and bread');
  await page.reload();
  await expect(editor(page)).toContainText('milk and bread');

  await editor(page).click();
  await page.keyboard.press('ControlOrMeta+a');
  await page.keyboard.type('Gone');
  await expect(row(page, 'Gone')).toBeVisible();
  await page.keyboard.press('ControlOrMeta+z');
  await expect(row(page, 'Shopping')).toContainText('milk and bread');
});

test('each note keeps its own text', async ({ page }) => {
  await openNotes(page);
  await write(page, 'First', 'one');
  await newNote(page, 'Second', 'two');
  await row(page, 'First').click();
  await expect(editor(page)).toContainText('one');
  await expect(editor(page)).not.toContainText('two');
  await row(page, 'Second').click();
  await expect(editor(page)).toContainText('two');
});

test('a deleted note can be restored, and an emptied one is gone', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Keep me');
  await newNote(page, 'Bin me');
  await page.getByRole('button', { name: 'Show folders' }).click();

  await fromMenu(page, 'Bin me', 'Delete');
  await expect(row(page, 'Bin me')).toBeHidden();
  await page.getByRole('button', { name: /^Recently Deleted, 1 note$/ }).click();
  await page.getByRole('button', { name: 'Restore Bin me' }).click();
  await page.getByRole('button', { name: /^All Notes, 2 notes$/ }).click();
  await expect(row(page, 'Bin me')).toBeVisible();

  await fromMenu(page, 'Bin me', 'Delete');
  await page.getByRole('button', { name: /^Recently Deleted, 1 note$/ }).click();
  await page.getByRole('button', { name: 'Empty trash' }).click();
  await page.getByRole('button', { name: 'Delete All', exact: true }).click();
  await expect(page.getByRole('button', { name: /^Recently Deleted, 0 notes$/ })).toBeVisible();
  await page.reload();
  await expect(row(page, 'Keep me')).toBeVisible();
  await expect(row(page, 'Bin me')).toBeHidden();
});

test('search finds a word inside a note and hides the rest', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Garden', 'plant the tulips');
  await newNote(page, 'Kitchen', 'fix the tap');
  await page.getByRole('textbox', { name: 'Search notes' }).fill('tulip');
  await expect(row(page, 'Garden')).toBeVisible();
  await expect(row(page, 'Kitchen')).toBeHidden();
  await page.getByRole('textbox', { name: 'Search notes' }).fill('');
  await expect(row(page, 'Kitchen')).toBeVisible();
});
