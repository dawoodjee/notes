import { editor, expect, openNotes, test, write, type Page } from '../fixtures';

async function settings(page: Page) {
  await page.getByRole('button', { name: 'More' }).last().click();
  await page.getByRole('menuitem', { name: 'Settings' }).click();
}

test('code panels match Android spacing', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Code');
  await page.keyboard.press('Enter');
  await editor(page).evaluate(root => {
    const data = new DataTransfer();
    data.setData('text/html', '<codeblock><p>let x = 1</p></codeblock>');
    root.dispatchEvent(new ClipboardEvent('paste', { clipboardData: data, bubbles: true, cancelable: true }));
  });
  const code = editor(page).locator('codeblock');
  await expect(code).toHaveCSS('padding-inline-start', '12px');
  await expect(code).toHaveCSS('font-size', '13px');
});

test('Editor preferences include the optional date and new link style', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Diary');
  await settings(page);
  await page.getByText('Editor', { exact: true }).click();
  await page.getByRole('switch', { name: 'Last edited date' }).click();
  await page.getByText('Style for new links').click();
  await page.getByText('Pill', { exact: true }).click();
  await page.reload();
  await page.getByText('Diary', { exact: true }).first().click();
  await expect(page.getByLabel('Last edited date')).toBeVisible();
});

test('Midnight is local and restores the previous colours', async ({ page }) => {
  await openNotes(page);
  await settings(page);
  await page.getByText('Appearance', { exact: true }).click();
  await page.getByText('Midnight', { exact: true }).click();
  await page.reload();
  const restore = page.getByRole('button', { name: 'Restore previous theme' });
  await expect(restore).toBeVisible();
  await expect(editor(page)).toHaveCSS('color', 'rgb(140, 142, 134)');
  await restore.click();
  await expect(editor(page)).not.toHaveCSS('color', 'rgb(140, 142, 134)');
});
