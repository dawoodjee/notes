import { editor, expect, newNote, openNotes, row, test, write } from '../fixtures';

/**
 * Leaving a note the moment you stop typing. The editor saves a second after
 * the last key, and leaving sooner used to lose that second -- or, for a new
 * note, delete it as "empty". Found by these tests on 2026-12-24. No waiting
 * between the last key and the click: that pause is what hid it.
 */
test('a new note survives opening another note straight away', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Older note');
  await page.getByRole('button', { name: 'New note', exact: true }).click();
  await expect(editor(page)).toHaveText('');
  await editor(page).click();
  await page.keyboard.type('Quick thought');
  await row(page, 'Older note').click();
  await expect(row(page, 'Quick thought')).toBeVisible();
  await page.reload();
  await expect(row(page, 'Quick thought')).toBeVisible();
});

test('the last words of an edit survive opening another note straight away', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Older note');
  await page.getByRole('button', { name: 'New note', exact: true }).click();
  await expect(editor(page)).toHaveText('');
  await write(page, 'Plan', 'call the bank');
  await page.keyboard.type(' before noon');
  await row(page, 'Older note').click();
  await expect(row(page, 'Plan')).toContainText('call the bank before noon');
});

test('the last words survive pressing New note straight away', async ({ page }) => {
  await openNotes(page);
  await editor(page).click();
  await page.keyboard.type('Quick thought');
  await page.getByRole('button', { name: 'New note', exact: true }).click();
  await expect(editor(page)).toHaveText('');
  await expect(row(page, 'Quick thought')).toBeVisible();
});

// Safari focuses the note just before its content is in.
test('the first line of a new note is its title', async ({ page }) => {
  await openNotes(page);
  await write(page, 'First');
  await expect(editor(page).locator('h1')).toHaveText('First');
  await newNote(page, 'Second');
  await expect(editor(page).locator('h1')).toHaveText('Second');
});

test('a new note left empty is still tidied away', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Older note');
  await page.getByRole('button', { name: 'New note', exact: true }).click();
  await expect(row(page, 'New Note')).toBeVisible();
  await row(page, 'Older note').click();
  await expect(row(page, 'New Note')).toBeHidden();
});
