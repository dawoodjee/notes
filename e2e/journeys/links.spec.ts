import { editor, expect, openNotes, test, write, type Page } from '../fixtures';

async function start(page: Page) {
  await openNotes(page);
  await write(page, 'Mountains');
  await page.keyboard.press('Enter');
  await page.keyboard.type('dolomites.org ');
  const link = editor(page).getByRole('link');
  await expect(link).toHaveAttribute('href', 'https://dolomites.org');
  return link;
}

test('Space links a domain, hover shows its address', async ({ page }) => {
  const link = await start(page);
  await link.hover();
  await expect(link).toHaveAttribute('title', 'https://dolomites.org');
});
