import { imageStore, localLinks } from '../imageStore';
import { execFileSync } from 'node:child_process';
import { editor, expect, failing, fromMenu, letTheDatabaseFail, makeFolder, openNotes, row, SAVING, showFolders, test, write, type Page } from '../fixtures';

/**
 * Two browsers, one throwaway account, this Mac's own dev server.
 * `npm run test:sync`, with the server up (`scripts/dev-backend.sh up`).
 * e2e/build.sh refuses to build this unless .env points at this Mac.
 */
const MAIL = 'http://127.0.0.1:54324/api/v1';
const run = Date.now().toString(36);
/** One account per test, so no test sees another's notes. */
let address = '';
test.beforeEach(({}, info) => {
  address = `e2e-${run}-${info.line}@example.test`;
});

test.setTimeout(150_000);
// Signing in and going offline on purpose both make the browser grumble.
test.use({ allowConsole: /Failed to load resource|net::ERR|Failed to fetch|WebSocket|\[PowerSync|sync|`useNativeDriver` is not supported/i });

test.afterAll(() => {
  // Only ever this run's own made-up address, in the dev database.
  execFileSync('docker', [
    'exec', 'supabase_db_notes', 'psql', '-U', 'supabase_admin', '-d', 'postgres', '-v', 'ON_ERROR_STOP=1', '-qc',
    `delete from auth.users where email like 'e2e-${run}-%@example.test'`,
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

/** Sign both devices in to a new account holding one note, "Plan: first". */
async function twoDevices(page: Page, other: Page) {
  await openNotes(page);
  await write(page, 'Plan', 'first');
  await signIn(page);
  const words = await saveRecoveryCode(page);
  await signIn(other);
  await expect(other.getByText('Unlock your notes here')).toBeVisible({ timeout: 30_000 });
  await typeWords(other, words);
  await other.getByRole('button', { name: 'Unlock', exact: true }).click();
  await expect(row(other, 'Plan')).toContainText('first', { timeout: 45_000 });
}

async function addWords(page: Page, text: string) {
  await row(page, 'Plan').click();
  await editor(page).click();
  await page.keyboard.press('ControlOrMeta+End');
  await page.keyboard.type(text);
  await expect(row(page, 'Plan')).toContainText(text.trim());
}

/** What the dev server holds for this test's one note or folder. */
const onServer = (sql: string) =>
  execFileSync('docker', ['exec', 'supabase_db_notes', 'psql', '-U', 'supabase_admin', '-d', 'postgres', '-tAc', sql])
    .toString()
    .trim();
const mine = () => `user_id = (select id from auth.users where email = '${address}')`;
/** Wait until a change made on a connected device is on the server. */
const reached = (sql: string, value: string) => expect.poll(() => onServer(sql), { timeout: 20_000 }).toBe(value);
const pinned = (page: Page) => page.getByText('Pinned', { exact: true });

test.describe('one device is offline while the other changes the same note', () => {
  test('pinning offline does not erase what the other wrote, nor does typing after it', async ({ page, otherDevice }) => {
    await twoDevices(page, otherDevice);
    const offline = otherDevice.context();
    const before = onServer(`select updated_at from notes where ${mine()}`);

    await offline.setOffline(true);
    await fromMenu(otherDevice, 'Plan', 'Pin Note');
    await expect(pinned(otherDevice)).toBeVisible();
    await addWords(page, ' elsewhere');
    await expect.poll(() => onServer(`select updated_at from notes where ${mine()}`), { timeout: 20_000 }).not.toBe(before);
    await offline.setOffline(false);
    await reached(`select is_pinned from notes where ${mine()}`, 't');
    for (const device of [page, otherDevice]) {
      await expect(row(device, 'Plan')).toContainText('first elsewhere', { timeout: 30_000 });
      await expect(pinned(device)).toBeVisible({ timeout: 30_000 });
    }

    // Unpin first, type second: the waiting unpin must not hide what the
    // typing was built on.
    const again = onServer(`select updated_at from notes where ${mine()}`);
    await offline.setOffline(true);
    await fromMenu(otherDevice, 'Plan', 'Unpin Note');
    await addWords(otherDevice, ' offline');
    await addWords(page, ' twice');
    await expect.poll(() => onServer(`select updated_at from notes where ${mine()}`), { timeout: 20_000 }).not.toBe(again);
    await offline.setOffline(false);
    for (const device of [page, otherDevice]) {
      for (const words of ['first elsewhere', 'offline', 'twice']) {
        await expect(row(device, 'Plan')).toContainText(words, { timeout: 45_000 });
        expect((await row(device, 'Plan').innerText()).split(words)).toHaveLength(2);
      }
      await expect(pinned(device)).toBeHidden({ timeout: 30_000 });
    }
  });

  test('writing offline undoes neither an unpin nor a move nor a delete', async ({ page, otherDevice }) => {
    await twoDevices(page, otherDevice);
    const offline = otherDevice.context();
    await showFolders(page);
    await makeFolder(page, 'Travel');
    await fromMenu(page, 'Plan', 'Pin Note');
    await expect(pinned(otherDevice)).toBeVisible({ timeout: 30_000 });

    await test.step('unpin and move', async () => {
      await offline.setOffline(true);
      await addWords(otherDevice, ' offline');
      await fromMenu(page, 'Plan', 'Unpin Note');
      await fromMenu(page, 'Plan', 'Move to');
      await page.getByRole('menuitem', { name: 'Travel', exact: true }).click();
      await reached(`select is_pinned, folder_id is not null from notes where ${mine()}`, 'f|t');
      await offline.setOffline(false);
      await expect(row(page, 'Plan')).toContainText('first offline', { timeout: 45_000 });
      await reached(`select is_pinned, folder_id is not null from notes where ${mine()}`, 'f|t');
      await expect(pinned(otherDevice)).toBeHidden({ timeout: 30_000 });
      await expect(page.getByRole('button', { name: 'Travel, 1 note' })).toBeVisible();
    });

    await test.step('delete: it stays in Recently Deleted, with the new words in it', async () => {
      await offline.setOffline(true);
      await addWords(otherDevice, ' later');
      await fromMenu(page, 'Plan', 'Delete');
      await reached(`select is_trashed from notes where ${mine()}`, 't');
      await offline.setOffline(false);
      await expect(row(otherDevice, 'Plan')).toBeHidden({ timeout: 45_000 });
      await reached(`select is_trashed from notes where ${mine()}`, 't');
      await page.getByRole('button', { name: 'Recently Deleted, 1 note' }).click();
      await expect(page.getByText('first offline later').first()).toBeVisible({ timeout: 30_000 });
    });

    await test.step('deleted for good: a phone with it open goes back to the list', async () => {
      await otherDevice.setViewportSize({ width: 390, height: 844 });
      await expect(otherDevice.getByRole('button', { name: 'Back to list' })).toBeVisible();
      await page.getByRole('button', { name: 'Empty trash' }).click();
      await page.getByRole('button', { name: 'Delete All', exact: true }).click();
      await expect(otherDevice.getByRole('button', { name: 'New note', exact: true })).toBeVisible({ timeout: 45_000 });
      await expect(otherDevice.getByText('Select a note or create a new one.')).toBeHidden();
    });
  });

  test('renaming a folder offline keeps the setting the other device changed', async ({ page, otherDevice }) => {
    await twoDevices(page, otherDevice);
    await showFolders(page);
    await makeFolder(page, 'Travel');
    await showFolders(otherDevice);
    await expect(otherDevice.getByRole('button', { name: 'Travel, 0 notes' })).toBeVisible({ timeout: 30_000 });
    const folder = `${mine()} and kind <> 'skills'`;
    const setting = onServer(`select group_by_date from folders where ${folder}`);

    await otherDevice.context().setOffline(true);
    await fromMenu(otherDevice, 'Travel, 0 notes', 'Rename');
    await otherDevice.getByRole('textbox', { name: 'Folder name' }).fill('Trips');
    await otherDevice.getByRole('button', { name: 'Rename' }).click();
    // The other device's change, made straight on the server.
    onServer(`update folders set group_by_date = not group_by_date where ${folder}`);
    await otherDevice.context().setOffline(false);
    await expect(page.getByRole('button', { name: 'Trips, 0 notes' })).toBeVisible({ timeout: 45_000 });
    expect(onServer(`select group_by_date from folders where ${folder}`)).not.toBe(setting);
  });
});

test.describe('both devices write in the same line', () => {
  /** The note's lines after its title, as the editor shows them. */
  const lines = async (page: Page) => (await editor(page).innerText()).split('\n').map((l) => l.trim()).filter(Boolean).slice(1);

  test('the same word changed to two things offline: both lines are kept, on both devices', async ({ page, otherDevice }) => {
    await twoDevices(page, otherDevice);
    const change = async (device: Page, to: string) => {
      await row(device, 'Plan').click();
      await editor(device).click();
      await device.keyboard.press('ControlOrMeta+End');
      for (let i = 0; i < 'first'.length; i++) await device.keyboard.press('Shift+ArrowLeft');
      await device.keyboard.type(to);
      await expect(row(device, 'Plan')).toContainText(to);
    };
    for (const device of [page, otherDevice]) await device.context().setOffline(true);
    await change(page, 'mountains');
    await change(otherDevice, 'seaside');
    for (const device of [page, otherDevice]) await device.context().setOffline(false);

    for (const device of [page, otherDevice]) {
      await expect.poll(async () => (await lines(device)).sort(), { timeout: 45_000 }).toEqual(['mountains', 'seaside']);
    }
    expect(await lines(page)).toEqual(await lines(otherDevice));
  });

  test('both typing in one line at the same moment: every word once, and still one line', async ({ page, otherDevice }) => {
    await twoDevices(page, otherDevice);
    const start = async (device: Page, key: string) => {
      await row(device, 'Plan').click();
      await editor(device).click();
      await device.keyboard.press('ControlOrMeta+End');
      await device.keyboard.press(key);
    };
    await start(page, 'End');
    await start(otherDevice, 'Home');
    await Promise.all([
      page.keyboard.type(' apple banana cherry damson elder fig grape hazel', { delay: 150 }),
      otherDevice.keyboard.type('one two three four five six seven eight nine ten ', { delay: 150 }),
    ]);
    const words = 'one two three four five six seven eight nine ten first apple banana cherry damson elder fig grape hazel';
    for (const device of [page, otherDevice]) {
      await expect.poll(() => lines(device), { timeout: 45_000 }).toEqual([words]);
    }
  });
});


test('pictures cross devices, expired or damaged copies are requested again, quotas and ownership hold', async ({ page, otherDevice }) => {
  const store = await imageStore();
  const sql = (query: string) => execFileSync('docker', ['exec', 'supabase_db_notes', 'psql', '-U', 'supabase_admin',
    '-d', 'postgres', '-v', 'ON_ERROR_STOP=1', '-Atqc', query]).toString().trim();
  const owner = `(select id from auth.users where email='${address}')`;
  try {
    await localLinks(page);
    await localLinks(otherDevice);
    await openNotes(page);
    await write(page, 'Photographs');
    const picture = { name: 'sample.png', mimeType: 'image/png', buffer: await editor(page).screenshot() };
    async function add(count: number) {
      const picker = page.waitForEvent('filechooser');
      await page.getByRole('button', { name: 'Add image' }).click();
      await (await picker).setFiles(Array(count).fill(picture));
    }
    const firstRequest = page.waitForRequest('**/functions/v1/images', { timeout: 90000 });
    await add(4);
    await expect(editor(page).locator('img[src^="blob:"]')).toHaveCount(4);
    await expect(row(page, 'Photographs')).toContainText('Image');
    await signIn(page);
    const words = await saveRecoveryCode(page);
    await expect.poll(() => sql(`select count(*) from images where user_id=${owner} and sent_at is not null`), { timeout: 45000 }).toBe('4');
    expect(store.puts).toHaveLength(4);
    const [expired, corrupt, short] = store.puts;
    expect(store.files.get(expired)!.subarray(0,4).toString()).toBe('NIM1');
    store.files.delete(expired);
    sql(`update images set sent_at=now()-interval '8 days' where id='${expired}'`);
    store.files.get(corrupt)![10] ^= 1;
    store.damaged.add(short);
    await openNotes(otherDevice);
    await signIn(otherDevice);
    await expect(otherDevice.getByText('Unlock your notes here')).toBeVisible({ timeout: 30000 });
    await typeWords(otherDevice, words);
    await otherDevice.getByRole('button', { name: 'Unlock', exact: true }).click();
    await row(otherDevice, 'Photographs').click({ timeout: 45000 });
    await expect.poll(() => store.puts.length, { timeout: 45000 }).toBe(7);
    await expect(editor(otherDevice).locator('img[src^="blob:"]')).toHaveCount(3);
    await expect(editor(otherDevice).getByText('Waiting for your other device')).toBeVisible();
    store.damaged.clear();
    await otherDevice.reload();
    await expect(editor(otherDevice).locator('img[src^="blob:"]')).toHaveCount(4);
    // Both tabs see one device store. An upload acknowledged by the function
    // must not repeat while the other tab waits for its PowerSync checkpoint.
    const tab = await page.context().newPage();
    await localLinks(tab);
    await openNotes(tab);
    await expect(editor(tab).locator('img[src^="blob:"]')).toHaveCount(4);
    await page.context().setOffline(true);
    await add(1);
    await expect(editor(page).locator('img[src^="blob:"]')).toHaveCount(5);
    expect(store.puts).toHaveLength(7);
    await page.context().setOffline(false);
    await expect(editor(otherDevice).locator('img[src^="blob:"]')).toHaveCount(5, { timeout: 45000 });
    await expect(editor(tab).locator('img[src^="blob:"]')).toHaveCount(5, { timeout: 45000 });
    expect(store.puts).toHaveLength(8);
    await tab.close();
    // Taken away by itself once a phone or tablet says it has them all.
    await expect(editor(page).getByText('Only in your browser')).toHaveCount(5);
    sql(`update images set saved_at=now() where user_id=${owner}`);
    await expect(editor(page).getByText('Only in your browser')).toHaveCount(0, { timeout: 30000 });
    await expect(editor(page).locator('img[src^="blob:"]')).toHaveCount(5);
    const foreign = sql(`with u as (insert into auth.users(id,email) values(gen_random_uuid(),'e2e-${run}-foreign@example.test') returning id)
      insert into images(id,user_id,key,bytes,sent_at) select gen_random_uuid(),id,'enc:v1:test',1,now() from u returning id`);
    const token = await firstRequest;
    const headers = token.headers();
    const denied = await page.request.post(token.url(), {
      headers: { authorization: headers.authorization, apikey: headers.apikey },
      data: { action: 'fetch', id: foreign },
    });
    expect(denied.status()).toBe(404);
    sql(`insert into image_uploads(image_id,user_id,bytes) select gen_random_uuid(),${owner},5242880 from generate_series(1,40)`);
    const full = page.waitForResponse(r => r.url().endsWith('/images') && r.status() === 507);
    await add(1);
    expect(await (await full).json()).toEqual({ error: 'account full' });
    await expect(editor(page).locator('img[src^="blob:"]')).toHaveCount(6);
  } finally {
    store.close();
    sql(`delete from image_uploads where user_id=${owner}`);
  }
});
