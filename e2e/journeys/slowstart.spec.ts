import { editor, expect, test } from '../fixtures';
import type { Page } from '../fixtures';

/**
 * A first visit on a slow connection. The database engine is the last big
 * download before notes can open; these tests hold it back, and move the
 * page's own clock forward so nobody has to wait.
 */
const ENGINE = /\/@powersync\/.*\.wasm$/;

const couldNotStart = (page: Page) => page.getByText('Notes couldn’t start');

/** Open the app with the engine held back. Call the answer to let it through. */
async function openWithEngineHeld(page: Page) {
  let letGo = () => {};
  const held = new Promise<void>((resolve) => (letGo = resolve));
  await page.context().route(ENGINE, async (route) => {
    await held;
    await route.continue().catch(() => {}); // given up on by then, in one test
  });
  await page.clock.install();
  const asked = page.context().waitForEvent('request', (request) => ENGINE.test(request.url()));
  await page.goto('/');
  await asked;
  return letGo;
}

test.describe('with a slow engine download', () => {
  // So that only the page itself downloads the engine.
  test.use({ serviceWorkers: 'block', allowConsole: /Service worker registration|Service Worker/i });

  test('a slow download is waited for, not called a failure', async ({ page }) => {
    const letGo = await openWithEngineHeld(page);
    await page.clock.fastForward(25_000);
    // Give a failure the chance to be drawn before saying there is none.
    await page.evaluate(() => new Promise((done) => requestAnimationFrame(() => requestAnimationFrame(done))));
    await expect(couldNotStart(page)).toBeHidden();
    letGo();
    await expect(editor(page)).toBeVisible({ timeout: 30_000 });
  });

  test('a download that stops says so, and Try again works', async ({ page }) => {
    const letGo = await openWithEngineHeld(page);
    // Another engine file may land just after the clock moves, and starts the
    // wait again, as it should. So: let the silence pass until it counts.
    await expect(async () => {
      await page.clock.fastForward(61_000);
      await expect(couldNotStart(page)).toBeVisible({ timeout: 1_000 });
    }).toPass({ timeout: 15_000 });
    await expect(page.getByText('Part of Notes didn’t download')).toBeVisible();
    await expect(page.getByText('Another Notes window')).toBeHidden();
    letGo();
    await page.getByText('Try again', { exact: true }).last().click();
    await expect(editor(page)).toBeVisible({ timeout: 30_000 });
  });
});

test('the offline copy waits until the notes are open', async ({ page }) => {
  const registered = () => page.evaluate(async () => !!(await navigator.serviceWorker.getRegistration()));
  const letGo = await openWithEngineHeld(page);
  await page.clock.fastForward(5_000);
  expect(await registered()).toBe(false);
  letGo();
  await expect(editor(page)).toBeVisible({ timeout: 30_000 });
  await expect.poll(registered).toBe(true);
});
