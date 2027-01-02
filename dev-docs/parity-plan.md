# Parity plan: web, then iPad, then desktop

**Status, 2027-01-02:** stages 1 to 3 are out: 0.5.7 on web.notes.casa, 0.5.6 on Adam's iPad and as the public iPhone and iPad files, and 0.6.2-dev13 on Adam's phone. Stages 4 (iPad link cards and code blocks) and 4b (images on web, iPad, iPhone and Android) are built and not released: **read "Releasing images" below first, the order matters.** Next: that release, then stage 5. Each stage gets its own branch, and a short plan before any code. Technical notes on the Android features are in `mobile-to-desktop.md`.

## Where things stand (checked in the code)

| Feature | Android | Web | iPad |
|---|---|---|---|
| Link style survives an edit | yes | yes, stage 1 | yes, stage 1 |
| Dividers survive an edit | yes | yes, stage 1 | yes, stage 1 |
| Link popup, open, edit, styles | yes | yes, stage 2 | no |
| Picture previews | yes | yes, stage 2 | no |
| Dictation | yes | Chrome only, stage 3 | yes, stage 3 |
| Code block look, edit date, Midnight | yes | yes, stage 3 | edit date and Midnight, stage 3 |

**Proof of the two losses, before stage 1:** the clean-up step each editor uses was run on Android's HTML. Web (`htmlNormalizer.ts`) and iPad (`GumboNormalizer.c`) both returned the link without `data-notes-layout`, and `<p>a</p><hr><p>b</p>` without the `<hr>`. Opening a note is harmless. Editing it there saves the loss, and sync carries it back to Android.

**`i5-voice`:** 13 commits, and Git reports no conflicts with `main`. No real voice has been tested on it. Dictation works in Chrome only on web, and on newer iPadOS versions.

## Stages

| | Stage | Done when |
|---|---|---|
| 1 | **Stop the losses.** Web and iPad keep link styles and dividers, and show dividers. One shared set of sample notes runs through all three editors. | Every sample note comes back unchanged after an edit on each |
| 2 | **Web links.** Popup, title/address/pill/wide styles, and the computer behaviour below. | Browser tests pass in Chrome's and Safari's engines |
| 3 | **Web catch-up.** Merge `i5-voice`, then the code block look, edit date, Editor settings and Midnight. | The same note looks the same on Android and web |
| 4 | **iPad.** Links and cards inside the native editor, then the rest of stage 3. | Adam has used it on the real iPad |
| 4b | **Images** on web, iPad and Android, made smaller and encrypted. | A photo added on one device shows on the other two |
| 5 | **Desktop.** The web app inside Tauri: Mac first, then Windows, then Linux. | A signed Mac app works offline and updates itself |

Stage 1 ships by itself, on web and iPad, before anything else. Stage 4 begins with a trial of drawing one card in the iPad editor, because that is the riskiest piece. Stage 5 begins with a trial of the encrypted database inside Tauri.

Images joined this plan on 2027-01-02 (Adam: "can we also do images w the right compression").

## Links on a computer

| You do | It does |
|---|---|
| Click | Shows the popup beside the link. In a text link, the cursor lands there too |
| Double-click | Opens it in a new tab, or the browser on desktop |
| Cmd-click or Ctrl-click | Opens it at once |
| Right-click | Open, Copy, Edit, Style, Remove |
| Cmd+K or Ctrl+K | Adds or edits a link |
| Hover | Shows the full address |

There is no swipe with a mouse: the popup and right-click menu change the style. iPad does what Android does with a finger, and what web does with a trackpad. *Cost:* double-click no longer selects a word inside a link.

## Stage 1 plan: stop the losses

Branch `parity-1-stop-losses`. Editor patch `0033` (`i5-voice` holds `0030` to `0032`).

**The idea.** An editor can only save what it has a place for. Cleaning up HTML less strictly isn't enough: a link needs a field for its style, and a divider needs to be a thing the editor can hold.

| Part | Change |
|---|---|
| Links, web and iPad | Keep every `data-notes-*` attribute, known or not, in both clean-up steps and in the editor's own link. Editing a link's text keeps them. `javascript:` stays blocked |
| Dividers, web and iPad | One character in the text, drawn as a thin line, as Android does it. Alone on its line it is saved as `<hr>` |
| Typing beside a divider | The text goes on a line of its own. Backspace just after a divider, or Delete just before it, removes it |
| Blank notes | A note holding only a divider isn't blank. Today it could be deleted as an empty note |
| Sync merge | `noteLines.ts` reads and writes `<hr>` as Android's `HtmlCodec.kt` does. Today it gives up on the whole note and uses the older merge |
| Export and import | A divider is `---` both ways. Link styles have no Markdown form, so they are left out, as on Android |
| Find on web | Counts a divider as the one character it is, or every match after it is painted in the wrong place |

**Proof.** `tests/fixtures/editorNotes.json` is the shared set of sample notes. In each, a letter is typed after "Type here", and everything else must come back the same.
- Android: a Kotlin test. Web: `e2e/journeys/keeps.spec.ts`, in both engines, through the real database. iPad: `/dev-roundtrip` on a simulator, with a real key press in each note.
- Opening a note must write nothing.

**Not in this stage:** cards, popups, and making a divider by typing `----` on web or iPad (stage 1b).

### Stage 1 outcome, 2027-01-01

| Check | Result |
|---|---|
| Logic tests | 889 of 889 |
| Web tests, Chrome's and Safari's engines | 150 of 150 |
| Two devices syncing | 6 of 6 |
| 34 sample notes, a letter typed in each | All kept: Android (test), web (both engines), iOS (real keys, on the iPad Air and iPhone 17 Pro simulators) |
| iOS by hand, in a real note | Backspace and undo on a divider, typing beside one, pasting over one, Select All and paste, retyping a link's label, typing a new address: right each time |
| Look | Light on the iPad simulator, both ways up; dark on the iPhone simulator |

- **The second review found eight problems.** Seven are fixed. The eighth is question 1 below.
- **VoiceOver, not checked:** the simulator tool can't see the iOS note editor as a text field. VoiceOver may not read it either. Check it in stage 4.
- **Found, not fixed:** pictures lose their description (`alt`) on web and iOS, and Android imports `---` from Markdown as text. Both for stage 3.

## Stage 1b plan: dashes and link merging

Branch `parity-1b-dashes-and-link-merge`. Adam, 2027-01-01, on the iPad: "there's no divider when i type the forth dash or a space after". Brought forward from stage 3.

| Part | Change |
|---|---|
| Dashes, web and iPad | As Android (`NotesEditText.tryRule`): four `-` or `_`, or three and then Space or Enter, alone on a plain line. Typing goes on below. Backspace or Undo straight after gives the dashes back, and they stay dashes. Pasted dashes stay as they are. On iOS it has to work with Smart Punctuation on, which turns `--` into `—` |
| Link merging, all apps | A link's address, style and page fields are merged one by one and apply to the whole link. Written in `mergeNote.ts` and `NoteMerger.kt`, held to the same cases: `tests/fixtures/linkMerges.json` |

### Stage 1b outcome, 2027-01-01

| Check | Result |
|---|---|
| Logic tests | 910 of 910. Android: 248 of 248 |
| Web tests, both engines; two devices syncing | 170 of 170, then the dash and divider tests again after the last fix (34 of 34); 6 of 6 |
| Random three-way merges | 20,000, same answer in either order, no typed word or address lost. TypeScript and Kotlin gave the same answer on all 6,000 compared |
| iPad simulator, real key taps, Smart Punctuation on | Four dashes, three and Space, three and Enter, four underscores; Backspace and Undo; lists, words and mixed characters left alone; all 34 sample notes kept |

- **Found in review and fixed:** two unrelated link lines could be paired, and one took the other's address. Android's merge could also give different answers depending on which device uploaded first.
- **On iOS, undone dashes can come back as `—--`:** Smart Punctuation had already changed them.

## Stage 2 plan: web links

Branch `parity-2-web-links`, built together with stage 3. Approved by Adam, 2027-01-01. The behaviour is the table in "Links on a computer".

**The idea.** The link in the note stays an ordinary link: words, an address and a style. The editor only draws it differently. Undo, copy, sync and export keep working because nothing in the text changes.

| Part | Change |
|---|---|
| Drawing | Four styles, sized as on Android (`LinkInk.kt`): **Title** and **URL** are underlined text, **Pill** is a 54-point card with a small picture, **Wide** is 16:9 and up to 480 points. With no picture, the card shows the site's first letter. Saved names stay `title`, `url`, `pill`, `square` |
| Popup | Beside the link, out of the way of the words: the site's name (opens it), the style, Copy, and More for Edit and Remove. Closes on Escape, a click elsewhere or typing. Works from the keyboard |
| Clicks | One click shows the popup, two open the link, Cmd or Ctrl and click opens at once, right-click gives the menu, hover shows the full address |
| Adding | Cmd+K or Ctrl+K adds or edits a link. Space after an address makes a link, as on Android, in the last style used on this device |
| Cards in the text | The cursor treats a card as one thing. Backspace after one removes it, and Undo brings it back |
| Title and picture | The link carries `data-notes-title` and `data-notes-image`. Web shows them and never looks a page up itself. Only `https` pictures on public addresses are loaded, without saying which page asked |
| **Android, small** | Writes those two fields when a link is added or its style is changed. **Today it keeps them on the phone only, so web would have nothing to show** |

**In order:** tests, then Title, URL, popup and clicks, then cards, then Android's two fields. Each part is committed by itself.

**Proof.** Browser tests in both engines for every row of the table, on a phone-sized window too. The 34 sample notes stay unchanged after a letter is typed. Opening a note writes nothing and contacts no site except for pictures already in it. The address check has its own list of bad addresses (`javascript:`, this computer, home networks).

**What Adam will notice:**
- Links added before this show the site's name on web, until their style is changed on the phone. Nothing is filled in by opening a note.
- A link added on web has no title or picture until its style is changed on a phone, and later on iPad or desktop.
- Double-click no longer selects a word inside a link.

**Needs Adam:** a go before release, and a look at the cards. Everything else can run without a stop.

## Stage 3 plan: web catch-up

Same branch and same test pass as stage 2 (Adam: "add more tasks to each batch so that we dont lose time in the tests"). Android is the reference for looks and behaviour.

| Part | Change |
|---|---|
| Dictation | `ipad-0.5.4` is merged, so one line of code serves web, iPad and phone apps again. On the web it works in Chrome only, and its button is hidden elsewhere |
| Code blocks | Android's panel: flush with the text around it, code 12 in from its edge, equal room above the first line's capitals and below the last baseline, same type size and line height |
| Edit date | Optional line above the note, off by default, scrolls with it. Same wording as Android |
| Settings | "Writing" becomes "Editor": space after headings and lists, last edited date, style for new links |
| Midnight | True black, chosen by hand or from 9 PM to 6 AM, then back to the theme before it. Moon button in the list header late at night. Same rules as `MidnightSchedule.kt` |
| Finds from stage 1 | Pictures keep their description (`alt`) through an edit, on web and iOS. Android imports `---` from Markdown as a divider |

**Kept on the device, not synced, as on Android:** Midnight and its schedule, the edit date, the last link style. No change to stored notes or the server.

Shared screens (settings, Midnight, edit date) reach the iPad for free. Code blocks and link cards on iPad stay in stage 4.

### Stages 2 and 3 outcome, 2027-01-01

| Check | Result |
|---|---|
| Logic, Android | 968 of 968; all Android unit tests |
| Web, both engines; two devices syncing | 249 of 249, one skipped on purpose; 6 of 6 |
| 42 sample notes, a letter typed in each | All kept, on web, Android and the iPad simulator (real keys) |
| iPad simulator by hand | Midnight on and off, both settings pages, the edit date |

- **Changed in review:** home, email and phone addresses open (only a picture that loads by itself has to be on a public address); a shortened link is one step for the arrow keys; times are 24-hour, as in the list; Android doesn't write a page's title into a note that was closed meanwhile.
- **"Style for new links" shows on the web only** until the iPad draws cards.
- **Not checked:** dictation in Chrome on the live site, a real page's title and picture going from the phone to the web, and the look on real devices.
- **The iPad comes from `main` again.** `ipad-0.5.4` and `i5-voice` are merged and no longer needed.

## Stage 4 plan: link cards and code blocks on the iPad

Branch `parity-4-ipad-images`, shared with stage 4b. **Approved by Adam, 2027-01-02.**

**The idea.** As on web, the link in the note stays an ordinary link and only its drawing changes. TextKit, Apple's text engine, can't draw a box in place of words that are still there. It can draw a box for one special character, which is how dividers and images already work on iPad. So a card becomes that one character on screen, carrying its words, address and style, and turns back into the same link when the note is saved.

| Part | Change |
|---|---|
| **Trial first** | One Pill card: draw it, type around it, delete, undo, copy, save. If the note doesn't come back unchanged, stop and tell Adam before going on |
| Cards | Title, URL, Pill and Wide, sized as in `LinkInk.kt`. With no picture, the site's first letter |
| Touch | Tap shows the popup, swipe changes the style, as on Android. With a trackpad, as on web |
| Popup | Open, style, Copy, Edit, Remove: the same choices as web |
| Title and picture | The iPad looks the page up when a link is added or restyled, as Android does, with the same address rules (`tests/addresses.test.ts`) |
| Code blocks | Android's panel: flush with the text, code 12 in from its edge, equal room above and below |
| Settings | "Style for new links" appears on iPad |
| VoiceOver | Check that it reads the note and names a card. Left open since stage 1 |

**Proof.** The 42 sample notes come back unchanged with real keys on the simulator, plus new samples with cards at the start, middle and end of a line. Cards are compared side by side with Android.

### Stage 4 trial outcome, 2027-01-02

**The card holds.** 51 of 51 sample notes came back unchanged on the iPad simulator with a real key typed in each, and logic tests passed 978 of 978. By hand: typing right after a card, one Backspace to remove it, undo and redo with all its data, Return on both sides, dark mode. Not checked yet: copy and paste, VoiceOver, larger text, narrow widths.

**An old bug found, live on the iPad:** editing a note with a quote or code block directly above a list saved the list's tags crossed (`<blockquote>…<ol></blockquote><li>`), which the sync merge can't read. Saving is fixed here. Notes already saved that way are repaired when read, in the next run.

### Stage 4 outcome, 2027-01-02

Checked on the iPad simulator with real touches and keys: all four styles, popup, Edit, Remove, undo and redo, swipes both ways, double-tap, a typed address looking up its title, copying a whole note and pasting it back, code panels, and a letter typed into each of the 54 sample notes.

| Found there and fixed | |
|---|---|
| Swiping a card to the right also left the note | The page's own swipe now waits |
| Double-tap opened the page and left the card selected, so the next key would have replaced it | Only ours runs |
| Pictures from WordPress-hosted sites never loaded, on iPad and web | All of 192.0 was treated as private; only two small parts are |
| A quote or code block directly above a list was saved with crossed tags, in the released iPad app too | Patch `0037`, and a repair when such a note is opened. **Released iPads still write it until the next update** |

**Not checked:** trackpad and Cmd+K, VoiceOver, larger text, and a real iPad.

## Stage 4b plan: images

**Approved by Adam, 2027-01-02.** Builds on Adam's decisions of 2026-12-24 and 2026-12-27 in `iteration-5-plan.md`: no lasting copy on the server, encrypted images wait on Cloudflare R2 for at most 7 days, drawn as wide as the text up to 480, corners of 16.

**What happens to a photo**
1. You pick, paste or drop it. The device makes it smaller and removes the location and camera details.
2. It is encrypted with the account's key and kept on the device. The note holds only `<img src="notes-image:ID" alt width height>`, so text sync stays as light as now.
3. If the account syncs, the encrypted file goes to R2. Other devices fetch it, check it and keep it.
4. R2 deletes it after 7 days. A device that needs it later asks, and the next device that has it sends it again.

### Compression
Measured on 2027-01-02 with Apple's six sample photos (1.2 to 2.7 MB each, 2.1 MB on average), using Apple's JPEG encoder and Google's `cwebp`. Similarity is SSIM against the same picture made smaller but not compressed; 1 is identical.

| Longest side 2048 | Average size | Average similarity |
|---|---|---|
| WebP, quality 80 | 288 KB | 0.978 |
| **WebP, quality 85** | **361 KB** | **0.984** |
| WebP, quality 90 | 476 KB | 0.989 |
| JPEG, quality 60 | 472 KB | 0.981 |
| JPEG, quality 70 | 623 KB | 0.986 |

**Proposal: 2048 on the longest side, WebP at 85.** About a sixth of the original. A note shows an image up to 480 wide, which is 1440 real pixels on the sharpest phones, so 2048 leaves room to zoom.
- Smaller images are never enlarged. A PNG, such as a screenshot, stays a PNG when that is the smaller file, so its text stays crisp.
- Safari can show WebP but, as far as I know, can't make it. There it is JPEG at about 70. The trial confirms this.
- *Cost:* the original isn't kept. Someone who wants the full photo keeps it in their photo library.
- *Cost:* a moving GIF becomes a still picture in this version.
- *Not measured:* text-heavy screenshots and photos from a recent phone. Both are in the tests, and the numbers may move a little.

### Parts
| Part | Change |
|---|---|
| Database | One new table, `images`: id, owner, size, when it was sent, when a device last asked for it. It syncs like notes. **The server can see how many images an account has, their sizes and times, never the picture or its note** |
| Server | One Supabase function that hands out a short-lived link to send or fetch one file, only to its owner. The R2 key stays there and never reaches an app |
| Limits | 5 MB an image, 200 MB waiting per account, 8 GB waiting in all, which is under R2's free 10 GB. When it's full, images wait on the device; notes keep syncing |
| Adding | A picture button in the format bar; paste everywhere; drop a file on web and iPad |
| Looking | Tap opens it full screen with pinch to zoom, a description, Save and Remove |
| Not here yet | A grey box of the right shape: "Waiting for your other device" |
| Only in a browser | "Only in this browser" until a phone or tablet has it, because browsers may clear their storage |
| Deleting | A device removes its file 30 days after the last note using it is gone |
| Export | Images go into the export as files |
| New dependencies | iPad: `expo-image-picker` and `expo-image-manipulator`. Web and Android: none. The photo picker needs no access to the whole library |
| Self-hosting | Any S3-style storage works. With none set, images stay on the device that added them |

**Older app versions** show an empty picture and should keep it in the note. A sample note proves that for each released version before anything ships.

**Not in this version** (decided 2026-12-27): backup to Drive, blurred previews, clearing R2 before 7 days. *Already accepted:* until Drive backup exists, an image older than 7 days lives only on the person's own devices. If they are all lost, it is gone. The app says so the first time an image is added.

**In order:** trial of one image on each editor, then making smaller and encrypting, then the table and function on the dev stack, then the three apps. Two build runs (stage 4, then 4b), one full test pass, one push.

**Proof.** Two browsers and a simulator swap images on the dev stack. Tests cover: no location left in the file, a cut-off download refused, offline then online, another account refused, a full waiting area, and an image asked for after 7 days.

**Needs Adam**
1. Yes or changes to both plans.
2. A Cloudflare account with R2 turned on. Cloudflare asks for a checkout step even on the free amount, and I found no fixed spending cap in its R2 pages, which is why the limits above are ours.
3. At release: a go for the live database table, the sync rules and the function, and for new words on the privacy page.

### Stage 4b outcome, 2027-01-02

Pictures work in all three editors: add, paste, copy, describe, view, share or save, remove, undo. Checked with real R2 storage (`notes-dev`): iPad to web and back, web and iPad to Android, Android to web.

**Releasing images: the web goes last.** Every released app (web 0.5.7, iPad 0.5.6, Android 0.6.2-dev13 and the public 0.6.0) thinks a note holding only a picture is empty. Opening such a note there and leaving it **deletes it for good, on every device**. A note with a picture and words is safe. So:
1. Server: the table, the sync rules, the function and its secrets. Old apps ignore them.
2. Privacy page, in words Adam approves.
3. Android and iPad, including the public files.
4. Web, once Adam's own devices are updated. A new web app reaches everyone by itself, so until step 3 is done it could make notes that older phones delete.

**Differs from the plan**

| Plan | Built | Why |
|---|---|---|
| `expo-image-picker` and `expo-image-manipulator` on iPad | No new dependency anywhere | The editor already has native code that reads pasted and dropped pictures, so the same code picks, shrinks and encrypts |
| Save on iPad | Share, which offers Save Image | Saving directly needs one more permission |
| Save on Android | The system's own save dialog | No permission needed |
| Encrypting in JavaScript everywhere | Native on iPad and Android | JavaScript on the iPad is far too slow for megabytes. All three write the same file, and read each other's |

**Worth knowing**
- **The storage checks the size itself.** The link to send a file is signed for one exact size, so a device can't send more than it asked for.
- **Android draws pictures outside the text.** Android keeps drawn blocks of text in memory, so pictures inside them would all stay there and go stale. The text keeps the room, and the editor draws only the pictures in view.
- **Android sends pictures in a job of their own,** so a slow upload never holds up a note.
- **Logging out warns** when this device holds the only copy of a picture.
- **Two equal links side by side stay two on Android.** They became one before. Found by the shared sample notes.
- **Self-hosting:** `selfhost/` runs the `images` function in a container of its own. Without storage settings, pictures stay on the device that added them.

**The full test pass:** logic 1050 of 1050, Android's own tests, web in both engines 267 (one is skipped on purpose), syncing 7 of 7, the database rules, type check and lint. The self-host containers answered on the right addresses; no picture was sent through them.

**Not checked:** real iPad, iPhone and Android phone; pinch; VoiceOver and TalkBack; larger text; dropping from another app; split view; Midnight. On Android also pictures from the keyboard, the on-screen keyboard beside a picture, and Android 7 and 8, which use a spare cipher. Scrolling a note of 18 photos dropped about a third of its frames in a debug build on the emulator; not measured on a phone.

## Questions for Adam

1. **Desktop needs new tools:** Rust and Tauri, and an Apple Developer account for a Mac app that opens without warnings. Confirm before stage 5.

## Who does what

| Work | Model |
|---|---|
| Plan, review, device checks, merge | Opus 5.6, medium |
| Building stages 1, 2, 3 and 5 | Astra 6.3, medium |
| iPad card drawing (stage 4) and the Tauri database trial (stage 5) | Astra 6.3, high |
| Second review of stage 1 and the desktop's key storage | Opus 5.6, high, in a fresh thread |

- One Astra run at a time, one clear job each. No duplicate runs.
- A new thread for each stage, started from this file, so old conversation isn't paid for again.
- Two medium-sized Android runs used about 23% of a 5-hour Codex allowance and 4% of the week. Plan on three or four runs in a sitting.

## Decisions Log

### 2027-01-01: Link previews: each device makes its own, and what can sync safely does
Adam: "each should create an independent/dynamic preview, unless we can sync it w/o a privacy breach, or sync what we can, like the title."

- **The link itself carries its title and its picture's address,** inside the note, which is already encrypted before it syncs. No new table, and no server of ours sees a link.
- **Each device loads the picture from the site itself.** Browsers can't read another site's page, but they can show its picture. Checked in Chrome's and Safari's engines with GitHub, NASA, Apple, the BBC and Wikipedia: every page was blocked, every picture loaded.
- **The title and address are written only when a link is added or its style is changed,** never by opening a note.
- *Cost:* the picture's site sees a visit from each device that shows it. The app sends no note text and asks the browser not to say which page it came from.
- *Cost:* a link added on web shows only the site's name until a phone, tablet or desktop fills it in.

### 2027-01-01: Links on a computer, and stage 1 starts
Adam on the table above: "behaviour sounds good, but i havent tested it because we have only worked on android." Build it that way in stage 2, then Adam tries it on web before it's released.
- *Cost:* double-click opens a link, so it no longer selects a word inside one.
- **Stage 1 starts now,** on `parity-1-stop-losses`.

### 2027-01-01: Stage 1 keeps every `data-notes-*` attribute on a link
Delegated with the stage. Old apps drop link attributes they don't know, so stage 2's title and picture address would be lost by any app still on stage 1 if only the style were kept.
- *Cost:* an unknown or nonsense value is kept and synced for good. Pasted links can carry them too, so stage 2 must check a picture's address before loading it.

### 2027-01-01: A link loaded from a note is left alone
Delegated with the stage, after the second review. The editors used to re-check saved addresses on every edit. That swallowed a following comma or bracket into the link, dropped the link, or joined two neighbours. Now only an address typed since the note was opened is linked, extended and unlinked automatically.
- *Cost:* after reopening a note, typing more onto the end of a saved address no longer extends its link.

### 2027-01-01: 0.5.4 goes out, and the iPad keeps dictation
Adam: "we can update and release. install to ipad and ensure there's no update conflict."
- **The conflict:** the iPad ran 0.5.3, a private build from `i5-voice` with dictation, which was never merged. Installing `main` would have removed dictation. Both use the same database, sync and encryption code.
- **The iPad gets `ipad-0.5.4`** (Adam's choice): `i5-voice` plus `main`. Dictating beside a divider now starts a new line there. *Cost:* until stage 3 the iPad runs a build that isn't `main`, so **any iPad update before then must come from `ipad-0.5.4`**, with `main` merged in. Running `npm run ios:live` from `main` would drop dictation. Stage 3 should merge `ipad-0.5.4`, not `i5-voice`.
- **Web:** `20270101-6c2e8c8`. To go back, point `~/web-apps/open-notes/current` at `20261226-a10e2ca`.
- **The public iPhone and iPad install line was broken** since 0.6.0, whose release had only the Android file. GitHub release 0.5.4 has the iPhone and iPad files and isn't marked latest. Its `install-ios.sh` is also attached to 0.6.0, because notes.casa/apple reads the latest release. *Cost:* until the two version numbers meet, Macs that renew the app say once that 0.6.0 is out, and pasting the line installs 0.5.4. **Every later "latest" release needs an `install-ios.sh` attached too.**
- **Safari refusing its own storage for a moment (found by the browser tests, fixed 2027-01-01).** Twice, on two Macs, a start ended in "Notes couldn't start" with "unknown transient reason (e.g. out of memory)". It happened while the app read its key, before the database was opened; no notes were touched. Reading the key and clearing old files now ask again for about two seconds (`lib/pwa/askAgain.ts`), and only for that error. `e2e/journeys/refused.spec.ts` refuses on demand. The buttons on that screen are now announced as buttons.
- **Safari getting stuck while opening the database (same day, fixed).** After a reload the SDK's first try can fail and keep the file, so its next one waits for ever: 20 seconds of loading, then "Notes couldn't start". A try that hangs is now dropped for a fresh one after 4 seconds, then 7 (`OPEN_TRIES_MS`). Nothing was lost in either case.

### 2027-01-01: Links merge field by field
Adam: "2 proceed", to merging a link's fields one by one and applying a style change to the whole link.
- **Style, title and picture changed on different devices are all kept.** When two devices pick different values for the same field, one wins, the same one everywhere.
- **A new address brings its own page fields.** A title found for the old address isn't carried over. The style is: it's a choice, not a fact about the page.
- **Removed on one device, restyled on the other: the link stays.** *Cost:* now and then a link has to be removed twice.
- *Cost:* until every device is updated, an older one still merges the old way, so Android needs a build with this too.

### 2027-01-01: Stages 2 and 3 together, and bigger batches
Adam, on the stage 2 plan: "yes, but add more tasks to each batch so that we dont lose time in the tests, whatever is most optimal for token efficiency."
- **One build run, one review, one full test pass, one push** for both stages. While building, only the tests of the part being changed run.
- **Android writes a link's page title and picture address into the note** (`data-notes-title`, `data-notes-image`), when a link is added or its style changed. *Cost:* links from before show the site's name on web until then.
- **Dictation reaches the web with this,** in Chrome. It was held back from 0.5.4 and 0.5.5.
- *Cost:* a bigger change to review at once, and nothing of either stage ships until both are ready.

### 2027-01-01: 0.5.6 goes out everywhere
Adam: "make the update everywhere its ready".
- **The privacy page changed first,** in words Adam approved: a link's picture loads from its own website, and dictation stays on the device. It said the app "sends nothing anywhere", which link pictures made untrue.
- **The web release broke for 12 minutes (23:02 to 23:14) and was rolled back to 0.5.5.** A dropped upload had left its rsync running on the server. After every file had been compared, it gave up and wrote its half of the main file over the good one: a blank page for anyone who opened Notes on the web. No notes were touched, and a reload recovers.
- **Now `scripts/release-web.sh` does web releases.** Uploads go to a folder of their own, the release is a compared copy of it, and the live site is opened in Chrome's and Safari's engines after the switch. If it doesn't start, the old release goes back by itself. `scripts/release-web.sh back` does that by hand.
- **The web skips to 0.5.7,** the same app as 0.5.6, so that its files have new names and no browser keeps a damaged one.
- **Public Android stays at 0.6.0.** It doesn't save page titles or pictures into links, and it merges links the old way. *Cost:* the web shows only site names for its links until the next public Android version.

### 2027-01-02: Images join the plan, and stage 4 starts
Adam: "can we also do images w the right compression", then "go, i'll set up the cloudflare account" to the plans for stages 4 and 4b.
- **2048 on the longest side, WebP at 85, no original kept.** *Cost:* the full photo lives only in the person's photo library, and a moving GIF becomes a still picture.
- **A synced `images` table,** so that devices can ask each other for an image after its 7 days. *Cost:* the server can see how many images an account has, their sizes and times. Never the picture, nor its note.
- **`expo-image-picker` and `expo-image-manipulator`** on iPad.
- **Cloudflare R2,** in an account Adam opens. *Cost:* one more company, and no spending cap found, so uploads stop at 8 GB in all.
- **Each image has its own key,** kept in its row under the account's key. Joining another account then changes a line of text per image, not every file on every device. *Cost:* without its row, a file can't be opened, so rows are never deleted while the account lasts.
- **A `saved_at` time on each image's row,** set when a phone or tablet first holds the file. Until then the web says "Only in your browser" beside it. *Cost:* the server can also see that time.
- **Both stages share one test pass.** *Cost:* link cards on iPad wait for images, unless Cloudflare holds images up.

### 2027-01-02: Images, decided while building
- **No new dependencies, and Share instead of Save on iPad.** See the stage 4b outcome. *Cost:* more native code of our own to look after in the editor.
- **Older apps delete picture-only notes, so the web is released last.** They can't be fixed from here. *Cost:* the web waits for the phones, and a device left on an old version can still delete such a note.
