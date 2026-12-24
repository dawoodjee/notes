import { allowAgain, editor, expect, letTheBrowserRefuse, openNotes, refuseFromNextLoad, row, test, write, type Page } from '../fixtures';

// Settings sits in the account menu on phones and in the iPad and web chrome's
// own menu elsewhere; phone width has the one plain route to it.
test.use({ viewport: { width: 390, height: 844 } });

async function enterPin(page: Page, pin: string) {
  for (const digit of pin) await page.getByRole('button', { name: digit, exact: true }).click();
}

async function lockWithPin(page: Page, pin: string) {
  await page.getByRole('button', { name: 'Account and settings' }).click();
  await page.getByRole('menuitem', { name: 'Settings' }).click();
  await page.getByText('Security', { exact: true }).click();
  await page.getByRole('switch', { name: 'Require unlock' }).click();
  await page.getByRole('button', { name: /^(Set a PIN|Use a PIN instead)$/ }).click();
  await expect(page.getByText('Choose a 6-digit PIN')).toBeVisible();
  await enterPin(page, pin);
  await expect(page.getByText('Enter it again')).toBeVisible();
  await enterPin(page, pin);
  await expect(page.getByText('Enter it again')).toBeHidden({ timeout: 30_000 });
}

test('lock with a PIN: a wrong one is refused, the right one opens the notes', async ({ page }) => {
  await openNotes(page);
  await editor(page).click();
  await page.keyboard.type('Private thought');
  await page.getByRole('button', { name: 'Back to list' }).click();
  await expect(row(page, 'Private thought')).toBeVisible();

  await lockWithPin(page, '246810');

  await page.reload();
  await expect(page.getByText('Notes are locked')).toBeVisible({ timeout: 30_000 });
  await expect(page.getByText('Private thought')).toBeHidden();
  await enterPin(page, '111111');
  await expect(page.getByText(/attempts left/)).toBeVisible({ timeout: 30_000 });
  await expect(page.getByText('Private thought')).toBeHidden();
  await enterPin(page, '246810');
  await expect(editor(page)).toContainText('Private thought', { timeout: 30_000 });
});

test('locked, and the browser refuses the keys: Try again asks for the PIN', async ({ page }) => {
  await letTheBrowserRefuse(page);
  await openNotes(page);
  await editor(page).click();
  await page.keyboard.type('Private thought');
  await page.getByRole('button', { name: 'Back to list' }).click();
  await expect(row(page, 'Private thought')).toBeVisible();
  await lockWithPin(page, '246810');

  await refuseFromNextLoad(page);
  await page.reload();
  await expect(page.getByText('Notes couldn’t start')).toBeVisible({ timeout: 30_000 });
  await allowAgain(page);
  await page.getByText('Try again', { exact: true }).click();
  await expect(page.getByText('Notes are locked')).toBeVisible({ timeout: 30_000 });
  await enterPin(page, '246810');
  await expect(editor(page)).toContainText('Private thought', { timeout: 30_000 });
});
