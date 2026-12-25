# Iteration 5, Stage 2: Nothing fails without a fallback

**Status: the smaller version is live on the web since 2026-12-25** (`20261225-167a044`; previous `20261224-8de5b9f`, to go back point `~/web-apps/open-notes/current` at it). The phones get it in their next release. **The rest is half built on `i5-stage2-rest`, see below.** Adam chose to protect words and trust first. Branch: `i5-stage2-fallbacks`. Covers part of items 4, 5 and 6 of `iteration-5-plan.md`.

## Built
| What fails | The way out | Proof |
|---|---|---|
| Saving a note | Kept in memory, tried again after 1, 2, 4, 8 then every 15 seconds, and as you type. "Not saved yet" after four seconds | `tests/saveQueue.test.ts`, `e2e/journeys/failures.spec.ts`, iPhone simulator |
| Leaving a note with unsaved words | The list and the reopened note show those words. Never tidied away as empty | The same |
| Closing the web page then | The browser's own "Leave this page?" | `failures.spec.ts` |
| Reading the notes or folders | "Your notes couldn't be read", Try again. No "0" anywhere until they have been read | `failures.spec.ts`, phone-sized too |
| Drawing the note, the list, Settings | Only that part is replaced. Try again; Copy text for a note | `failures.spec.ts`, the note also on the iPhone simulator |
| Drawing the folders, Sync & Devices | The same | Same code as the ones above, not caused on purpose |
| Drawing the app itself | "Notes ran into a problem", Try again | iPhone simulator, by a temporary break |

**Found on the way:** on a phone the app reopens the last note, so when reading failed the message was behind an empty note with no way back. The list now shows until the notes have been read.

**Not checked:** Android, and the phones' failures have no automatic test. The iPhone was checked by breaking the code temporarily.

## The rest: where it stands (branch `i5-stage2-rest`, NOT ready to merge)
**Written, types clean, not run yet:**
- The line when an action fails (`lib/errors/notice.ts`, `components/NoticeLine.tsx`, `NotesLayout.tsx`).
- "Storage full, not saved" (`lib/errors/storageFull.ts`, `saveQueue.ts`).
- Duplicating a note in one write (`lib/powersync/db.ts`). It used to leave an empty note behind when the second write failed.
- Console: no keyboard or native-animation warnings from our own code on the web (`lib/layout/useKeyboardHeight*`, `BootSpinner`, `AccountField`).

**Written, not connected:**
- `lib/pwa/requireStorage*`: call it in `bootVault()` (`VaultContext.tsx`) before `loadKeys()`. `BootFailureScreen` must recognise `NO_STORAGE` and say "This window can’t keep notes", "Open Notes in a normal window", with no "More options".
- `lib/errors/issueGroups.ts`: use it in `AdvancedView` (`SettingsDialog.tsx`), one expandable row per kind, named like "Other, 1 issue".

**Not started: a real way to lose notes, found by reading every hidden error.** When a device joins an account, `adoptWithKey` (`AuthContext.tsx`) replaces the vault's key first and converts the notes after. `reEncryptLocalNotes` skips a note whose WRITE fails, as if it were unreadable, and the old key is then wiped. Fix: `reEncryptLocalNotes(db, oldKey, newKey)` in one transaction where a failed write throws; only then replace the key; if replacing it fails, convert back. Until then `tests/failures.test.ts` doesn't compile, so `npm test` fails on this branch.

**Then:** empty `e2e/knownConsole.ts` and see what is left (the menus' library may still warn; the "Attempt 1 of 3" line comes from PowerSync's own worker), run all suites and the sync test, look at the line on a phone.

**Tests:** ten new journeys, all seen failing on the old build for the right reasons (`failures.spec.ts` "an action fails", `private.spec.ts`).

**The other hidden errors, all read:** the rest are deliberate (vibration, unreadable old settings, clean-up of files already gone, messages shown another way).

The plan as proposed follows.


## What it gives us
When something goes wrong, the app says so, keeps your words, and shows a way on. Today most failures are caught, but caught quietly: they become a row in Settings > Advanced > Issues that nobody opens.

## What I found (read from the code, not yet caused on purpose)
1. **A save that fails is forgotten.** `NotesLayout.tsx` hands the text over, logs the failure, and never tries again. The note looks saved. The next keystroke would save it, but if you stop typing there, those words are gone.
2. **It can get worse with a new note.** Its stored copy is still empty, so leaving it may delete it as "an empty note".
3. **A list that can't be read looks like an empty list.** Someone would think their notes were gone.
4. **One broken part takes everything down.** Nothing catches an error while a screen is being drawn: the web page goes blank, and phones can stay blank until a restart (accepted 2026-12-08; this replaces that).
5. **A private Safari window waits 20 seconds, then offers a "Try again" that can't help.** Seen in Safari's engine, still to be checked in Safari itself.

## The new idea: an error boundary
In plain JavaScript you wrap risky code in `try/catch`. That doesn't work for a screen in React, because React draws your component later, not inside your `try`. An error boundary is a component that does the catching for whatever sits inside it:

```tsx
<Boundary fallback={(retry) => <NoteCouldNotShow onRetry={retry} />}>
  <NoteEditorPane … />
</Boundary>
```

- **Without one,** React removes the whole app from the screen when any part throws while drawing.
- **With several,** only the broken part is swapped for its fallback. So where they go matters more than having them.
- **What it doesn't catch:** taps, timers and saves. Those keep using `guard()`.

## Every failure, and its way out
| What fails | What the person sees and can do |
|---|---|
| Saving a note | "Not saved yet" on the note. The app keeps the text and keeps trying. Copy text is always there |
| Device or browser storage is full | The same, and it says the storage is full |
| Closing the web page with unsaved words | The browser's own "Leave this page?" |
| Reading the notes or folder list | "Your notes couldn't be read", Try again. Never an empty list |
| Drawing one note | "This note couldn't be shown", Try again, Copy text. The list still works |
| Drawing the list, a sheet or Settings | That part says so, with Try again or Close |
| Drawing the app itself | A plain full page, Try again |
| Delete, move, pin, folders, restore | One short line saying it didn't happen. Nothing half done |
| Opening the database | The page from Stage 1 |
| A private Safari window | Says straight away that private windows can't keep notes, and to open a normal one |
| Syncing | Keeps retrying as now. A note the server refuses is named in Issues |
| Sign-in, link, linking a device | Already has words and tests for web. Phones checked by hand |
| Import and export | Says which file or note failed. The rest carries on |

The first step completes this list by going through every place that logs or hides an error. Dozens of places catch an error and drop it; most look deliberate, and each gets checked.

## Steps
1. **The full list,** in this file: what fails, the way out, and the test that proves it.
2. **Saving.** Keep the text until it is stored, retry with growing gaps and on the next keystroke, never treat a note with unsaved words as empty. This comes first because it is the one that loses words.
3. **Boundaries** around the app, the list, the note, and each sheet.
4. **Lists and actions** that fail say so.
5. **Private windows.** Check whether storage works before opening the database.
6. **Issues, grouped** (item 5): Sync, Account, Security, Editor, Other. Each has a count and opens to its list. Nothing stored changes.
7. **A clean console** (item 6): empty `e2e/knownConsole.ts`. The two known messages come from phone-only features being asked for on the web.

## How it's tested
- **Web:** each row above gets a journey that causes it on purpose, seen failing first. The new tests can already make the browser refuse storage.
- **Logic:** the retry rules, as fast tests.
- **Phones:** a development-only page with a button per failure, like the existing `dev-` pages, checked by hand on the iPhone and Android simulators.

## Done when
- Every row has been caused on purpose and has a way out that works.
- No failure can lose words that are on the screen while the app stays open.
- The list of known console messages is empty.

## Adam's calls
1. **Unsaved words stay in memory only.** Recommended. Writing them to a second place would need the same encryption, and could fail for the same reason. *Tradeoff:* if storage is failing and the app is force-quit, those words are lost.
2. **A quiet line on the note, never a pop-up.** Recommended, because calm is the rule. It appears only after a few seconds of failing, so a hiccup shows nothing. *Tradeoff:* easier to miss than a pop-up.
3. **Private windows get a clear message, not a temporary notebook.** Recommended. A notebook that vanishes when the window closes is the kind of loss this stage is about. *Tradeoff:* you can't try Notes in a private window.

## Needed from Adam
- **Yes or changes to the three calls.**
- **A minute in Safari:** open web.notes.casa in a private window and say what appears. I can't click in Safari.
- Nothing else. No new dependencies, no server or database changes. A release is a separate yes at the end.
