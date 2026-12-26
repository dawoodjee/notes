import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test as base, expect, type BrowserContext, type Page } from '@playwright/test';
import { KNOWN_CONSOLE } from './knownConsole';

/**
 * What every browser test gets, on top of Playwright's own `page`:
 *
 * - Safari's engine runs with a saved profile. In its private-style windows
 *   (Playwright's default) it refuses the storage our database lives in.
 * - And with its own address. Playwright gives every Safari-engine window on
 *   this Mac the SAME database storage, whatever its profile, so tests side by
 *   side overwrote each other's file ("file is not a database"). Storage is
 *   kept per address, so a different one each keeps them apart.
 * - A request to any address but this Mac's or a made-up one fails the test.
 * - So does a console error or warning that isn't on the known list.
 */
interface Options {
  /** Console messages these tests cause on purpose. */
  allowConsole: RegExp | null;
}

interface Extras {
  /** Another device: a second browser that shares nothing with `page`. */
  otherDevice: Page;
}

const isOurs = (url: string) => {
  const { protocol, hostname } = new URL(url);
  if (!protocol.startsWith('http') && !protocol.startsWith('ws')) return true;
  return hostname === '127.0.0.1' || hostname === 'localhost' || hostname.endsWith('.localhost') || hostname.endsWith('.test');
};

function watch(context: BrowserContext, strangers: string[], complaints: string[]) {
  context.on('request', (request) => {
    if (!isOurs(request.url())) strangers.push(request.url());
  });
  context.on('console', (message) => {
    if (message.type() === 'error' || message.type() === 'warning') complaints.push(message.text());
  });
  context.on('weberror', (error) => complaints.push(`Uncaught: ${error.error().message}`));
}

/** Delete the last test's database: it outlives the profile (see above). */
async function emptyStorage(context: BrowserContext) {
  const page = await context.newPage();
  await page.route('**/blank', (route) => route.fulfill({ contentType: 'text/html', body: '' }));
  await page.goto('/blank');
  await page.evaluate(async () => {
    const root = await navigator.storage.getDirectory();
    const names: string[] = [];
    for await (const name of (root as any).keys()) names.push(name);
    for (const name of names) await root.removeEntry(name, { recursive: true });
  });
  await page.close();
}

export const test = base.extend<Options & Extras>({
  allowConsole: [null, { option: true }],

  otherDevice: async ({ browser, baseURL }, use) => {
    const context = await browser.newContext({ baseURL });
    const strangers: string[] = [];
    watch(context, strangers, []);
    await use(await context.newPage());
    await context.close();
    expect(strangers, 'requests to a real address').toEqual([]);
  },

  baseURL: async ({ baseURL, browserName }, use, testInfo) => {
    await use(browserName === 'webkit' ? `http://safari-${testInfo.parallelIndex}.localhost:8103` : baseURL);
  },

  context: async (
    { browserName, playwright, context: _unused, baseURL, viewport, isMobile, hasTouch, serviceWorkers, allowConsole },
    use
  ) => {
    let context = _unused;
    let profile: string | null = null;
    if (browserName === 'webkit') {
      profile = mkdtempSync(join(tmpdir(), 'notes-e2e-'));
      context = await playwright.webkit.launchPersistentContext(profile, {
        baseURL,
        viewport,
        isMobile,
        hasTouch,
        serviceWorkers,
      });
      await emptyStorage(context);
    }
    const strangers: string[] = [];
    const complaints: string[] = [];
    watch(context, strangers, complaints);

    await use(context);

    if (profile) {
      await context.close();
      rmSync(profile, { recursive: true, force: true });
    }
    // Soft, so one complaint doesn't hide the other.
    expect.soft(strangers, 'requests to a real address').toEqual([]);
    const known = allowConsole ? [...KNOWN_CONSOLE, allowConsole] : KNOWN_CONSOLE;
    const unexpected = complaints.filter((text) => !known.some((pattern) => pattern.test(text)));
    expect.soft(unexpected, 'new console errors or warnings').toEqual([]);
  },
});

export { expect };
export type { Page };

/** The note's own text, in the editor. */
export const editor = (page: Page) => page.locator('[contenteditable="true"]').first();

/** A row in the note list, by its title. */
export const row = (page: Page, title: string) => page.getByRole('button', { name: title, exact: true });

/** Open the app and wait until it can be typed in. */
export async function openNotes(page: Page) {
  await page.goto('/');
  const failed = page.getByText('Notes couldn’t start');
  await expect(editor(page).or(failed)).toBeVisible({ timeout: 30_000 });
  // Say why, not just "the editor never came".
  if (await failed.isVisible()) {
    await page.getByRole('button', { name: 'More options' }).click();
    throw new Error(`Notes couldn't start. The page says:\n${await page.locator('body').innerText()}`);
  }
}

/**
 * Type into the open note, first line first. The list only shows a title once
 * the note is in the database, so waiting for the row is waiting for the save.
 */
export async function write(page: Page, title: string, body?: string) {
  await editor(page).click();
  await page.keyboard.type(title);
  if (body) {
    await page.keyboard.press('Enter');
    await page.keyboard.type(body);
  }
  await expect(row(page, title)).toContainText(body ?? 'No additional text');
}

export async function newNote(page: Page, title: string, body?: string) {
  await page.getByRole('button', { name: 'New note', exact: true }).click();
  await expect(editor(page)).toHaveText('');
  await write(page, title, body);
}

/** Right-click a row and pick from its menu. */
export async function fromMenu(page: Page, target: string | RegExp, item: string) {
  await page.getByRole('button', { name: target, exact: typeof target === 'string' }).click({ button: 'right' });
  await page.getByRole('menuitem', { name: item, exact: true }).click();
}

export async function makeFolder(page: Page, name: string) {
  await page.getByRole('button', { name: 'Folder options' }).click();
  await page.getByRole('menuitem', { name: 'New Folder' }).click();
  await page.getByRole('textbox', { name: 'Folder name' }).fill(name);
  await page.getByRole('button', { name: 'Create' }).click();
  await expect(page.getByRole('button', { name: `${name}, 0 notes` })).toBeVisible();
}

/** Folders open by themselves on some widths and not on others. */
export async function showFolders(page: Page) {
  const show = page.getByRole('button', { name: 'Show folders' });
  await show.or(page.getByRole('button', { name: 'Hide folders' })).first().waitFor();
  if (await show.isVisible()) await show.click();
}

/** Prepare the browser to refuse the key to the notes. Call before openNotes. */
export async function letTheBrowserRefuse(page: Page) {
  await page.addInitScript(() => {
    const real = IDBObjectStore.prototype.get;
    (window as any).refusing = sessionStorage.getItem('refuseKeys') === 'yes';
    IDBObjectStore.prototype.get = function (query) {
      if ((window as any).refusing && this.name === 'keys') throw new DOMException('Refused', 'UnknownError');
      return real.call(this, query);
    };
  });
}

export const refuseFromNextLoad = (page: Page) => page.evaluate(() => sessionStorage.setItem('refuseKeys', 'yes'));
export const allowAgain = (page: Page) => page.evaluate(() => void ((window as any).refusing = false));

/**
 * Prepare to make the database refuse. Call before openNotes, then failing()
 * with a piece of SQL: any request holding it fails, as a full disk would make
 * it, until failing(page, null). It works by refusing to pass the request to
 * the database's worker.
 */
export async function letTheDatabaseFail(page: Page) {
  await page.addInitScript(() => {
    (window as any).failingSql = sessionStorage.getItem('failingSql');
    (window as any).failingWith = 'database or disk is full';
    const holds = (value: unknown, sql: string, depth = 0): boolean => {
      if (typeof value === 'string') return value.includes(sql);
      if (depth > 6 || typeof value !== 'object' || value === null || ArrayBuffer.isView(value)) return false;
      return Object.values(value).some((inner) => holds(inner, sql, depth + 1));
    };
    for (const port of [Worker.prototype, MessagePort.prototype] as any[]) {
      const real = port.postMessage;
      port.postMessage = function (message: unknown, ...rest: unknown[]) {
        const sql = (window as any).failingSql;
        if (sql && holds(message, sql)) throw new Error((window as any).failingWith);
        return real.call(this, message, ...rest);
      };
    }
  });
}

export const failing = (page: Page, sql: string | null, message = 'database or disk is full') =>
  page.evaluate(
    ([s, m]) => {
      (window as any).failingSql = s;
      (window as any).failingWith = m;
    },
    [sql, message]
  );
/** The same, from the moment the page next loads. */
export const failingFromNextLoad = (page: Page, sql: string) =>
  page.evaluate((s) => sessionStorage.setItem('failingSql', s), sql);

export const SAVING = 'UPDATE notes SET body';
export const READING_NOTES = 'SELECT * FROM notes ORDER BY';
export const READING_FOLDERS = 'FROM folders ORDER BY';
