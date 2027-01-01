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

