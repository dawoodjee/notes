# Iteration 5: a starting point, not yet a plan

Adam's list (2026-12-20), with what is already known. Each item gets its own short plan before any code.

## 1. Sync hardening (moved from iteration 4)
- **New bug (Adam):** editing a note on web makes the iPad scroll about. Not looked into yet. The likely place is where an arriving edit is put into the open note (`applyRemote` and the caret restore in `components/RichEditor.tsx`).
- **The rest** is in `iteration-4-build-plan.md`, backlog item 1: the remaining sync bugs, and long-offline edits merging as Apple does.

## 2. Planned but not built
- Tables and attachments. Their buttons left the top bar in iteration 4 and come back when they work.
- The Glass, Cosmic and Horizon themes (Settings > Appearance, "Coming soon").
- **Fonts (Adam, 2026-12-21):** today the greyed-out "Fonts" row under Text, marked coming soon. When built:
  - a four-way switch: **Default / Optimal / Book / Script**;
  - a **preview** of a few lines of a note in the chosen font, above or beside the switch, so you see it before leaving Settings.
- **Sign-in and upkeep** (was iteration 4, Stage 12): hands-free sign-in testing, Google sign-in polish, custom email sending, PKCE, then the Expo 58 upgrade. Also check that VoiceOver can reach the save and dice buttons inside the account fields. Moving this group here was Claude's reading of the list; Adam can pull it back.

## 3. Storage with almost nothing on the server
**The goal (Adam):** media lives in the person's own linked cloud drive. The server only passes changes between devices. A file missing on one device is fetched from another. Each device watches its free space and fetches only what's needed; the cloud account keeps the rest. Negligible or no server storage, even for 1,000 users, and very reliable.

**To assess:** whether media should travel through the cloud drive rather than the server.

**First view (Claude, to be tested in the plan):**
- **Through the person's own drive.** Two devices are rarely awake at the same time, so fetching straight from another device can't be the reliable path. It could be a speed-up later.
- **Note text stays on the server.** It's tiny, and it's what makes sync quick.

**To settle:**
- Google Drive first, or iCloud too? iCloud can't be used from Android.
- Encrypting files before they leave the device, and with which key.
- Google's review of apps that use Drive, and the narrowest permission that works.
- What people without a linked drive get.
- What happens when a drive is full, unlinked, or a file is deleted there.
- How a device decides what to drop when space is short, and never drops the only copy.

## 4. Nothing fails without a fallback
**The goal (Adam, 2026-12-20):** every exception that could happen is caught, and each one has a contingency.

**What exists:** `guard()` and `logIssue()` in `lib/errors/issueLog.ts` catch, show and record a problem, and `lib/errors/globalHandlers.ts` catches what nothing else did.

**First view (Claude, to be tested in the plan):**
- **List every place that can fail first:** the editor and its formatting (Adam, 2026-12-20), the local database, sync and its upload queue, sign-in, keys and the keychain, the native editor, files, the network and the server's functions.
- **Decide the contingency for each, then write the catch.** Retry, fall back to what's on the device, undo the step, or say plainly what happened and what to do. A catch that only hides the error is worse than none, because the note looks saved when it isn't.
- **A screen that fails to draw** needs a boundary of its own, so one broken part doesn't take the whole app down.
- **Prove each one** by making it fail on purpose: server stopped, disk full, database locked, bad data in a note.

## 5. A clearer issue log (Adam, 2026-12-21)
Settings > Advanced > Issues lists one row per problem today, with no count and no order.
- **A count you can expand:** the group shows how many issues there are ("3 issues"), and tapping it opens the list.
- **Grouped by kind:** for example sync (one row per note that won't upload), sign-in and account, security, the editor, and everything else. Each group shows its own count and expands.
- Keys already say the kind (`app:sync`, `app:account`, a note id for a note), so the grouping needs no change to what is stored (`lib/errors/issueLog.ts`, `components/SettingsDialog.tsx`).

## 6. A clean browser console (Adam, 2026-12-21)
Check every warning and error in the browser console on the web app, and resolve them: the goal is none. Goes with item 4 (nothing fails without a fallback), since some may be failures that are currently silent.

