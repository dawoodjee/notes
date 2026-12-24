# Iteration 5: a starting point, not yet a plan

Adam's list (2026-12-20), with what is already known. Each item gets its own short plan before any code.

**Version numbers (Adam, 2026-12-23):** from here on, the version carries the iteration number. Iteration 5 is 0.5.0, 0.5.1 and so on; iteration 6 will start at 0.6.0. Iteration 4 shipped as 0.3.x, so 0.4 is skipped. Test builds keep their suffix (0.5.0-1).

## First: the full numbers (Adam, 2026-12-23: "first thing in 5")
The first version is `/numbers` on notes.casa (iteration 4 Decisions Log, "Know if Notes is working"). "Well organised, simple, but says everything needed at a glance."
- **The Desk page and Insights: live on notes.casa since 2026-12-23** (website `0ed5f22`, Insights 3.52.2). `/numbers` for ten seconds, Desk's "Notes Numbers" for the full story, Insights for your own questions.
- **Later, at about 100 accounts:** a small public page with a few totals.
- **App counts with no ID.** The device keeps its own tally and sends only things like "someone who installed 4 weeks ago was active this week". Adam's call then: ask people first, or on with a switch. The privacy page changes before it ships.
- **Google Analytics and Clarity** on the website, behind the consent banner that already exists.
- **Keep less.** The web server's visit log and Supabase's sign-in records both hold addresses.

## Decisions Log

**The numbers stay private (Adam, 2026-12-23).** With 13 accounts, a total can point at one person, and post names show the marketing plans. *Accepted:* nobody outside can see that Notes is growing. Revisit at about 100 accounts.

**Insights is part of this stage (Adam, 2026-12-23).** Desk's page answers the questions we thought of; Insights answers the next ones without code. *Accepted:* another app to update on a shared server, up to about 0.8 GB of its memory, and 10 more libraries (none of the existing ones change).
- Its dashboard is a file in the website repo, for System Managers only. It can't be edited on the live site.
- Its "last 30 days" stops at yesterday, so ours says "last 29 days, including the current one" to agree with the page.
- Its screens are built on the Mac and copied: building takes about 1.5 GB of memory.
- Its usage reports to Frappe follow `enable_telemetry`, which is off on notes.casa. Checked after installing: still off.
- Just after installing: 2.9 GB of memory and 13 GB of disk free, against limits of 1.5 GB and 8 GB. Memory will drop as Insights gets used.
- How to install or update it is in the website's README. The build's `www/_insights.html` was missed the first time, so `/insights` was a 404 for a few minutes.

**The web app lets go of its database whenever you leave the page (Adam, 2026-12-24).** After Google sign-in, the Safari app stopped on "Opening the local database timed out after 20000ms". Only one page can hold the file, and Safari keeps the page you left, frozen, for the Back button. Coming back with Back now reloads. "Try again" also stops the stuck attempt before starting another. *Accepted:* characters typed in the last moment before leaving may not be saved, as already happens when a page is closed.
- Measured in Safari's engine, on another site after leaving Notes: the old version still held the file, the new one did not. The exact hang was not reproduced, so the frozen page is the likely cause, not a proven one.
- Not covered: a second Notes tab that the browser has put to sleep still holds the file.
- Also: the error page is one centred column on wide windows, and the installed app's curved list corner shows with the browser's title bar too.
- **Live since 2026-12-24:** `20261224-c66701a`. Previous: `20261223-4b19c4f`; to go back, point `~/web-apps/open-notes/current` at it. Still to check: a real Google sign-in in the Safari app on Adam's Mac.
- **For a Mac app (below):** Safari's engine keeps its key in the Mac keychain, and macOS asks again whenever the program's signature changes. Unsigned test builds did this. So a Mac app needs one steady signature before anyone else gets it.

**A way out at every step of sign-in (Adam, 2026-12-24: "provide a way out").** On Adam's Mac the first Google sign-in never opened (Safari's own page crashed), so the spinner ran forever. The second came back as "OAuth state not found or expired". Supabase then used its fallback address, `notes://`, which on a Mac opens Apple Notes and leaves the Google page loading.
- Each attempt now uses a different link (`attempt=`). The logs suggest Safari reused an old one, but that is not proven.
- If Google hasn't opened after 10 seconds, the spinner stops and says so.
- If the database won't open, the error page gives steps. "Reset this device" is under "More options", on phones too.
- `public/sign-in-return.html` is the new fallback page: phones and tablets go on to the app, computers go to web Notes, which says the sign-in expired.
- Tested by causing each failure: all four in Chrome, and the expired sign-in in the iPhone simulator, start to finish. On Android the page opened the app by itself from Chrome's sign-in window, twice. The message inside the Android app wasn't seen: the emulator's build was too old to run today's code.
- **Live since 2026-12-24:** `20261224-b613986`. Previous: `20261224-c66701a`. Still to check: a real Google sign-in in the Safari app on Adam's Mac.
- **Live's Site URL is now `https://web.notes.casa/sign-in-return.html`** (Adam, 2026-12-24; was `notes://`, which is how to undo it). Checked on live: an expired ticket goes to the page, and sign-ins started in the phone app or on the web still return straight to where they began. *Accepted:* expired sign-ins on phones go through this page, so they need the website to be up.

**This Mac's test site now runs the live server's Frappe (16.67.1).** The older copy hid two faults: Insights could not be built, and Desk's side menu was in a format newer Frappe ignores. Building either app needs Node 24.

## 1. Sync hardening (moved from iteration 4)
- **New bug (Adam):** editing a note on web makes the iPad scroll about. Not looked into yet. The likely place is where an arriving edit is put into the open note (`applyRemote` and the caret restore in `components/RichEditor.tsx`).
- **The rest** is in `iteration-4-build-plan.md`, backlog item 1: the remaining sync bugs, and long-offline edits merging as Apple does.

## 2. Planned but not built
- Tables and attachments. Their buttons left the top bar in iteration 4 and come back when they work.
- The Glass, Cosmic and Horizon themes (Settings > Appearance, "Coming soon").
- **Fonts (Adam, 2026-12-21):** today the greyed-out "Fonts" row in Settings > Writing, marked coming soon. When built:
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


## 7. Sync write-ups (from iteration 4, Stage 8b)

### Sync while the app is in the background
**What each platform allows:**
- **iOS** gives an app short background turns (about 30 seconds) at times the system picks, from how often the app is used. Asking for "every 15 minutes" is a floor, not a promise. In practice it's every few hours for an app opened daily, and never for an app the user swiped away in the app switcher.
- **iOS, faster:** a silent push from the server ("content-available") wakes the app when a note changes. That needs Apple push set up, a server job that sends one per change, and iOS still rations them.
- **Android** runs periodic work through WorkManager, every 15 minutes at best, delayed in battery saver and Doze. Push (Firebase) is the faster route, as on iOS.
- **Web** can't sync in the background in any way worth building (Periodic Background Sync is Chrome-only, installed apps only, and also chooses its own times).

**What our app needs for it:**
- **The database key without the user.** A background turn opens the encrypted database, so the key has to be readable while the phone is locked. Today it's stored "when unlocked, this device only" (`lib/crypto/secureStorage.ts`), which a locked phone can't read. Background sync means changing that to "after first unlock, this device only", which most apps use: the key is readable from the first unlock after a restart. That's a security property, so it's Adam's call. With the app's own lock on (Face ID), the key stays behind Face ID and background sync can't run, which is the right trade: lock on means nothing opens unseen.
- **A short turn:** connect PowerSync, wait until it reports up to date or the time runs out, then disconnect. The upload queue goes up in the same turn, which also helps a device that was closed mid-edit.

**Recommendation:** start with periodic background work (`expo-background-task`, which wraps iOS's background task scheduler and Android's WorkManager). It needs no server changes and makes "often up to date when opened" true on both platforms. Leave push until there's a reason the delay hurts. `expo-background-task` is a new dependency, so it's Adam's call when this is planned.

### Sync over the local network, without the server
**Assessment: not worth building.**
- **It's a second sync system.** Devices have to find each other (Bonjour on iOS, NSD on Android), pair securely (the device-link keys could be reused), and merge without the server, which is the job PowerSync and the server do today. Every sync bug would then have two places to live.
- **iOS asks first.** A local-network permission prompt, which the user can refuse, and which reads as alarming for a notes app.
- **The web can't take part.** Browsers can't discover or connect to devices on the local network.
- **The case it serves is rare:** both devices on the same Wi-Fi, but no internet. Every device already keeps working offline and catches up when the internet is back.
- **There's already a cheaper way to get it:** a self-hosted stack (`docs/`, `selfhost/`) on a computer at home is a server on the local network. Devices pointed at it sync over the local network with no new code.


## 8. Signed-out notes on the web (Adam, 2026-12-22)

**Why:** without an account, web notes live only in that one browser (encrypted, never sent to the server). Clearing site data or closing a private window loses them, and Safari may delete them after about a week without a visit. Signing in also adds whatever notes are already there to that account, even on a shared computer.

- **A dismissible pill** while signed out: "Notes are saved only in this browser. Set up sync to keep them safe." Quiet, closable, and only once there is a note worth keeping. Decide in the stage plan how long a dismissal lasts.
- **A reminder before closing the tab,** only when signed out with notes. The limit: browsers show their own fixed wording ("Leave site?") and ignore ours, show it only after the person has typed or clicked, and phones often skip it. So the pill has to carry the message. It also appears on a reload, so check that it doesn't nag.
- **Ask before adding notes on sign-in:** "Add the 3 notes on this browser to your account?" Needs a decision on what "No" does with those notes. Today they are always added (`lib/crypto/reEncrypt.ts`, called from `contexts/AuthContext.tsx`).

- **Offer to install the web app (Adam, 2026-12-23):** after someone signs in on a desktop browser, ask if they want to install Notes. Only where the browser offers an install (Chrome, Edge, Brave: `lib/pwa/install.web.ts` already knows, and Settings has the row). Once, easy to dismiss, and never on top of the sign-in steps themselves. Safari has no such prompt, only File > Add to Dock.

## 9. Personal AI: what the website now promises (Adam, 2026-12-22)
The letter on notes.casa says: "Next comes personal AI that organizes and surfaces the right thought at the right moment, on your own devices. I'm not comfortable giving any company that much access to my life."

- **What that rules out (Claude's reading, for Adam to confirm in the AI plan):** sending notes to a company's AI model by default. Either the model runs on the person's device, or they choose what to share and with whom.
- **The cost:** only models small enough for a phone or a browser.

## 10. A real Mac app (Adam, 2026-12-23: "7B")
Its own project, after the items above.
- **Why:** in a browser's installed app, the icons after Search (extensions, Brave's shield, the menu) belong to the browser, and a website can't remove them.
- **What it gives:** a window with nothing in it but Notes, a Dock icon, a menu bar, and global shortcuts.
- **To settle in its plan:** wrap the web app (Tauri or Electron) or build the iPad app for Mac (Catalyst); signing and updates without the paid Apple program; where the database key is kept.

## 11. Made to be shared (Adam, 2026-12-23)
Growth built into the app, and numbers that say whether it works.
- **Share the app.**
- **Read-only shared notes** as plain web pages, in the manner of Notion.
- **Working on a note together,** in the app.
- **Quote pictures:** pick a passage and post it as an image, like a tweet highlight.
- **Measured as totals only:** shared, opened, clicked "Get Notes", signed up. These are new rows in `Notes Daily Total`, not a new design. A shared note's page never reports which note was opened.
- **To settle:** a shared note has to be readable without the owner's key, so sharing needs its own encryption design before any code.

## The web app's first visit is slow (measured 2026-12-22)
From Adam's Mac, signed out, clean headless Chrome against web.notes.casa, three runs:

| | First paint | Usable |
|---|---|---|
| First visit | 6.7 to 8.5 s, blank until then | 10.0 to 11.6 s |
| Next visit | 0.7 to 4.5 s | 2.3 to 6.2 s |

- **Where it goes:** each round trip took about 0.3 s, then one 1.47 MB script took 2 to 8 s to download. After it arrived, about 3.5 s more passed before the app was usable; that part isn't broken down yet.
- **Part of it is this connection:** GitHub also took 0.4 s just to connect. Measure from another network before judging the server.
- **Proposed order:** 1. ~~Put the splash in the page itself, so the smile shows at once instead of a blank page.~~ Live since 2026-12-23 (`20261223-4b19c4f`): on a first visit the smile shows after 1.1 to 1.4 s, where the page was blank for 6.7 to 8.5 s. The time until usable is about the same, 8 to 9 s. 2. Break down the 3.5 s. 3. Smaller script: Brotli instead of gzip, and load rarely used screens later. 4. A CDN, only if it's still slow (new service, so Adam's call).
