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

test('double click and modifier clicks open a protected tab', async ({ page }) => {
  await page.addInitScript(() => {
    (window as any).opened = [];
    window.open = (...args) => { (window as any).opened.push(args); return null; };
  });
  const link = await start(page);
  await link.dblclick();
  await link.click({ modifiers: ['ControlOrMeta'] });
  expect(await page.evaluate(() => (window as any).opened)).toEqual([
    ['https://dolomites.org', '_blank', 'noopener,noreferrer'],
    ['https://dolomites.org', '_blank', 'noopener,noreferrer'],
  ]);
});

test.describe('local picture stub', () => {
  // WebKit passes service worker requests straight to the network, past page.route.
  test.use({ serviceWorkers: 'block', allowConsole: /blocked by Playwright/ });

  test('a narrow window keeps cards and controls inside, with only a private picture request', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    let referringPage: string | undefined;
    await page.route('https://images.test/**', route => {
      referringPage = route.request().headers().referer;
      return route.fulfill({ contentType: 'image/svg+xml', body: '<svg xmlns="http://www.w3.org/2000/svg" width="42" height="32"/>' });
    });
    await openNotes(page);
    await editor(page).click();
    await page.keyboard.type('Trip');
    await page.keyboard.press('Enter');
    await editor(page).evaluate(root => {
      const data = new DataTransfer();
      data.setData('text/html', '<p><a href="https://alps.test" data-notes-layout="square" data-notes-image="https://images.test/peak.svg">Peak</a></p>');
      root.dispatchEvent(new ClipboardEvent('paste', { clipboardData: data, bubbles: true, cancelable: true }));
    });
    const link = editor(page).getByRole('link');
    await expect.poll(() => link.locator('img').evaluate((img: HTMLImageElement) => img.naturalWidth)).toBe(42);
    expect(referringPage).toBeUndefined();
    await link.click();
    const popup = page.getByRole('dialog', { name: 'Link' });
    await expect(popup).toBeVisible();
    for (const el of [link, popup]) {
      const rect = (await el.boundingBox())!;
      expect(rect.x).toBeGreaterThanOrEqual(0);
      expect(rect.x + rect.width).toBeLessThanOrEqual(390);
    }
  });
});

test('removing an address stays removed when typing elsewhere', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Trip', 'https://alps.test');
  await page.keyboard.press('Space');
  const link = editor(page).getByRole('link');
  await link.click({ button: 'right' });
  await page.getByRole('dialog', { name: 'Link' }).getByText('Remove').click();
  await page.keyboard.press('End');
  await page.keyboard.type('later');
  await expect(link).toHaveCount(0);
});

test('Delete before a card removes it in one step', async ({ page }) => {
  const link = await start(page);
  await link.click({ button: 'right' });
  const menu = page.getByRole('dialog', { name: 'Link' });
  await menu.getByText('Style').click();
  await menu.getByText('Pill').click();
  await page.keyboard.press('ArrowLeft');
  await page.keyboard.press('Delete');
  await expect(link).toHaveCount(0);
  await page.keyboard.press('ControlOrMeta+z');
  await expect(link).toHaveCount(1);
  await page.keyboard.press('ArrowRight');
  await page.keyboard.type(' new.test ');
  await expect(editor(page).getByRole('link').last()).toHaveAttribute('data-notes-layout', 'pill');
});

test('a link in Recently Deleted offers only Open and Copy', async ({ page }) => {
  await start(page);
  await page.getByRole('button', { name: 'Show folders' }).click();
  await page.getByText('Mountains', { exact: true }).first().click({ button: 'right' });
  await page.getByRole('menuitem', { name: 'Delete', exact: true }).click();
  await page.getByRole('button', { name: 'Recently Deleted, 1 note' }).click();
  await page.getByText('Mountains', { exact: true }).first().click();
  await page.getByRole('link', { name: /dolomites/ }).first().click({ button: 'right' });
  const menu = page.getByRole('dialog', { name: 'Link' });
  await expect(menu.getByRole('button')).toHaveText(['Open', 'Copy']);
});

test('a shortened link is one step for the arrow keys, and its hidden letters stay whole', async ({ page }) => {
  await openNotes(page);
  await write(page, 'Trip');
  await page.keyboard.press('Enter');
  await editor(page).evaluate((root) => {
    const data = new DataTransfer();
    data.setData('text/html', '<p>go <a href="https://alps.test/a/long/path" data-notes-layout="title" data-notes-title="The Alps">https://alps.test/a/long/path</a> now</p>');
    root.dispatchEvent(new ClipboardEvent('paste', { clipboardData: data, bubbles: true, cancelable: true }));
  });
  const link = editor(page).getByRole('link');
  await expect(link).toHaveAttribute('data-caption', 'The Alps');
  for (let i = 0; i < ' now'.length; i++) await page.keyboard.press('ArrowLeft');
  await page.keyboard.press('ArrowLeft');
  await page.keyboard.type('up ');
  await expect(link).toHaveText('https://alps.test/a/long/path');
  await expect(editor(page)).toContainText('go up ');
  await page.keyboard.press('ArrowRight');
  await page.keyboard.type('!');
  await expect(link).toHaveText('https://alps.test/a/long/path');
  await expect(editor(page)).toContainText('! now');
});

test('email and home addresses open too', async ({ page }) => {
  await page.addInitScript(() => {
    (window as any).opened = [];
    window.open = (...args) => { (window as any).opened.push(args[0]); return null; };
  });
  await openNotes(page);
  await write(page, 'Trip');
  await page.keyboard.press('Enter');
  await editor(page).evaluate((root) => {
    const data = new DataTransfer();
    data.setData('text/html', '<p><a href="mailto:sam@alps.test">Sam</a> and <a href="http://192.168.0.1/">router</a></p>');
    root.dispatchEvent(new ClipboardEvent('paste', { clipboardData: data, bubbles: true, cancelable: true }));
  });
  for (const name of ['Sam', 'router']) await editor(page).getByText(name, { exact: true }).click({ modifiers: ['ControlOrMeta'] });
  expect(await page.evaluate(() => (window as any).opened)).toEqual(['mailto:sam@alps.test', 'http://192.168.0.1/']);
});
