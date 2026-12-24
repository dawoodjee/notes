import { defineConfig } from '@playwright/test';

/**
 * Browser tests: the built web app, used the way a person uses it.
 *
 *   npm run test:web     build, then the signed-out journeys in both engines
 *   npm run test:sync    build, then two browsers syncing (dev server needed)
 *
 * Port 8103 is only for these, so they never clash with the dev server on 8102.
 */
const sync = process.env.E2E_SYNC === '1';
const onGitHub = !!process.env.CI;

export default defineConfig({
  testDir: sync ? './e2e/sync' : './e2e/journeys',
  outputDir: './e2e/.results',
  timeout: 60_000,
  expect: { timeout: 10_000 },
  fullyParallel: true,
  // More than this and the database start-up starves on a laptop.
  workers: sync ? 1 : onGitHub ? 2 : 4,
  // No retries, on purpose: a test that passes the second time is a problem
  // to fix, not to hide.
  retries: 0,
  forbidOnly: onGitHub,
  reporter: onGitHub ? [['github'], ['list'], ['html', { outputFolder: 'e2e/.report', open: 'never' }]] : 'list',
  use: {
    baseURL: 'http://127.0.0.1:8103',
    actionTimeout: 15_000,
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: sync
    ? [{ name: 'chrome', use: { browserName: 'chromium' } }]
    : [
        { name: 'chrome', use: { browserName: 'chromium' } },
        { name: 'safari-engine', use: { browserName: 'webkit' } },
      ],
  webServer: {
    command: `node e2e/server.mjs e2e/.build/${sync ? 'sync' : 'offline'}/dist 8103`,
    url: 'http://127.0.0.1:8103',
    // Never borrow whatever is already there: it could be another build.
    reuseExistingServer: false,
  },
});
