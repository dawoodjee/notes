# Iteration 5

The theme and proposed stages come first. Below them: Adam's list (2026-12-20), with what is already known. Each item gets its own short plan before any code.

**Version numbers (Adam, 2026-12-23):** from here on, the version carries the iteration number. Iteration 5 is 0.5.0, 0.5.1 and so on; iteration 6 will start at 0.6.0. Iteration 4 shipped as 0.3.x, so 0.4 is skipped. Test builds keep their suffix (0.5.0-1).

## The theme: maturity and stability (Adam, 2026-12-24)
"Iteration 5 should be about maturity and stability." **Approved by Adam, 2026-12-24** (Decisions Log). Each stage still gets its own short plan and branch before any code.

| Stage | What | Why here |
|---|---|---|
| 1 | Testing: Playwright, tests first, checks on every push | Everything after it is safer to change |
| 2 | Nothing fails without a fallback (items 4, 5 and 6) | Find the failures before reporting them |
| 3 | Crash reports | Needs stage 2's list of what can fail |
| 4 | Feedback: problems, ideas, voting | Same receiver as stage 3 |
| 5 | Sync hardening (item 1), sign-in upkeep (part of item 2), signed-out notes (item 8), the slow first visit | The known weak spots, now with tests under them |
| 6 | Links with previews | First new feature, and the smaller editor change |
| 7 | Images on your devices, and backup to your own drive (item 3) | Reuses stage 6's work inside the editor |

**Order changed (Adam, 2026-12-26):** stage 5 comes before stages 3 and 4, because sync is where notes are most at risk. *Cost:* until crash reports exist, a crash on someone's device stays unknown unless they tell us.

**Done:** stage 1 (2026-12-24), stage 2 (2026-12-26).

**Moved to iteration 6:** tables, themes and fonts (rest of item 2), personal AI (9), the Mac app (10), sharing (11).

### Stage 1: Testing
**Detailed plan:** `iteration-5-stage-1-testing.md`.

**Today:** 727 fast tests of the app's logic. Nothing opens the real app and clicks, and nothing runs by itself on GitHub.
- **Playwright** opens the web app in a real browser and uses it like a person. It's a new development-only dependency.
- **First journeys:** write a note and find it after a reload; edit, delete, restore; folders; search; lock and unlock; two tabs open; offline and back; every sign-in failure tested by hand on 2026-12-24; two signed-in browsers syncing the same note (dev server only, never live).
- **Browsers:** Chrome's engine and Safari's (WebKit). **Check first** that Playwright's WebKit can open our database at all. It is Safari's engine, not the Safari app, so it would not have caught Safari's own crash on 2026-12-24.
- **Tests first (TDD), as a rule in `CLAUDE.md`:** write the test, watch it fail for the right reason, then write the code. A bug gets a test that reproduces it before the fix. Look and layout are still judged by eye.
- **On GitHub:** types, lint, the fast tests and the signed-out browser journeys on every push. The syncing ones run on the Mac, because they need the dev server.
- **Not covered:** the phones' own editor and keychain. They stay checked in the simulator, by hand.
- **Done when:** breaking a journey on purpose turns GitHub red.

### Stage 2: Nothing fails without a fallback
**Detailed plan:** `iteration-5-stage-2-fallbacks.md` (proposed).

- **The red "Unable to load script" screen is development only.** Installed apps carry their code inside, so they can't show it.
- **The real gap:** once the app is open, an error while drawing a screen can leave it blank until a restart. That was accepted on 2026-12-08 (`lib/errors/globalHandlers.ts`). Only start-up has a recovery screen.
- **Build:** a boundary around the note, the list, the sheets and the whole app. A broken note shows "This note couldn't be shown" with Try again and Copy text, and the rest keeps working.
- Then items 4, 5 and 6 below: the list of everything that can fail, the grouped issue log, a clean console.
- **Done when:** each failure on the list has been caused on purpose and has a tested way out.

**Found by Stage 1's tests, for this stage to settle:**
- **A private Safari window can't open Notes.** Seen in Playwright's Safari engine, not yet in Safari itself. The browser refuses the storage, and after 20 seconds the app says the local database didn't open and offers "Try again", which can't help. It should say at once that private windows aren't supported.
- ~~An unreadable key is treated as a missing one.~~ Fixed in Stage 1, see the Decisions Log.
- **The console's known messages** are listed in `e2e/knownConsole.ts`. This stage empties it.

### Stage 3: Crash reports
**What the app promises today:** "no analytics and no tracking", and without an account "the app sends nothing anywhere" (notes.casa/privacy). Automatic reports change that, so the page changes before the release.
- **Sent:** app version, device type and system version, the kind of error, and where in the code. **Never:** note text, titles, folder names, email, account or device ID.
- **The error's own message is left out too.** It can quote what it choked on, and that can be a note. `NOTES.md` already forbids note text in reports.
- **Where to:** a small receiver on notes.casa, grouped by error with a count. It accepts only the fields above, limits how often it can be called, and deletes after 90 days. Alternative: Sentry, which also catches crashes below our own code, but is another company receiving data from the app.
- **Crashes below our code** (the native editor, the database): the receiver alone misses them. iOS (MetricKit) and Android (ApplicationExitInfo) can hand the app its last crash on the next start. A second step, if needed.
- **Offline:** reports wait on the device, a few at most. Failing to send is never itself reported.
- **Self-hosted copies** send nothing unless their owner sets an address.
- **Done when:** a crash caused on purpose on iPhone, Android and web arrives once, and a test proves that a note's text can't get into a report.

### Stage 4: Feedback
One place in Settings, "Help & feedback", with two choices:
1. **Report a problem.** What happened, plus the app's details, shown before sending. Private: only Adam sees it. An email address is optional, for a reply.
2. **Ideas.** Read what others asked for, vote, or add your own.
- **Where:** a page on notes.casa and a list in its Desk. GitHub's forms stay for people who have an account there.
- **New ideas wait for Adam's OK** before anyone else sees them. This keeps out spam and anything private.
- **States people can see:** Considering, Planned, Done, Not planned (with the reason).
- **One vote per device,** using a random number made only for voting and not tied to the account. Someone determined can vote twice. Accepted, since it's a guide and not an election.

### Stage 6: Links with previews
**Today:** the editor can hold a link, but the app does nothing when you tap one.

| You do | It does |
|---|---|
| Paste or type a link | It becomes a link, and a preview appears when it's ready |
| Swipe it | Changes how it looks: plain link, small card, large card with picture |
| Tap | Open, Copy, Share, Edit, Remove |
| Double-tap | Opens it |

"Type" in "swipe to change type" is read as the look of the link.
- **Clashes to settle in the design:** a sideways swipe already indents a list, so on a link card the card wins. A tap has to wait about a quarter of a second to know it isn't a double-tap. On a computer: click for options, double-click to open, and a menu item to change the look.
- **In the note it stays an ordinary link.** The preview and chosen look live in their own encrypted record. Older versions of the app and exports keep working, and a lost preview never costs the link.
- **Who fetches the preview:** the device, straight from the site. The site then sees a visit, so Settings gets a switch. **Browsers aren't allowed to read other sites**, so web shows the site's name until a phone or tablet has made the preview and synced it. A fetcher on our server would fix that, but it would then see the links in people's notes.
- **The risk:** drawing a card inside the phones' native editor, which is our own changed copy. Try that first, on both phones, before building the rest.
- **Later:** "Share to Notes" from Safari and other apps.

### Stage 7: Images on your devices, backup in your drive
**Adam, 2026-12-24:** images don't stay on the server, but must still reach a person's other devices, now or later. Drive is for backup, not live storage. Backup asks whether to include media. Use as little server storage as possible. **The design below is Claude's proposal; it gets its own plan before any code.**

**The idea: the server is a post office, not a cupboard.** An encrypted image waits there only until the person's other devices have collected it.

1. **Add an image.** The device encrypts it and keeps its own copy. A tiny blurred preview, the size and a list of which devices have it sync with the note, so every device shows its place at once.
2. **Drop off.** The encrypted image goes to the server's waiting area, only if the account has another device.
3. **Collect.** Each device downloads it, checks it's complete, saves it, and says "I have it".
4. **Clear.** Once every device has it, or after 7 days, the server's copy is deleted.
5. **Needed later** (new device, or one that was off for a month): it asks. The next time a device that has the image is open, that device drops it off again, and steps 3 and 4 repeat.

**Rules that keep images safe**
- Phones, tablets and installed apps keep every image by default, so there is normally more than one copy.
- **A browser never counts as a safe copy,** because browsers may clear their storage. An image added on web says "Only in this browser" until a phone or tablet has it, or a backup does. The server's copy still goes after 7 days, so someone who only uses the web needs a backup that includes images.
- Freeing space on a device is offered only for images that another phone or tablet, or a backup, is known to hold.
- Deleting a note for good deletes its images everywhere, through the same list.

**Keeping the server small**
- Large photos are made smaller before sending (the plan settles the size and whether originals can be kept).
- A limit for each account and one for the whole waiting area. When it's full, images wait on the device and go later. Notes keep syncing.
- What sits there is what's in transit, not what people own, so it grows with this week's new images and not with everyone's libraries.

**Backup to Google Drive**
- Turning it on asks: **"Include images?"** with the size of each choice, such as "Notes only, 2 MB" or "Notes and images, 1.4 GB". It can be changed later.
- The backup is encrypted, and opens with the recovery code.
- Restoring on a new device brings back the notes, and the images if they were included.
- `drive.file` still fits: it only reaches files Notes itself made, and Google lists it as non-sensitive ([Google's guide](https://developers.google.com/workspace/drive/api/guides/api-specific-auth)).
- **Check first:** whether the web app can stay linked without asking again every hour.

**The limit, plainly:** after the 7 days, an image can only come from a device that's open, or from a backup. If the one device holding it is lost first, and images weren't in the backup, the image is gone. The app has to say so before that happens, not after.

**Considered and not chosen**
- *Drive as the live store* (the first proposal): ruled out by Adam.
- *Straight from device to device:* both have to be open at the same moment, and phones rarely are. A possible speed-up later.
- *Keeping images on the server, encrypted:* simplest and safest, but it's the storage we're avoiding.

**For the stage plan to settle**
- **Where the waiting area lives.** Supabase's free plan has [1 GB of files and a 5 GB monthly download allowance](https://supabase.com/docs/guides/storage/pricing), shared with note sync, so busy images could hold up notes. Cloudflare R2 has [10 GB free and doesn't charge for downloads](https://developers.cloudflare.com/r2/pricing/), but is another company to rely on, though it would only hold encrypted files. Leaning towards R2. Self-hosted copies need their own choice.
- The 7 days, the limits, and other kinds of media (video, sound, files).
- **New dependencies:** an image picker, something to shrink images, possibly an image viewer.

## First: the full numbers (Adam, 2026-12-23: "first thing in 5")
The first version is `/numbers` on notes.casa (iteration 4 Decisions Log, "Know if Notes is working"). "Well organised, simple, but says everything needed at a glance."
- **The Desk page and Insights: live on notes.casa since 2026-12-23** (website `0ed5f22`, Insights 3.52.2). `/numbers` for ten seconds, Desk's "Notes Numbers" for the full story, Insights for your own questions.
- **Later, at about 100 accounts:** a small public page with a few totals.
- **App counts with no ID.** The device keeps its own tally and sends only things like "someone who installed 4 weeks ago was active this week". Adam's call then: ask people first, or on with a switch. The privacy page changes before it ships.
- **Google Analytics and Clarity** on the website, behind the consent banner that already exists.
- **Keep less.** The web server's visit log and Supabase's sign-in records both hold addresses.

## Decisions Log

### 2026-12-27: Voice and images come next, then back to sync
Adam, from the "Notes" note in the app: "give me images and a light but accurate, well-made voice to note ft asap. them come back to your work. nice rounded borders for all, design stay consistent." The plan is approved.

**Order:** four small fixes, voice (0.5.3), images (0.5.4), the rest of 5a (0.5.5). *Cost:* the iPhone and iPad scroll fix ships first, Android's later. The test with 300 notes and 1,000 waiting edits waits too.

- **Speech becomes text only on the device.** The sound never leaves it and isn't kept. *Cost:* tidying follows rules, so it is less clever than Google's Rambler, and browsers that can't do it on the device (Safari, Firefox) show no microphone.
- **The format bar becomes the listening bar,** and the words land in the note. *Cost:* words shift a little as they are tidied.
  - **Replaced the same day:** see "The voice button stands on its own" below.
- **An image is as wide as the text, at most 480, never wider than the screen,** with corners of 16. *Cost:* a photo takes much of a phone's screen.
- **Encrypted images wait on Cloudflare R2 for at most 7 days,** then R2 deletes them itself. *Cost:* one more company, and an account only Adam can open.
- **Not in the first version of images:** backup to Drive, blurred previews, clearing the server before 7 days. *Accepted:* until Drive backup exists, an image older than 7 days lives only on the person's devices.

**Also in Adam's note, not planned yet:**
- **Midnight mode,** for notes in the middle of the night: dimmer than the phone's lowest brightness, dimmer icons, fonts and keyboard. On by itself at the first open between midnight and 5:59. Easy to switch off from the toolbar, and offered there between 21:00 and 7:00, otherwise in the note menu. Times adjustable in Settings > Appearance: two presets and a custom one.
- **Journals** with smart dates on titles and bullets, written towards the top or the bottom.
- **Growth:** automatic sharing prompts, and ready-made social posts from your own insights.

### 2026-12-27: How voice behaves (my calls while building it)
- **iPhone and iPad use Apple's newer recogniser** through a small module of our own (`modules/voice-listener`), not the library. The library falls back to Apple's servers without saying so when the language isn't on the device. The newer one has no online mode. *Cost:* no microphone below iOS 26.
- **Android uses the library** (`expo-speech-recognition`) from Android 13, only when the recogniser on the device is there. Below 13 it would go online, so there is no microphone.
- **On the web, only real Google Chrome on a computer is asked.** Other browsers built from the same source have the same function, and in one of them (the test browser) calling it crashed the whole page, on every open. If a page ever dies while asking, that Chrome version isn't asked again. *Cost:* no microphone in Brave, Edge and Opera, even where it might work.
- **Accuracy:** 36 recordings made on the Mac (6 sentences, 6 accents) came out 6.5% different, mostly harmless ("two" as "2"). Real voices haven't been measured. The older engine couldn't be compared, because it isn't available in a simulator.
- **In an empty new note,** the first sentence becomes the title and the rest goes under it.
- **With no cursor in the note,** the words go on their own line at the end. With the cursor inside a word, they go after that word.
- **Typing while it listens** keeps the words and stops listening. Another device's edit waits until it stops.
- **The phone's own microphone question isn't "leaving".** The first try used to be dropped by it, and an empty new note was thrown away as well. Leaving for real still stops the microphone and keeps the words.
- **Android shows it is listening only once the recogniser says it is ready.** One that hasn't said so after 8 seconds gives "Dictation stopped. Try again."
- **Found on the way, already live since August:** on a phone, a new note left empty was deleted when you switched apps, and you came back to a blank screen with no way back (Android's back gesture got out, an iPhone couldn't). Now it stays open, as in Apple Notes, and is tidied away when you leave it for the list. *Cost:* if the app is closed while it's open, the empty note is still there next time. A note deleted for good on another device now takes a phone back to the list too.
- **Found on the way, already live:** in Safari on a computer, the first line of a new note wasn't a title. Safari focuses the editor before its content is in, so the title check turned the real title off. Fixed; goes live with the next web release.

### 2026-12-27: The voice button stands on its own
Adam, after trying it on a phone: "i think we need a separate floating button". From three previews: "A but vanish when the keyboard comes on, it shouldnt move. ise the voice wave icon".

- **A round button in the note's bottom right corner,** the same on phone, iPad and web, with the voice wave on it. It never moves. It stretches into the listening bar and shrinks back. No microphone in the format bar or beside Aa.
- **It goes away while the keyboard is up.** *Cost:* to dictate while typing on a phone, close the keyboard first.
- *My calls:* no tap into the note is needed first, and then the words go at the end. It also gives way to the format bar, its panel and Find. The listening bar does ride the keyboard if you tap into the note while it listens, or the keyboard would cover ✓ and ✕. The last line of a note can always scroll clear of the button. On the web that needed a small editor change (patch `0032`).

### 2026-12-26: Stage 5 split, and what sync does when two devices disagree
**Split:** 5a sync; 5b notes written signed out, the install offer, sign-in upkeep, names for the 51 unnamed buttons; 5c the slow first visit.

**Found with two real browsers:** uploads sent the whole note, with this device's old copy of everything it hadn't touched.
- Pinning (or moving) a note while offline **erased** what another device had written in it, on both, without a word.
- Writing in a note while offline undid a pin, a move or a delete made elsewhere. Renaming a folder undid its settings.
- A waiting pin also kept the "last agreed" text from being recorded, so typing after it erased the other device's words too.
- With an outdated "last agreed" text, a pin **repeated** words: "f1 f2 f3 f4 f2 f3". The same pattern as the unexplained Android duplicates of 2026-12-04. That it was this very case can't be proven.

**Fixed in 0.5.2:** an upload carries only the columns that changed here (`lib/sync/changedColumns.ts`). Proven in `e2e/sync/sync.spec.ts`; each case failed on the old code first.

**Decided (Adam):**
- **0.5.2 goes out first, by itself.** *Cost:* one extra install.
- **The same words changed on two devices: keep both,** one line under the other. Replaces "this device wins" (iteration 3 log, 2026-12-10). Comes with the new merge in 0.5.3. *Cost:* now and then a line is there twice and has to be tidied by hand.
- **Deleted on one device, written in on another:** it stays in Recently Deleted, with the new words in it. *Cost:* someone still writing in it sees it leave their list.

*Accepted:* a device on 0.5.1 or older keeps sending whole notes, so everyone is protected only once every device is updated.

**Why a new merge is needed:** on 4,000 random notes, today's merge lost nothing with one edit per device, but lost words in 39% with five and in all with twenty.

### Still open on the server
Around 2 January 2027, once the apps have served everything for a week: move the five loose scripts and old copies to a dated folder outside `sites/`. **Ask Adam first; delete nothing.**

### 2026-12-25: Google Analytics and Clarity on every public website
- **Live** on notes.casa, adam.dawoodjee.com, Road Rager's pages and mii.bantoo.app, from one script: `public/js/analytics.js` in the website repo. Adam: "website can have full analytics", "all analytics, inc clarity".
- **Never in** the Notes app, the Mii till (it shows shops' customers and sales), Road Rager's Android app, or Fi (a private sign-in). Clarity is also off while the game is played.
- **Asked first:** Europe, the UK, US Pacific time and unknown time zones. Everywhere else it is on by default. The time zone replaced a lookup of the visitor's address at ipapi.co.
- *Accepted:* Google and Microsoft now hold data on website visitors, next to a page that says "private enough for your innermost secrets". A time zone is a rougher guess than an address, so someone travelling may be asked, or not asked.
- **Next:** one shared app, `audience`, that collects all projects for comparison. It takes over this script and the weekly counts' doorway. The notes.casa website moves to one anonymous row per visit then, and its privacy page changes with it. *Accepted:* with few visitors, someone who knows a person might recognise their visit. The app stays totals only.

### Weekly counts with no ID (Adam, 2026-12-25)
Branch `i5-app-counts`, here and in the website repo. For release as 0.5.0.
- **Ask first.** Nothing is sent before a yes. *Accepted:* the numbers are a sample of people who said yes, probably the keener ones.
- **A quiet card after the last note,** on up to three days, then again a month later until answered. *Accepted:* with a long list it's only seen by scrolling to the end, so fewer people answer.
- **What is counted:** kind of device, version, sync on or off, how long ago they started, how many notes, days, time and features. All in ranges, one message a week.
- **Each device asks once.** The answer isn't synced, because then the server would know who said yes. *Accepted:* someone with three devices is asked three times.
- **Small groups are hidden:** under five devices in a week.
- **On the server** (Claude's call): totals carry the week's Monday instead of the time they changed. A real time would show which rows changed together, and so rebuild the last message.
- **"This week on this device"** (Adam: "yes, add this week on this device"): Settings > Weekly counts shows your own week exactly. It never leaves the device.
- *Accepted:* Adam's own devices are in the totals if they say yes, because nothing in a message could tell them apart.
- **Order that matters:** the doorway and the privacy page go live before `EXPO_PUBLIC_COUNTS_URL` is put in `eas.json`. Otherwise the next web release would show the card too early.

**Release 0.5.0, how it went (2026-12-26, tag `v0.5.0`, `e0e8aed`; Adam: "release"):**
- **GitHub:** public, with all three files. `notes-0.5.0.apk` (SHA-256 `24305516...e7408a98`), `notes-0.5.0.ipa` (`f11338e2...6f2b71cd`), `install-ios.sh`.
- **Web app:** `20261226-e0e8aed` is live. Previous: `20261225-167a044`; to go back, point `~/web-apps/open-notes/current` at it.
- **Website:** "Beta 0.5.0", nothing else changed.
- **Checked by Adam** on the phone and iPad with test build 0.5.0-1: notes there, last words kept, the card, the settings page. Sync between those two wasn't checked by hand; the two-device browser test passed.
- **Checked here:** updating from 0.3.4 on an Android emulator keeps the notes, typing and leaving at once keeps the words, "No thanks" is remembered. iPhone and iPad simulators passed. The final iPhone file can't run in the simulator.

**Iteration 5 is about maturity and stability (Adam, 2026-12-24: "go with your recommendations").**
- **Order:** the seven stages above. Tables, themes, fonts, personal AI, the Mac app and sharing move to iteration 6. *Accepted:* those wait.
- **Crash reports ask once,** after the first crash, then send automatically. *Accepted:* fewer reports than if they were on from the start.
- **They go to our own receiver,** not Sentry. *Accepted:* crashes below our own code are missed until a second step.
- **Ideas and voting live on notes.casa,** not GitHub. *Accepted:* we build and moderate it.
- **On web, a link preview waits for a phone or tablet to make it.** *Accepted:* someone who only uses the web sees the site's name and no preview.
- **Images: no copy stays on the server, and Drive is backup only.** This replaces the earlier idea of Drive as the live store, here and in item 3. An image without a linked drive still reaches the person's other devices. The way to do it (Stage 7) is proposed, not yet approved.

**Nothing lives only on the server (Adam, plan approved 2026-12-25; live 2026-12-26).** The nginx piece for web.notes.casa was filled in by hand and would have been lost in a server move.
- **Now:** every project on the bench is an app with its own GitHub repo, and nginx pieces ship inside the app. `bench doorways` compares them with the live files; `bench checkup` lists anything that exists only on the server.
- **The template moved** in the website repo, from `deploy/web-app.nginx.conf` to `deploy/nginx/web-app.conf`. Its domain and certificate are in the site's `site_config.json`.
- *Accepted:* nginx still needs one pasted `sudo` line, because an app can't change it. And an edit made in Builder on a live site has to be saved to the repo, or the next update replaces it.
- **The rules and the steps for moving servers** are in the README of the private `audience` repo.

**The last second of typing is no longer lost (2026-12-24, found by the first browser tests).** Leaving a note within a second of the last key lost those words. A new note was deleted as "empty".
- **Why:** the editor saves a second after you stop. On leaving, it handed over what it still held, but a cleanup from July cancelled that save, and the "remove empty notes" check ran before the handover.
- **Now:** leaving saves instead of cancelling, and the check asks the editor first and waits for the save (`components/NotesLayout.tsx`, `components/RichEditor.tsx`).
- The code is shared, so the phone apps have the same fault until their next release. Reproduced on web and on the iPhone simulator, and gone on both with the fix. Android not checked.
- Fixed at the same time: Safari said only "Load failed" when signing in with no connection, and screen readers called every text box "Input Field" and gave switches no name.

**Notes are only deleted when someone chooses it (Adam, 2026-12-24: "fix the Try again and notes wipe bugs too").** On the web, if the browser refused the key to the notes for a moment while opening, the app took it for "no key", deleted the notes on that device and couldn't recover with "Try again". Reproduced in both browsers.
- **Seen for real:** the first start on a fresh Mac at GitHub, in Safari's engine: "The object can not be cloned". Safari locks stored keys with one from the Mac's keychain, and two windows making it at once leaves one refused.
- **Now:** the app asks up to three times in under a second. If that fails it shows "Notes couldn't start" and deletes nothing. "Try again" asks afresh and respects the lock. A second tab can't overwrite the first one's key. A refusal no longer throws away the saved sign-in.
- *Accepted:* with keys that are truly damaged, the app stops at that page until the person chooses "Delete local data and restart". Before, it started empty without a word.
- Unchanged: ten wrong PINs still delete this browser's notes, and so does a key that really is gone.
- **Live on the web since 2026-12-24:** `20261224-8de5b9f`, with the lost-typing fix. Previous: `20261224-b613986`; to go back, point `~/web-apps/open-notes/current` at it. The phones get both in their next release.

**Stage 2, the smaller version first: protect words and trust (Adam, 2026-12-25).** Failed saves, lists that can't be read, and parts that can't be drawn. The rest of the stage waits; `iteration-5-stage-2-fallbacks.md` says what and where.
- **Unsaved words wait in memory only**, and the app keeps trying. *Accepted:* force-quitting while storage is failing loses them. Seen on the iPhone simulator, as expected. On the web the browser asks "Leave this page?" first.
- **A quiet "Not saved yet" on the note, never a pop-up**, after four seconds of failing. *Accepted:* easier to miss.
- **While a note has unsaved words, another device's edit to it waits,** then the two are merged by the next save that works. Showing it at once would replace the words on screen.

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

### One place to see and compare every project (Adam, 2026-12-25; live 2026-12-26)
The `audience` app counts Notes, Road Rager, Mii and the home page, and adam.dawoodjee.com/audience compares them. How it works: `README.md` in `dawoodjee/audience`.
- **Each site keeps its own visits, and the main site collects them hourly.** Visitors only talk to the site they are on, and a site can move servers without breaking this. *Cost:* the comparison can be an hour behind.
- **The Notes website keeps one row per visit**, with no name, address or ID, instead of daily totals. After 13 months a row becomes part of that day's totals and is deleted. *Accepted:* on a day with very few visitors, someone who knows a person's country, phone and time of visit might recognise their row. Visits older than that can't be drilled into. **The Notes app is unchanged: totals only.**
- **No Google or Clarity in the Mii till; Road Rager's Android app is counted only by us; Fi stays out.**
- **Only the first opening of the Mii till on each phone can be counted** (found while building). Later ones come from the phone's own copy. More would mean changing Mii.
- **The privacy wording gained "which pages you open"** (Claude's addition to the approved text, live on the Notes page, pointed out to Adam on 2026-12-26).
- **Counting on Mii is on** since 2026-12-26, after Mii's own privacy page named the counter. A full test sale in the live till sent only "opened it".
- **Mii's shop totals are on the comparison page** (Adam, 2026-12-26: "we must respect our privacy policy"). Only shops whose plan allows it, by Mii's own rule (`mii.plans.analysed`). The totals are a picture of now, replaced every hour, so a shop that changes to Private takes its past sales out too. *Accepted:* no history of these totals, so no "against last month". Money needs five shops selling in one currency. Until "Ask shops to choose a plan" is ticked in Mii, the answer is none.
- **`dawoodjee/audience` and `dawoodjee/adam_website` stay private** (Adam, 2026-12-26). *Cost:* someone running their own Notes website gets no visit counts.
- **Following one person across projects is ruled out:** it would need an ID.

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
**Replaced in part on 2026-12-24:** Drive is for backup, not live storage. Stage 7 above is the current design; the rest here is history.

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
- **Stage 5a part 2, merging line by line (2026-12-27, for 0.5.3).** `lib/sync/mergeNote.ts` and `noteLines.ts`, called by `mergeBody`, so upload, write-back and the open editor all use it. The old string merge stays for notes it can't read.
  - **Measured on 4,000 random notes each at 1, 5 and 20 edits per device:** 0 words lost, 0 repeated, always whole HTML, the same note whoever uploads first. Before: at 5 edits 39% lost words, at 20 every one did.
  - **Beyond the approved table, decided here:** a line one device deleted and the other only ticked or styled stays deleted (no words are lost by it). Two different kinds or colours for the same text: one is picked, the same on both devices. A tick against an untick can't happen: both start from the same state.
  - **Found by simulating both phones in the same line,** which the older simulation never did: a short line that grew a lot became two, and a "." could end up after the other person's word. Both fixed; now in `tests/syncSim.test.ts`.
  - **Tests that changed from "this device wins" to "both kept":** two in `mergeBody.test.ts` and `editorWrite.test.ts` ('partial' is now 'merged'). Three that recorded the old doubling bugs now record that they no longer double.
  - **Limit:** two people replacing the same word at the same moment get the line twice, and one deletes the spare.
- **0.5.2 is out (2026-12-26):** web `20261226-a10e2ca` (previous `20261226-3d09339`), Android and iOS on GitHub (`v0.5.2`), website label. Contents: stage 5a part 1, and stage 2's second half.
  - **Proven on the phone apps too:** with downloads paused, a browser added words and the phone, unaware, pinned the note. The server's text kept the same fingerprint, and both ended with all the words. iPhone simulator and Android emulator.
  - **Found by GitHub's Safari run, fixed in 0.5.2:** a menu press could do nothing. Safari sends a stray page scroll when it settles the view around the cursor; the menu library closed on it and the press was lost. Menus also opened a folder column too far right while the folders were showing. `components/AppMenu.tsx`, `e2e/journeys/menus.spec.ts`.
- **For stage 5b, seen while testing 0.5.2:**
  - VoiceOver hears the account menu on iPhone as one item, so its rows can't be picked one by one.
  - If the account no longer exists, Sync & Devices shows raw text: "Cannot coerce the result to a single JSON object".
  - Android: the keyboard stays open over "Save your recovery code".
- **Fixed in 0.5.1: "Notes couldn't start" when it was only slow (2026-12-26).** The 20-second limit on opening the database also covered downloading its engine (about 600 KB), and the offline copy was downloading the whole app a second time at the same moment.
  - **Now:** the engine downloads first and the clock starts after it (`lib/powersync/engine.web.ts`). A download fails only when nothing arrives for 60 seconds, and then the screen says "Part of Notes didn't download". The offline copy waits until the notes are open.
  - **Proven:** at 45 KB/s, 0.5.0 gave up after 56 s; 0.5.1 opened after 52 s. At 400 KB/s both take 8.5 s, so this isn't a speed-up. Tests: `e2e/journeys/slowstart.spec.ts`, `tests/engineDownload.test.ts`.
  - *Accepted:* on a dead connection the message comes after 60 seconds of silence, not 20. And someone who closes the page before the notes open has no offline copy yet.
  - The phone apps carry their engine inside, so they don't need this release.
  - **Live on the web since 2026-12-26** (`20261226-3d09339`; previous `20261226-e0e8aed`). Served files identical to the build, checked at both sizes.
  - **How it was found was a false alarm.** The two failures seen on live that morning were most likely made by the checking script: Puppeteer's request interception sometimes loses a request from the database's worker (4 of 28 opens hung with it, 0 of 28 without, always on the same small file). Looking into them led to the real bug above, which was reproduced without interception. Release checks must only watch requests, never intercept them.
- **Stage 5a part 3, the view stays still on iPhone and iPad (2026-12-27).** Another device's edit used to throw the view to the end of the note when the cursor was in it. Editor patch `0029`.
  - **Measured on the iPad simulator with a 150-line note:** reading, cursor on screen, cursor off screen, a new line above, a long burst: 0 points moved, also in between (film, frame by frame).
  - **Two older Undo bugs found on the way, also in 0.5.2, both fixed.** Undo in a long note jumped to the top. And the cursor came back one letter too far, because iOS reports the cursor before the text, so the first typed letter was already counted (`lib/notes/undoHistory.ts`).
  - **Android:** see below, 2026-12-27.
- **Stage 5a part 3, Android (2026-12-27, pulled forward by voice).** Ending a dictation by typing slid a long note by two items. The editor (patch `0031`) now keeps the caret and the top line itself, as on iPhone, so the app's own caret repair (`caretMap.ts`) is gone.
- **Voice to note (2026-12-27, for 0.5.3).** `lib/voice/`: `tidy.ts` holds the rules, `insertSpoken.ts` puts lines into a note, `dictation.ts` runs one dictation from start to end. Simulators can't recognise speech, so a build with `EXPO_PUBLIC_VOICE_STANDIN=1` speaks from a script. Never release one: check the bundle for "pack the chargers".
  - **Checked on Android (emulator) with a browser as the second device:** a line added above by the other device moves neither view nor cursor. Edits made unaware of each other all survive, also on one line. An edit that arrives during dictation waits and is then merged.
  - **Not checked by me:** a real voice, on any device. Simulators and the emulator only play a script.
