# Iteration 5, Stage 1: Testing

**Status: finished 2026-12-24.** Branch: `i5-stage1-testing`. It was meant to change nothing in the app, but the tests found real bugs, and those are fixed here too (Decisions Log in `iteration-5-plan.md`). Live on the web since the same day; the phones wait for their next release.

## How it turned out
- **26 journeys in each engine,** and a syncing one on this Mac. All but one check inside them (the undo half of "an edit is kept") have been seen to fail with their feature broken.
- **GitHub went red and green again.** With the lost-typing bug put back, both engines failed; with it undone, all three jobs passed.
- **Bugs found:** the last second of typing lost; notes wiped when the browser refused a key for a moment; "Try again" that couldn't; "Load failed" as a message; nameless text boxes and switches.
- **GitHub can run short of Macs.** A Safari-engine job that waits 15 minutes for one is cancelled, not failed. Run it again: `gh run rerun <id> --failed`.

## What it gives us
Today 727 tests check the app's logic in about 6 seconds. None of them opens the app. On 2026-12-24, sign-in failures were found by Adam and then checked by hand. After this stage a browser does that by itself on every push.

## The new idea: a browser test
Playwright starts a real browser and uses the app as a person would:

```ts
test('a note is still there after a reload', async ({ page }) => {
  await page.goto('/');
  await page.getByRole('button', { name: 'New note' }).click();
  await page.keyboard.type('buy milk');
  await expect(page.getByText('Saved')).toBeVisible();   // illustration only
  await page.reload();
  await expect(page.getByText('buy milk')).toBeVisible();
});
```

- **It finds things by their name, not by CSS class.** That's the same name VoiceOver reads out, so a button the test can't find is often one a blind person can't find either.
- **`expect` waits.** It keeps looking for a few seconds before failing. Fixed pauses ("wait 2 seconds") are what make browser tests fail at random, so we don't use them.
- **Each test starts with an empty browser,** so tests can't upset each other and can run side by side.
- **Why keep the 727?** They're fast and point at the exact function. Browser tests are slower, and only show that something in the chain broke. Many small ones, few big ones.

## Steps
1. **Find out if Safari's engine can open our database.** Not known yet. Playwright's private-style windows may refuse the browser storage we use; a window with a saved profile may work. If neither does, browser tests run in Chrome only, Safari stays a check by hand, and Adam hears that before the rest is built.
2. **A test copy of the web app.** Built the way a release is, but with a made-up server address, so it can't reach live. As a second guard, any request to a real address fails the test.
3. **Signed-out journeys,** in both engines:
   - write a note, reload, find it
   - edit, delete, restore
   - folders: make, move a note, delete
   - search
   - lock and unlock
   - two tabs open
   - go offline, reload, write, come back
   - phone-sized and computer-sized windows
   - no errors in the browser console, apart from a written list of known ones that Stage 2 empties
4. **Sign-in failures,** with made-up replies in place of Google and Supabase: Google never opens, expired, cancelled, database stuck, no network, wrong code.
5. **Syncing journeys,** on the Mac only (`npm run test:sync`): two browsers signed in to a throwaway account on the local dev server; an edit in one appears in the other; both edit offline and nothing is lost. The command refuses to run unless the server address is this Mac's own.
6. **Checks on GitHub** on every push: types, lint and the 727 tests; Chrome journeys; Safari-engine journeys. They run side by side, aiming for under 10 minutes. A failure keeps a recording for 7 days. The repo is public, so the recordings are too: tests only ever type made-up notes, and GitHub gets no passwords or keys.
7. **The tests-first rule,** in `CLAUDE.md`, `CONTRIBUTING.md` and the pull request checklist: write the test, watch it fail for the right reason, write the code. A bug gets a test that shows it before the fix. Look and layout are still judged by eye. A web release needs green checks on `main`.

## Done when
- Every journey has been seen to **fail** when its feature is broken on purpose, then pass again.
- One break pushed on a test branch turns GitHub red, and undoing it turns it green.
- The browser journeys pass 10 times in a row. A test that fails now and then teaches people to ignore red.

## Calls already made (cheap to undo)
- Browser tests live in `e2e/`. The 727 stay on their own small runner; moving them gains nothing now.
- Buttons without a name get one. That's the only change inside the app.
- Lint's 7 existing warnings don't block; errors do.
- Firefox is left out for now.

## What it won't catch
- The iPhone and Android apps: their editor, keychain and gestures. Those stay checked by hand.
- The Safari app itself. Playwright has Safari's engine, not Safari, so the page crash of 2026-12-24 would still have got through.
- Real Google sign-in. Google blocks automated browsers.

## Needed from Adam before it starts
1. **OK to add Playwright** (`@playwright/test`, from Microsoft). Development only; it never ships in the app. It also downloads its own copies of Chrome and Safari's engine, a few hundred MB, onto this Mac.
2. **OK for one more port, 8103,** used only while tests run. The rule is 8102 for web and no new ports, but sharing it would mean tests and Adam's open window fighting over the same address.

Nothing after that needs his hands.
