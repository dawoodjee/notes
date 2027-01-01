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

test('edit, undo and remove from the context menu', async ({ page }) => {
  const link = await start(page);
  await link.click();
  await page.getByRole('button', { name: 'More', exact: true }).click();
  await page.getByRole('button', { name: 'Edit', exact: true }).click();
  await page.getByLabel('Words').fill('Alps');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(link).toHaveText('Alps');
  await page.keyboard.press('ControlOrMeta+z');
  await expect(link).toHaveText('dolomites.org');
  await link.click({ button: 'right' });
  await page.getByRole('button', { name: 'Remove', exact: true }).click();
  await expect(link).toHaveCount(0);
});

test('keyboard link form returns focus', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Mountains');
  await page.keyboard.press('ControlOrMeta+k');
  await expect(page.getByLabel('Address', { exact: true })).toBeFocused();
  await page.keyboard.press('Escape');
  await expect(editor(page)).toBeFocused();
});

for (const style of ['Pill', 'Wide']) {
  test(style + ' is one unit for deletion and undo', async ({ page }) => {
    const link = await start(page);
    await link.click({ button: 'right' });
    const popup = page.getByRole('dialog', { name: 'Link' });
    await popup.getByRole('button', { name: 'Style' }).click();
    await popup.getByRole('button', { name: style }).click();
    await expect(link).toHaveText('dolomites.org');
    expect((await link.boundingBox())!.height).toBeGreaterThanOrEqual(54);
    await page.keyboard.press('Backspace');
    await expect(link).toHaveCount(0);
    await page.keyboard.press('ControlOrMeta+z');
    await expect(link).toHaveCount(1);
  });
}
