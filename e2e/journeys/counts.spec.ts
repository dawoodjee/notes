import { editor, expect, newNote, openNotes, row, test, write, type Page } from '../fixtures';

// Weekly counts (lib/counts/). The promise under test: nothing leaves without
// a yes, and what leaves is exactly what the app says.

// Wide: the list, the note and Settings are all in reach. No service worker: in
// Safari's engine what passes it goes straight to the server, past `doorway`.
test.use({ viewport: { width: 1200, height: 800 }, serviceWorkers: 'block', allowConsole: /blocked by Playwright/ });

const QUESTION = 'Share weekly counts to help improve Notes? Never who you are or what you write.';
const WEDNESDAY = new Date('2027-01-06T12:00:00Z');
const LONGER_THAN_THE_WAIT = 6000;

/** Stands in for the server. Remembers every message, and whatever came with it. */
async function doorway(page: Page, status = 204) {
  const got: { body: any; headers: Record<string, string> }[] = [];
  const answer = { status };
  await page.route('**/count', async (route) => {
    got.push({ body: route.request().postDataJSON(), headers: await route.request().allHeaders() });
    await route.fulfill({ status: answer.status });
  });
  return { got, answer };
}

async function begin(page: Page) {
  await page.clock.install({ time: WEDNESDAY });
  await openNotes(page);
}

async function comeBack(page: Page, day: string) {
  await page.clock.setSystemTime(new Date(`${day}T12:00:00Z`));
  await page.reload();
  await expect(editor(page)).toBeVisible({ timeout: 30_000 });
}

const share = (page: Page) => page.getByRole('button', { name: 'Share', exact: true });

/** The message arrived AND the device has written that down. */
async function sent(page: Page) {
  await openCounts(page);
  await expect(page.getByText('The last one sent')).toBeVisible();
}

async function openCounts(page: Page) {
  await page.getByRole('button', { name: 'More' }).last().click();
  await page.getByRole('menuitem', { name: 'Settings' }).click();
  await page.getByText('Data', { exact: true }).click();
  await page.getByText('Weekly counts', { exact: true }).click();
}

test('counts: nothing is asked before a first note, and nothing leaves without a yes', async ({ page }) => {
  const { got } = await doorway(page);
  await begin(page);
  await page.clock.runFor(LONGER_THAN_THE_WAIT);
  await expect(page.getByText(QUESTION)).toBeHidden();
  await write(page, 'Zebra lasagne', 'xylophone@example.com');
  await expect(page.getByText(QUESTION)).toBeVisible();
  await comeBack(page, '2027-01-20');
  await page.clock.runFor(LONGER_THAN_THE_WAIT);
  await expect(page.getByText(QUESTION)).toBeVisible();
  expect(got).toEqual([]);
});

test('counts: a no is final, and nothing leaves after it', async ({ page }) => {
  const { got } = await doorway(page);
  await begin(page);
  await write(page, 'First');
  await page.getByRole('button', { name: 'No thanks' }).click();
  await expect(page.getByText(QUESTION)).toBeHidden();
  await comeBack(page, '2027-03-20');
  await expect(row(page, 'First')).toBeVisible();
  await page.clock.runFor(LONGER_THAN_THE_WAIT);
  await expect(page.getByText(QUESTION)).toBeHidden();
  expect(got).toEqual([]);
});

test('counts: a yes sends one message a week, the one shown, with nothing written in it', async ({ page }) => {
  const { got } = await doorway(page);
  await begin(page);
  await write(page, 'Zebra lasagne', 'xylophone@example.com');
  await page.getByRole('button', { name: 'What’s sent' }).click();
  await expect(page.getByText('started: this week')).toBeVisible();

  await share(page).click();
  await expect(page.getByText(QUESTION)).toBeHidden();
  await expect.poll(() => got.length).toBe(1);
  // Every field. A new one changes what people said yes to.
  expect(got[0].body).toEqual({
    on: 'web',
    version: expect.stringMatching(/^\d+\.\d+\.\d+$/),
    sync: false,
    started: 'this week',
    first_this_month: true,
    back_after_a_break: false,
    notes: '1-4',
    last_week: null,
  });
  expect(got[0].headers.cookie).toBeUndefined();
  expect(got[0].headers.referer).toBeUndefined();

  // Later the same week: quiet. The next week: once more.
  await sent(page);
  await comeBack(page, '2027-01-08');
  await page.clock.runFor(LONGER_THAN_THE_WAIT);
  expect(got.length).toBe(1);
  await page.getByRole('textbox', { name: 'Search notes' }).fill('zebra');
  await expect(row(page, 'Zebra lasagne')).toBeVisible();
  await comeBack(page, '2027-01-12');
  await page.clock.runFor(LONGER_THAN_THE_WAIT);
  await expect.poll(() => got.length).toBe(2);
  expect(got[1].body).toMatchObject({
    started: '1 week ago',
    first_this_month: false,
    last_week: { days: '2-3', time: 'under 5 min', used: ['search'] },
  });
  expect(JSON.stringify(got)).not.toMatch(/zebra|lasagne|xylophone|example\.com/i);

  await sent(page);
  await expect(page.getByText('started: 1 week ago')).toBeVisible();
});

test('counts: turned off in Settings, nothing more leaves', async ({ page }) => {
  const { got } = await doorway(page);
  await begin(page);
  await write(page, 'First');
  await share(page).click();
  await sent(page);
  const toggle = page.getByRole('switch', { name: 'Share weekly counts' });
  await expect(toggle).toBeChecked();
  await expect(page.getByText('This week on this device')).toBeVisible();
  await expect(page.getByText('1 of 7')).toBeVisible();
  await toggle.click();
  await expect(toggle).not.toBeChecked();
  await expect(page.getByText('This week on this device')).toBeHidden();
  await expect(page.getByText('What would be sent')).toBeVisible();
  await comeBack(page, '2027-02-20');
  await page.clock.runFor(LONGER_THAN_THE_WAIT);
  expect(got.length).toBe(1);
});

test('counts: a message the server missed goes at the next opening', async ({ page }) => {
  // A 200 isn't ours: it is what a hotel's sign-in page says to everything.
  const { got, answer } = await doorway(page, 200);
  await begin(page);
  await write(page, 'First');
  await share(page).click();
  await expect.poll(() => got.length).toBe(1);
  answer.status = 204;
  await comeBack(page, '2027-01-07');
  await page.clock.runFor(LONGER_THAN_THE_WAIT);
  await expect.poll(() => got.length).toBe(2);
  expect(got[1].body.started).toBe('this week');
});

test('counts: the card keeps out of a search', async ({ page }) => {
  await doorway(page);
  await begin(page);
  await write(page, 'First');
  await newNote(page, 'Second');
  await expect(page.getByText(QUESTION)).toBeVisible();
  await page.getByRole('textbox', { name: 'Search notes' }).fill('sec');
  await expect(page.getByText(QUESTION)).toBeHidden();
});
