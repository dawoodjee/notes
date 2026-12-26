import { expect, test } from '@playwright/test';

/**
 * A private window can't store notes. Safari's engine refuses the storage in
 * Playwright's own private-style windows, so this uses those, not our fixture.
 */
test('a private window says straight away that it cannot keep notes', async ({ page, browserName }) => {
  if (browserName !== 'webkit') {
    // Chrome allows it in private windows. Refuse it here, as Firefox does.
    await page.addInitScript(() => {
      StorageManager.prototype.getDirectory = () => Promise.reject(new DOMException('Refused', 'SecurityError'));
    });
  }
  await page.goto('/');
  await expect(page.getByText('This window can’t keep notes')).toBeVisible({ timeout: 8_000 });
  await expect(page.getByText('Open Notes in a normal window')).toBeVisible();
  // Deleting everything can't help here, so it isn't offered.
  await expect(page.getByText('More options')).toBeHidden();
  await expect(page.getByRole('button', { name: 'Try again' })).toBeHidden();
});
