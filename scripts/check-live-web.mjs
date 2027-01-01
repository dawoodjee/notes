/**
 * Does the released web app start, save and come back? In Chrome's and Safari's
 * engines, signed out, in a fresh profile, so no account is touched.
 *
 * Usage: node scripts/check-live-web.mjs https://web.notes.casa
 */
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { chromium, webkit } from '@playwright/test';

const site = process.argv[2];
let failed = false;
for (const engine of [chromium, webkit]) {
  // A real profile: Safari's engine keeps nothing in a private one.
  const profile = mkdtempSync(join(tmpdir(), 'notes-live-'));
  const context = await engine.launchPersistentContext(profile);
  const page = await context.newPage();
  const errors = [];
  page.on('pageerror', (error) => errors.push(error.message));
  try {
    const editor = page.locator('[contenteditable="true"]').first();
    await page.goto(site, { timeout: 60_000 });
    await editor.waitFor({ timeout: 90_000 });
    await editor.click();
    await page.keyboard.type('check');
    await page.getByRole('button', { name: 'check', exact: true }).waitFor({ timeout: 20_000 });
    await page.reload();
    await page.getByRole('button', { name: 'check', exact: true }).waitFor({ timeout: 90_000 });
    if (errors.length) throw new Error(errors.join('; '));
    console.log(`${engine.name()}: starts, saves, and is still there after a reload`);
  } catch (error) {
    failed = true;
    console.error(`${engine.name()}: ${String(error).split('\n')[0]} ${errors.join('; ')}`);
  }
  await context.close();
  rmSync(profile, { recursive: true, force: true });
}
process.exit(failed ? 1 : 0);
