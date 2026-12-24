# Contributing

Notes is open source and built with love, and it gets better when people
join in. You don't need to write code to help: a clear bug report is as useful
as a fix.

| You want to | Do this |
|---|---|
| Report something broken | [Open an issue](https://github.com/dawoodjee/notes/issues/new/choose) |
| Suggest an idea | [Open an issue](https://github.com/dawoodjee/notes/issues/new/choose) |
| Report a security problem | [Report it privately](SECURITY.md), never as an issue |
| Fix or build something | [Open a pull request](#opening-a-pull-request) |

Please be kind. Assume good intent, and criticise the work, not the person.

# Opening an issue

1. **Search first.** If [someone has already reported it](https://github.com/dawoodjee/notes/issues?q=is%3Aissue),
   add what you know there.
2. **Pick a form** and fill it in. One problem or idea per issue.
3. **Leave out anything private.** Issues are public. Never include your notes,
   recovery code, passwords, keys or email address, and check screenshots and
   logs for them.

A good bug report lets someone else see the same thing: the exact steps, what
you expected, what happened instead, and where (device, app version, and whether
you run your own server). For sync problems on your own server,
`docker compose logs powersync` is usually the most useful thing to attach.

A good idea starts with what you're trying to do, rather than the feature.

**What happens next:** one person looks after this project, so replies can take
a while. An issue may be closed if it's a duplicate, can't be reproduced, or
doesn't fit where the project is going, with the reason given.

# Opening a pull request

1. **Talk first if it's big.** Small fixes can go straight to a pull request.
   For a new feature, a new dependency, or anything that touches encryption,
   sync, sign-in or the database, open an issue first so you don't spend a
   weekend on something that can't be merged.
2. **Fork the repository** and [get set up](#getting-set-up).
3. **Make a branch** off `main` ([naming](#branches)).
4. **Make one change**, and [run the checks](#before-opening-a-pr).
5. **Open the pull request** against `main` and fill in the template. Link the
   issue with `Closes #123`. If it isn't finished, open it as a draft.
6. **Respond to the review** by adding commits to the same branch. The
   maintainer merges it when it's ready.

Contributions are released under the project's [MIT licence](LICENSE). Using AI
tools is fine, as long as you understand the change and have tested it yourself.

## Getting set up

1. Run a backend: [docs/self-hosting.md](docs/self-hosting.md).
2. Build the app: [docs/building.md](docs/building.md). Note that `ios/` and
   `android/` are generated, so `npx expo prebuild` is a required step and Expo
   Go will not work.

If you get stuck following either of those, that is a bug in the docs and worth
an issue on its own.

## Branches

One branch per feature or fix, off `main`. Nothing is committed to `main`
directly. Name it after what it does — `fix-android-back-gesture`,
`docs/self-hosting` — and keep it to one thing, so it can be reverted alone.

## Before opening a PR

Type-check:

```bash
npx tsc --noEmit
```

Lint:

```bash
npm run lint
```

Test:

```bash
npm test
```

Use the web app the way a person does, in Chrome and Safari's engine (once:
`npx playwright install chromium webkit`):

```bash
npm run test:web
```

GitHub runs all four on every push and pull request.

**Tests come first.** Write the test, watch it fail for the right reason, then
write the code. A bug fix starts with a test that shows the bug. How something
looks is judged by eye, so send screenshots instead.

Then run the checks that apply to what you touched. They are plain Node scripts
that exercise the real modules.

**Safe anywhere — no server, no database:**

```bash
npx tsx scripts/verify-crypto.ts
```

```bash
npx tsx scripts/verify-plaintext-gates.ts
```

```bash
npx tsx scripts/verify-auth-serialization.ts
```

Run `verify-crypto` for any change under `lib/crypto/`, and
`verify-plaintext-gates` for any change under `lib/plaintext/` — the latter
asserts that nothing in that directory imports Supabase, which is the property
keeping plaintext off the sync path.

**Checks a self-hosted backend end to end** — needs the stack running, creates
two accounts and a note, deletes nothing:

```bash
node scripts/verify-selfhost.mjs
```

**Need a running local stack, and write to it:** `verify-sync.ts`,
`verify-merge-encrypted.ts`, `verify-merge-two-devices.ts`,
`verify-oauth-errors.ts`. These create rows and delete the specific rows they
created. Point them at a throwaway database, never one with notes you want.

**Destructive — read this before running it:**

```
scripts/verify-key-distribution.ts
```

It begins by running `delete from public.user_keys` — **every row, not its
own** — and deleting every encrypted note in the database. That is deliberate
test setup for the key-distribution scenario, and it will take your notes with
it if you run it against a stack you actually use. The `seed-*.ts` scripts
mutate state similarly.

GitHub runs none of the scripts above, so for those, whatever you run locally is
the whole check.

## What makes a PR easy to review here

- **One change per PR.** Two unrelated fixes in one branch is the main reason
  something sits unreviewed.
- **Say what you observed, not just what you changed.** "Verified on a Pixel 6a
  emulator, hardware back returns to the list and the note is saved" is worth
  more than a description of the diff, which is already visible.
- **Match the surrounding comment style.** This codebase explains *why* in
  comments — particularly where the obvious approach was tried and rejected.
  Comments that restate the code are noise; comments that record a constraint
  save the next person a day.
- **Flag anything touching encryption, sync, or auth explicitly.** Those three
  have properties that are easy to break invisibly: plaintext must never reach
  the sync path, RLS rejections must retry rather than drop, and the key must
  never transit the server unwrapped. Say which one you are near and how you
  checked.
- **If you changed the schema**, say whether it needs a migration and whether it
  affects `powersync/sync-rules.yaml`. That file is the self-hosted sync config;
  `sync-streams.yaml` is the hosted one, and both need to stay in step.
