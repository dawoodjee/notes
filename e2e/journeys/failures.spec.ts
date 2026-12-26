import {
  editor,
  expect,
  failing,
  failingFromNextLoad,
  fromMenu,
  letTheDatabaseFail,
  newNote,
  openNotes,
  READING_FOLDERS,
  READING_NOTES,
  row,
  SAVING,
  test,
  write,
} from '../fixtures';

/**
 * Iteration 5, Stage 2: when something fails, the app says so, keeps your
 * words, and shows a way on. Each failure here is caused on purpose.
 */
test.describe('saving fails', () => {
  test.beforeEach(async ({ page }) => {
    await letTheDatabaseFail(page);
    await openNotes(page);
    await write(page, 'Plan', 'call the bank');
  });

  test('the note says so, and is saved by itself once it can be', async ({ page }) => {
    // Any reason but a full storage: that one has words of its own, below.
    const notSaved = page.getByText('Not saved yet');
    await failing(page, SAVING, 'disk I/O error');
    await page.keyboard.type(' before noon');
    await expect(notSaved).toBeVisible();
    await expect(editor(page)).toContainText('call the bank before noon');

    await failing(page, null);
    await expect(notSaved).toBeHidden({ timeout: 20_000 });
    await page.reload();
    await expect(row(page, 'Plan')).toContainText('call the bank before noon');
    await expect(editor(page)).toContainText('call the bank before noon');
  });

  test('leaving the note and coming back shows the unsaved words', async ({ page }) => {
    await newNote(page, 'Other');
    await row(page, 'Plan').click();
    await expect(editor(page)).toContainText('call the bank');
    await failing(page, SAVING);
    await page.getByText('call the bank').last().click();
    await page.keyboard.press('End');
    await page.keyboard.type(' before noon');
    await row(page, 'Other').click();
    await expect(editor(page)).toHaveText('Other');
    await expect(row(page, 'Plan')).toContainText('call the bank before noon');
    await row(page, 'Plan').click();
    await expect(editor(page)).toContainText('call the bank before noon');
    await page.getByText('call the bank before noon').last().click();
    await page.keyboard.press('End');
    await page.keyboard.type(' today');
    await expect(page.getByText('Storage full, not saved')).toBeVisible();

    await failing(page, null);
    await expect(page.getByText('Storage full, not saved')).toBeHidden({ timeout: 20_000 });
    await expect(editor(page)).toContainText('call the bank before noon today');
    await page.reload();
    await expect(row(page, 'Plan')).toContainText('call the bank before noon today');
  });

  test('a new note that could not be saved is not thrown away as empty', async ({ page }) => {
    await page.getByRole('button', { name: 'New note', exact: true }).click();
    await expect(editor(page)).toHaveText('');
    await failing(page, SAVING);
    await editor(page).click();
    await page.keyboard.type('Quick thought');
    await row(page, 'Plan').click();
    await expect(editor(page)).toContainText('call the bank');
    await expect(row(page, 'Quick thought')).toBeVisible();
    await row(page, 'Quick thought').click();
    await expect(editor(page)).toHaveText('Quick thought');
    await expect(page.getByText('Storage full, not saved')).toBeVisible();

    await failing(page, null);
    await expect(page.getByText('Storage full, not saved')).toBeHidden({ timeout: 20_000 });
    await page.reload();
    await expect(row(page, 'Quick thought')).toBeVisible();
  });

  test('closing the page with unsaved words asks first, and not otherwise', async ({ page }) => {
    const asked: string[] = [];
    page.on('dialog', async (dialog) => {
      asked.push(dialog.type());
      await dialog.accept();
    });
    await page.reload();
    await expect(editor(page)).toContainText('call the bank');
    expect(asked).toEqual([]);

    await editor(page).click();
    await failing(page, SAVING);
    await page.keyboard.type('more');
    await expect(page.getByText('Storage full, not saved')).toBeVisible();
    await page.reload();
    expect(asked).toEqual(['beforeunload']);
  });
});

/** Anything that changes a stored note or folder. */
const CHANGING_NOTES = 'UPDATE notes SET';

test.describe('an action fails', () => {
  test.beforeEach(async ({ page }) => {
    await letTheDatabaseFail(page);
    await openNotes(page);
    await write(page, 'Plan', 'call the bank');
  });

  test('deleting, pinning: says it did not happen, and works afterwards', async ({ page }) => {
    await newNote(page, 'Other');
    await failing(page, CHANGING_NOTES);
    await fromMenu(page, 'Plan', 'Pin Note');
    await expect(page.getByRole('alert')).toContainText('The note wasn’t pinned. Your storage is full.');
    await fromMenu(page, 'Plan', 'Delete');
    await expect(page.getByRole('alert')).toContainText('The note wasn’t deleted.');
    await expect(row(page, 'Plan')).toBeVisible();

    await failing(page, null);
    await fromMenu(page, 'Plan', 'Delete');
    await expect(row(page, 'Plan')).toBeHidden();
    // The line leaves by itself.
    await expect(page.getByRole('alert')).toBeHidden({ timeout: 12_000 });
  });

  test('a new note that cannot be made says so, and the open note stays', async ({ page }) => {
    await failing(page, 'INSERT INTO notes');
    await page.getByRole('button', { name: 'New note', exact: true }).click();
    await expect(page.getByRole('alert')).toContainText('A new note couldn’t be made.');
    await expect(editor(page)).toContainText('call the bank');
  });

  test('a duplicate is whole or not there at all', async ({ page }) => {
    await failing(page, SAVING);
    await fromMenu(page, 'Plan', 'Duplicate Note');
    // Made in one step, so there is no second step left to fail.
    await expect(row(page, 'Plan')).toHaveCount(2);
    await expect(page.getByRole('button', { name: 'New Note', exact: true })).toHaveCount(0);
  });

  test('Settings lists what went wrong by kind, and can clear it', async ({ page }) => {
    await failing(page, CHANGING_NOTES);
    await fromMenu(page, 'Plan', 'Pin Note');
    await expect(page.getByRole('alert')).toBeVisible();
    await failing(page, null);
    await page.getByRole('button', { name: 'More options' }).first().click();
    await page.getByRole('menuitem', { name: 'Settings' }).click();
    await page.getByRole('button', { name: 'Advanced' }).click();
    const kind = page.getByRole('button', { name: /^Other, 1 issue$/ });
    await expect(kind).toBeVisible();
    await expect(page.getByText(/Couldn't pin/)).toBeHidden();
    await kind.click();
    await expect(page.getByText(/Couldn't pin/)).toBeVisible();
    await page.getByRole('button', { name: 'Clear' }).click();
    await expect(page.getByText('Everything looks good')).toBeVisible();
  });
});

test.describe('reading fails', () => {
  test.beforeEach(async ({ page }) => {
    await letTheDatabaseFail(page);
    await openNotes(page);
    await write(page, 'Plan', 'call the bank');
  });

  test('the note list says so instead of looking empty, and Try again works', async ({ page }) => {
    await failingFromNextLoad(page, READING_NOTES);
    await page.reload();
    await expect(page.getByText('Your notes couldn’t be read')).toBeVisible({ timeout: 20_000 });
    await expect(page.getByText('No notes')).toBeHidden();
    await expect(page.getByText('0', { exact: true })).toBeHidden();
    await failing(page, null);
    await page.getByRole('button', { name: 'Try again' }).click();
    await expect(row(page, 'Plan')).toBeVisible();
    await expect(page.getByText('Your notes couldn’t be read')).toBeHidden();
  });

  test('so does the folder list, and the notes still work', async ({ page }) => {
    await failingFromNextLoad(page, READING_FOLDERS);
    await page.reload();
    await expect(row(page, 'Plan')).toBeVisible({ timeout: 20_000 });
    await page.getByRole('button', { name: /folder/i }).first().click();
    await expect(page.getByText('Your folders couldn’t be read')).toBeVisible();
    await failing(page, null);
    await page.getByRole('button', { name: 'Try again' }).click();
    await expect(page.getByText('Your folders couldn’t be read')).toBeHidden();
  });
});

test.describe('drawing fails', () => {
  // React reports every error a boundary catches.
  test.use({ allowConsole: /Broken on purpose/ });

  test('one note that cannot be drawn leaves the list working', async ({ page }) => {
    // The editor's engine watches its page with one of these; nothing else here does.
    await page.addInitScript(() => {
      const Real = window.MutationObserver;
      window.MutationObserver = class extends Real {
        constructor(callback: MutationCallback) {
          if ((window as any).breakEditor) throw new Error('Broken on purpose');
          super(callback);
        }
      };
    });
    await openNotes(page);
    await write(page, 'Plan', 'call the bank');
    await newNote(page, 'Other');
    await page.evaluate(() => void ((window as any).breakEditor = true));
    await row(page, 'Plan').click();
    await expect(page.getByText('This note couldn’t be shown')).toBeVisible();
    await expect(row(page, 'Other')).toBeVisible();

    await page.evaluate(() => void ((window as any).breakEditor = false));
    // Another note is a fresh start, and so is Try again.
    await row(page, 'Other').click();
    await expect(editor(page)).toHaveText('Other');
    await page.evaluate(() => void ((window as any).breakEditor = true));
    await row(page, 'Plan').click();
    await expect(page.getByText('This note couldn’t be shown')).toBeVisible();
    await page.evaluate(() => void ((window as any).breakEditor = false));
    await page.getByRole('button', { name: 'Try again' }).click();
    await expect(editor(page)).toContainText('call the bank');
  });

  test('Settings that cannot be drawn can be closed, and the note is still there', async ({ page }) => {
    // A sheet starts listening for Escape as it opens. Break that, once.
    await page.addInitScript(() => {
      const real = document.addEventListener;
      document.addEventListener = function (this: Document, type: string, ...rest: any[]) {
        if ((window as any).breakSheet && type === 'keydown') {
          (window as any).breakSheet = false;
          throw new Error('Broken on purpose');
        }
        return (real as any).call(this, type, ...rest);
      };
    });
    await openNotes(page);
    await write(page, 'Plan', 'call the bank');
    await page.getByRole('button', { name: 'More options' }).click();
    await expect(page.getByRole('menuitem', { name: 'Settings' })).toBeVisible();
    await page.evaluate(() => void ((window as any).breakSheet = true));
    await page.getByRole('menuitem', { name: 'Settings' }).click();
    await expect(page.getByText('Settings couldn’t be shown')).toBeVisible();
    await page.getByRole('button', { name: 'Close', exact: true }).last().click();
    await expect(page.getByText('Settings couldn’t be shown')).toBeHidden();
    await expect(editor(page)).toContainText('call the bank');
  });

  test('a list that cannot be drawn leaves the note working', async ({ page }) => {
    // Rows show the time they were edited; the editor shows none.
    await page.addInitScript(() => {
      const real = Date.prototype.getHours;
      Date.prototype.getHours = function () {
        if ((window as any).breakList) throw new Error('Broken on purpose');
        return real.call(this);
      };
    });
    await openNotes(page);
    await write(page, 'Plan', 'call the bank');
    await page.evaluate(() => void ((window as any).breakList = true));
    await page.keyboard.type(' before noon');
    await expect(page.getByText('The list couldn’t be shown')).toBeVisible();
    await page.keyboard.type(' today');
    await expect(editor(page)).toContainText('call the bank before noon today');
    await page.evaluate(() => void ((window as any).breakList = false));
    await page.getByRole('button', { name: 'Try again' }).click();
    await expect(row(page, 'Plan')).toContainText('call the bank before noon today');
  });
});

test.describe('on a phone', () => {
  test.use({ viewport: { width: 390, height: 844 }, hasTouch: true });

  test.beforeEach(async ({ page }) => {
    await letTheDatabaseFail(page);
    await openNotes(page);
    await editor(page).tap();
    await page.keyboard.type('Pocket note');
    await page.getByRole('button', { name: 'Back to list' }).tap();
    await row(page, 'Pocket note').tap();
    await expect(editor(page)).toContainText('Pocket note');
  });

  test('notes that cannot be read: the message is on screen, not behind the note that was open', async ({ page }) => {
    await failingFromNextLoad(page, READING_NOTES);
    await page.reload();
    await expect(page.getByText('Your notes couldn’t be read')).toBeVisible({ timeout: 20_000 });
    await failing(page, null);
    await page.getByRole('button', { name: 'Try again' }).tap();
    await expect(editor(page)).toContainText('Pocket note');
  });

  test('a save that fails: says so, and the list shows the words', async ({ page }) => {
    await failing(page, SAVING);
    await editor(page).tap();
    await page.keyboard.press('End');
    await page.keyboard.type(' for later');
    await expect(page.getByText('Storage full, not saved')).toBeVisible();
    await page.getByRole('button', { name: 'Back to list' }).tap();
    await expect(row(page, 'Pocket note for later')).toBeVisible();
    await row(page, 'Pocket note for later').tap();
    await expect(editor(page)).toContainText('Pocket note for later');
    await failing(page, null);
    await expect(page.getByText('Storage full, not saved')).toBeHidden({ timeout: 20_000 });
  });
});
