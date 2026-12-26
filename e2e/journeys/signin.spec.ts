import type { Route } from '@playwright/test';
import { editor, expect, openNotes, row, test, write, type Page } from '../fixtures';

/**
 * Every way signing in can go wrong, each caused on purpose. Google and
 * Supabase are played by the made-up replies below; nothing leaves this Mac.
 *
 * What these can't show: a real Google sign-in. Google blocks automated browsers.
 */
test.use({
  // The app's offline helper fetches on the page's behalf, and in Safari's
  // engine what it fetches never reaches the made-up replies.
  serviceWorkers: 'block',
  // The browser reports the failures we cause.
  allowConsole: /Service Worker registration blocked by Playwright|Failed to load resource|net::ERR|AuthRetryableFetchError|AuthApiError|Failed to fetch|Load failed|`useNativeDriver` is not supported/,
});

const CORS = { 'access-control-allow-origin': '*', 'access-control-allow-methods': '*' };

/** Answer one of Supabase's addresses. The browser asks permission first (OPTIONS). */
async function supabase(page: Page, path: string, answer: (route: Route) => Promise<void>) {
  await page.context().route(`https://supabase.test/auth/v1/${path}`, (route) =>
    // Allow the headers it asked for, by name: "*" doesn't cover `authorization`,
    // and Safari holds to that.
    route.request().method() === 'OPTIONS'
      ? route.fulfill({
          status: 200,
          headers: {
            ...CORS,
            'access-control-allow-headers': route.request().headers()['access-control-request-headers'] ?? '*',
          },
        })
      : answer(route)
  );
}

const json = (status: number, body: unknown) => (route: Route) => route.fulfill({ status, headers: CORS, json: body });

async function openSignIn(page: Page) {
  await supabase(page, 'settings', json(200, { external: { email: true, google: true }, disable_signup: false }));
  await page.goto('/enable-sync');
  await expect(page.getByRole('button', { name: 'Continue with Google' })).toBeEnabled({ timeout: 30_000 });
}

/** Google's page, sending the person straight back with this in the address. */
function googleReturns(page: Page, fragment: string) {
  return supabase(page, 'authorize**', (route) => {
    const back = new URL(route.request().url()).searchParams.get('redirect_to');
    return route.fulfill({
      contentType: 'text/html',
      body: `<title>Google</title><script>location.replace(${JSON.stringify(`${back}#${fragment}`)})</script>`,
    });
  });
}

/** Click, and give back what the pop-up message said. */
async function messageAfterGoogle(page: Page) {
  const message = page.waitForEvent('dialog').then(async (dialog) => {
    const text = dialog.message();
    await dialog.accept();
    return text;
  });
  await page.getByRole('button', { name: 'Continue with Google' }).click();
  return message;
}

test('Google never opens: it says so, and the button works again', async ({ page }) => {
  const attempts: string[] = [];
  // "Nothing to show": the browser stays where it is, as Safari did.
  await supabase(page, 'authorize**', (route) => {
    attempts.push(route.request().url());
    return route.fulfill({ status: 204 });
  });
  await openSignIn(page);
  const google = page.getByRole('button', { name: 'Continue with Google' });
  await google.click();
  await expect(page.getByText('Google didn’t open. Please try again.')).toBeVisible({ timeout: 15_000 });
  await expect(google).toBeEnabled();
  await google.click();
  await expect.poll(() => attempts.length).toBe(2);
  // A repeated address let Safari reuse an old one-time ticket.
  expect(attempts[0]).not.toBe(attempts[1]);
});

test('the sign-in expired: it says so, and the notes are still there', async ({ page, baseURL }) => {
  await openNotes(page);
  await write(page, 'Before signing in');
  await googleReturns(page, 'error=invalid_request&error_code=bad_oauth_state&error_description=OAuth+state+not+found+or+expired');
  await openSignIn(page);
  expect(await messageAfterGoogle(page)).toBe('That took too long, so the sign-in expired. Please try again.');
  await expect(row(page, 'Before signing in')).toBeVisible();
  expect(page.url()).toBe(`${baseURL}/`);
});

test('cancelled at Google: back in Notes, nothing left in the address', async ({ page, baseURL }) => {
  await googleReturns(page, 'error=access_denied&error_description=The+user+denied+your+request');
  await openSignIn(page);
  await messageAfterGoogle(page);
  await expect(editor(page)).toBeVisible();
  expect(page.url()).toBe(`${baseURL}/`);
});

test('no network: a plain sentence, and the address stays typed', async ({ page }) => {
  await openSignIn(page);
  await page.context().route('https://supabase.test/auth/v1/otp**', (route) => route.abort());
  await page.getByRole('textbox', { name: 'Email address' }).fill('someone@example.test');
  await page.getByRole('button', { name: 'Email me a sign-in link' }).click();
  await expect(page.getByText("Couldn't reach the server. Check your connection and try again.")).toBeVisible();
  await expect(page.getByRole('textbox', { name: 'Email address' })).toHaveValue('someone@example.test');
});

test('a wrong code: it says so, and a second try is possible', async ({ page }) => {
  await supabase(page, 'otp**', json(200, {}));
  await supabase(page, 'verify**', json(403, { code: 'otp_expired', message: 'Token has expired or is invalid' }));
  await openSignIn(page);
  await page.getByRole('textbox', { name: 'Email address' }).fill('someone@example.test');
  await page.getByRole('button', { name: 'Email me a sign-in link' }).click();
  await page.getByRole('button', { name: 'Enter a code instead' }).click();
  await page.getByLabel('Six-digit sign-in code').fill('123456');
  await expect(page.getByText(/^That code didn't work\./)).toBeVisible();
  await expect(page.getByRole('button', { name: 'Verify' })).toBeEnabled();
});

test('the database will not open: steps to follow, Reset tucked away, Try again recovers', async ({ page }) => {
  // The app gives it 20 seconds before saying so.
  test.setTimeout(90_000);
  await openNotes(page);
  await write(page, 'Safe and sound');
  // A database worker that never answers, until the test lets go.
  await page.addInitScript(() => {
    const Real = window.Worker;
    (window as any).stuck = true;
    window.Worker = function (url: string | URL, options?: WorkerOptions) {
      if ((window as any).stuck) return new Real(URL.createObjectURL(new Blob([''], { type: 'text/javascript' })));
      return new Real(url, options);
    } as unknown as typeof Worker;
  });
  await page.reload();
  await expect(page.getByText('Notes couldn’t start')).toBeVisible({ timeout: 40_000 });
  await expect(page.getByRole('button', { name: /Reset this device/ })).toBeHidden();
  await page.getByRole('button', { name: 'More options' }).click();
  await expect(page.getByText(/Reset this device/).first()).toBeVisible();

  await page.evaluate(() => ((window as any).stuck = false));
  await page.getByText('Try again', { exact: true }).click();
  await expect(row(page, 'Safe and sound')).toBeVisible({ timeout: 30_000 });
});
