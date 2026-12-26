import { execFileSync } from 'node:child_process';
import { editor, expect, failing, letTheDatabaseFail, openNotes, row, SAVING, test, write, type Page } from '../fixtures';

/**
 * Two browsers, one throwaway account, this Mac's own dev server.
 * `npm run test:sync`, with the server up (`scripts/dev-backend.sh up`).
 * e2e/build.sh refuses to build this unless .env points at this Mac.
 */
const MAIL = 'http://127.0.0.1:54324/api/v1';
const address = `e2e-${Date.now().toString(36)}@example.test`;

test.setTimeout(150_000);
// Signing in and going offline on purpose both make the browser grumble.
test.use({ allowConsole: /Failed to load resource|net::ERR|Failed to fetch|WebSocket|\[PowerSync|sync|`useNativeDriver` is not supported/i });

test.afterAll(() => {
  // Only ever this run's own made-up address, in the dev database.
  execFileSync('docker', [
    'exec', 'supabase_db_notes', 'psql', '-U', 'supabase_admin', '-d', 'postgres', '-v', 'ON_ERROR_STOP=1', '-qc',
    `delete from auth.users where email = '${address}'`,
  ]);
});

/** The code from the newest email to this run's address, once one newer than `after` lands. */
async function codeFromEmail(after: number): Promise<string> {
  let code = '';
  await expect
    .poll(
      async () => {
        const list = await (await fetch(`${MAIL}/search?query=${encodeURIComponent(`to:${address}`)}`)).json();
        const newest = list.messages?.[0];
        if (!newest || Date.parse(newest.Created) < after) return '';
        const mail = await (await fetch(`${MAIL}/message/${newest.ID}`)).json();
        code = /\b(\d{6})\b/.exec(mail.Text ?? '')?.[1] ?? '';
        return code;
      },
      { timeout: 20_000, message: 'the sign-in email' }
    )
    .toMatch(/^\d{6}$/);
  return code;
}

async function signIn(page: Page) {
  const asked = Date.now() - 1000;
  await page.goto('/enable-sync');
  await page.getByRole('textbox', { name: 'Email address' }).fill(address, { timeout: 30_000 });
  // The server refuses a second email to one address within a second, and the
  // app says to wait. So press again, as a person would.
  await expect(async () => {
    await page.getByRole('button', { name: 'Email me a sign-in link' }).click();
    await expect(page.getByText('Check your email')).toBeVisible({ timeout: 2_000 });
  }).toPass({ timeout: 15_000 });
  await page.getByRole('button', { name: 'Enter a code instead' }).click();
  await page.getByLabel('Six-digit sign-in code').fill(await codeFromEmail(asked));
}

/** First device: read the twelve words off the screen, and type them back. */
async function saveRecoveryCode(page: Page): Promise<string[]> {
  const done = page.getByRole('button', { name: "I've written it down" });
  await expect(done).toBeVisible({ timeout: 30_000 });
  const text = await page.locator('body').innerText();
  const words = [...text.matchAll(/^\s*(\d{1,2})\s*\n+\s*([a-z]+)\s*$/gm)]
    .filter(([, n]) => Number(n) >= 1 && Number(n) <= 12)
    .map(([, , word]) => word);
  expect(words).toHaveLength(12);
  await done.click();
  await typeWords(page, words);
  await page.getByRole('button', { name: 'Done', exact: true }).click();
  await expect(page.getByText('Type it back')).toBeHidden({ timeout: 30_000 });
  return words;
}

/** Pasting the whole code into the first box fills all twelve. */
async function typeWords(page: Page, words: string[]) {
  await page.getByRole('textbox').and(page.locator('[autocapitalize="none"]')).first().fill(words.join(' '));
}

test('an edit reaches the other device, and offline edits on both survive', async ({ page, context, otherDevice }) => {
  await openNotes(page);
  await write(page, 'Shared list', 'milk');
  await signIn(page);
  const words = await saveRecoveryCode(page);

  // The second device has a note of its own, from before it had an account.
  await letTheDatabaseFail(otherDevice);
  await openNotes(otherDevice);
  await write(otherDevice, 'Written before joining', 'keep me');
  await signIn(otherDevice);
  await expect(otherDevice.getByText('Unlock your notes here')).toBeVisible({ timeout: 30_000 });

  await test.step('storage fills up while joining: nothing is lost, and joining again works', async () => {
    const unlock = otherDevice.getByRole('button', { name: 'Unlock', exact: true });
    await failing(otherDevice, SAVING);
    await typeWords(otherDevice, words);
    await unlock.click();
    await expect(otherDevice.getByText('Your storage is full.')).toBeVisible({ timeout: 30_000 });
    await failing(otherDevice, null);
    await unlock.click();
    await expect(row(otherDevice, 'Written before joining')).toContainText('keep me', { timeout: 45_000 });
    // And under the account's key: the first device can read it.
    await expect(row(page, 'Written before joining')).toContainText('keep me', { timeout: 45_000 });
  });

  await expect(row(otherDevice, 'Shared list')).toContainText('milk', { timeout: 45_000 });

  await test.step('there and back', async () => {
    await row(otherDevice, 'Shared list').click();
    await editor(otherDevice).click();
    await otherDevice.keyboard.press('ControlOrMeta+End');
    await otherDevice.keyboard.type(' bread');
    await expect(row(page, 'Shared list')).toContainText('milk bread', { timeout: 30_000 });
  });

  await test.step('both offline, both edit, both kept', async () => {
    await row(page, 'Shared list').click();
    await context.setOffline(true);
    await otherDevice.context().setOffline(true);

    await editor(page).click();
    await page.keyboard.press('ControlOrMeta+End');
    await page.keyboard.press('Enter');
    await page.keyboard.type('eggs from one');
    await editor(otherDevice).click();
    await otherDevice.keyboard.press('ControlOrMeta+Home');
    await otherDevice.keyboard.press('End');
    await otherDevice.keyboard.press('Enter');
    await otherDevice.keyboard.type('tea from two');
    // Saved on each, and not on the other.
    await page.waitForTimeout(2_000);
    await expect(editor(page)).not.toContainText('tea from two');

    await context.setOffline(false);
    await otherDevice.context().setOffline(false);
    for (const device of [page, otherDevice]) {
      for (const text of ['milk bread', 'eggs from one', 'tea from two']) {
        await expect(editor(device)).toContainText(text, { timeout: 45_000 });
      }
    }
    // Once each: merging must not repeat anything either.
    for (const device of [page, otherDevice]) {
      const text = await editor(device).innerText();
      for (const once of ['eggs from one', 'tea from two']) expect(text.split(once)).toHaveLength(2);
    }
  });
});
