# Iteration 4 — build plan

**Status:** Stages 1 to 5 (standardise and beautify) approved 2026-12-20. Stage 6 (shortcuts, spacing, motion) approved the same day. Stages 7 to 12 are queued, and each gets its own plan before it starts. Notes written before that use the old numbers: 6 sync, 7 undo, 8 sign-in testing.

**Progress:** Stage 1 done 2026-12-20 (checked on web, iPhone and iPad simulators, light and dark; Android waits for its Stage 4 pass). Stage 2 done 2026-12-20 (every bar control measured on one centre line: web 1440 and the iPad both ways up; looked at on web 1024, 780 and 390; undo/redo used on web and iPad. iPhone checked in dark only. The two-simulator sync check was not run: nothing stored changed). Adam's review fixes done the same day on `i4-moss-theme` (see the Decisions Log). Stage 3 done 2026-12-20 on `i4-menus` (web 1440, 1024 and 390 and a 260-high window; iPad both ways up, light; iPhone dark. The new Android keyboard code is not run yet: it waits for Stage 4's Android pass). Stage 5 done 2026-12-20 on `i4-sign-in-settings`, ahead of Stage 4 at Adam's request (web 1440, 1024 and 390, the whole sign-in and unlock flow run against the dev stack; iPad both ways up; iPhone dark. Gallery: `design/iteration-4/`. Not checked: Android, iPhone light, the camera itself, deleting an account, and logging out with unsynced changes). Stage 4 done 2026-12-20 on `i4-editor-polish` (web 1440, 1280, 1024 and 390, all list kinds with real key presses; iPad both ways up, light and dark; iPhone dark; Android's one pass, dark, which also covered Stage 3's keyboard code, the Stage 5 sheets and the Title rule. Moves table: `editor-moves.md`). The design stages are finished. Fixes before the release done the same day on `i4-pre-release` (list indents, checkbox size, badge, sign-in text, solid backdrop: web, iPad light and dark, iPhone dark, Android dark; a note synced Android to iPhone and back). **0.3.0 released 2026-12-20** (web `20261220-927e181`, iPad, phone, GitHub release with the APK; the iPad's 7-day clock restarted that day). **Stage 6 in progress on `i4-apple-feel`, paused 2026-12-20 at Adam's request.** Done: lists line up, the folder fade and icon, list spacing, the four animations (the tick on web only), shortcuts on web, the iPad shortcut module, the window strip. Left: see "Left in Stage 6". **Stage 6 closed 2026-12-20, out as 0.3.1.** **Stage 7 done 2026-12-20 on `i4-note-look`, not released yet** (see "How it went" under Stage 7). **Stage 7b done 2026-12-20 on `i4-format-reach`** (see "How it went" under 7b). **0.3.2 released 2026-12-20** with Stages 7 and 7b: web `20261220-1b83877` (rollback `20261220-09b2fa8`), iPad, GitHub release with the APK. The phone install waited for it to be plugged back in. The iPad signature was reused, so it still runs out on 26 December. **Stage 7c done 2026-12-21 on `i4-about`** (About, and Log Out as a plain row). **Next: Stage 8, how writing feels.**

## Context
The app works well on the phone, but iPad and web grew screen by screen. Icons sit at different heights, colours and sizes are written out in several files, and menus open under the bars. You asked for the look and behaviour of Apple Notes, with our own lime feel.

I compared Apple Notes on your Mac and your Apple Notes iPad screenshots with our iPad, web and phone. **One pattern explains most of it: Apple has one shared top bar, one set of sizes and one menu style. We have a separate version in each screen.** So the plan builds the shared pieces first, then fixes the screens with them.

**Not looked at live yet:** iPad landscape, Recently Deleted, the folder menus, the Find bar, the key screens, light mode on web, and Android. Each is captured as a "before" picture at the start of the stage that touches it. If one shows something this plan missed, I'll tell you before changing it.

### What the comparison found

| Yours to fix | Cause in our app |
|---|---|
| Top icons at different heights | Three bar implementations with different heights. On web, New note sits 10px above its neighbours. |
| Format options hidden behind the bar | The panel is drawn inside the editor, which sits under the bar. It's also centred in the pane instead of under its button, and is cut off at the bottom. |
| Underline on the selected note | The row separator is still drawn when the row is selected. |
| Full white and black text | The editor has its own hard-coded colours and ignores the theme. |
| Text too big | 17 in the note on every device. Apple Notes on your Mac uses about 14. |
| Ugly web scrollbars | Never styled; the browser's white default shows in dark mode. |
| Blue square checkboxes | We never set a checkbox style, so the editor library's default shows. |
| Settings and sign-in stretched across the browser | No maximum width on the sheet or the sign-in page. |

**The test for every screen** (Adam, 2026-12-20): the app is meant to be therapeutic to use. When two designs both work, pick the calmer one: less on screen, less contrast between layers, less movement.

## Your choices (go in the Decisions Log)
1. **Palette: moss grey.**

   | | Note | List | Text | Secondary text |
   |---|---|---|---|---|
   | Dark | `#151612` | `#1e201a` | `#e4e6dd` | `#9b9e92` |
   | Light | `#fafaf6` | `#f1f2ec` | `#2a2c26` | `#66695f` |

2. **Text size, note / list title:** web 14/13, iPad 16/15, phone 17/16. It follows the device's text-size setting. Nothing is below 12.
3. **Web panes work like the iPad.** A maximise button inside the editor hides folders and list together. The sidebar button hides folders only, so the list can never be hidden while folders show.
4. **Checkbox: a circle on every device,** 75% of the line height and vertically centred. The tick uses the background colour and sits slightly below centre. Phone and iPad need a new app build to show it.

## Calls I made (tell me if you disagree)
- **iPad undo/redo** go in the top-left group: maximise, New note, undo, redo. Web gets them too. With the floating bar gone, the Aa panel holds all formatting, including indent and outdent.
- **Note menu (⋯) on web and iPad:** Settings, Sync & Devices, then the note's own actions, then Delete. With no note open, or in Recently Deleted, the same button stays and shows the first two. The list's ⋯ keeps only Select Notes. The phone keeps its badge menu.
- **Signed out,** the second row stays the red "Sync" row you chose earlier.
- **Last highlight colour** is remembered on each device, not synced.

## What needs you
- **Nothing to start.** Stages 1 to 5 run on the simulators, emulator and web dev server, with test accounts.
- **After Stage 5:** your go for a release, and both devices plugged in to install it.
- **Stages 6 to 8:** each gets its own short plan, because they change how notes are stored or merged.

---

## Stage 1: colours and text sizes (branch `i4-design-tokens`)
**Why first:** a *design token* is a named value, such as "list background", that every screen reads. Change it once and the whole app follows. Doing it last would mean restyling each screen twice.

- **First step:** save this plan into `dev-docs/iteration-4-build-plan.md` above the existing backlog, with a Decisions Log.
- **One source for colours:** new `lib/theme/palette.ts`. `global.css` has three copies of the values (system dark, forced dark, forced light), and a new test checks that they match the file.
- **Remove the duplicates:** `components/RichEditor.tsx`, `contexts/ThemeContext.tsx`, `NoteListPane.tsx`, `DesktopTopBar.tsx`, `DeleteFolderDialog.tsx`, and the web manifest.
- **One type scale per device:** new `lib/theme/typeScale.ts`, chosen by the existing `editorChrome()` (`phone`, `pad`, `desktop`).

  | | Title | Heading | Subheading | Note | List title | Preview |
  |---|---|---|---|---|---|---|
  | Web | 22 | 18 | 16 | 14 | 13 | 12 |
  | iPad | 24 | 20 | 18 | 16 | 15 | 13 |
  | Phone | 26 | 22 | 19 | 17 | 16 | 13 |

- **Headers:** on web and iPad, the large "All Notes" becomes a small bold name with the count beneath, as Apple does. The phone keeps its large title.
- Highlight colours are stored inside notes, so their values don't change. `tests/colourPalette.test.ts` rechecks their contrast on the new backgrounds.

## Stage 2: one top bar, aligned icons, better icons (branch `i4-top-bar`)
- **One bar height and one centre line** across the folder, list and editor panes, from `components/chromeMetrics.ts`. All controls use `IconButton` at one size, including the list toggle, which is bare and smaller today. Fixes the New note offset in `IconButtonGroup`.
- **iPad:** remove the floating format bar (`FormatBar` is then phone only) and add undo/redo, reusing the `history` state and `undo()`/`redo()` already in `NoteEditorPane`.
- **Web panes:** folders collapsed on load, the maximise button in the editor, and "Hide note list" removed. Restoring brings back what was showing before, so collapsed folders stay collapsed (today it always opens both). The rules live in `lib/layout/paneChrome.ts`, which has tests.
- **Phone:** New note loses the lime and takes the search bar's neutral style, with a bolder icon.
- **Icons:** an "Aa" glyph in the system font replaces T, a proper dashed-list icon replaces the minus sign, the checklist icon shows round checkboxes to match the new circles, and ⋯ is horizontal everywhere.

## Stage 3: menus, format panel, and one thing open at a time (branch `i4-menus`)
- **One overlay at a time:** new `contexts/OverlayContext.tsx` records what's open, and opening something closes the previous one. Menus, the format panel, the Find bar, Settings, Sync & Devices, and the folder and move sheets all use it. A confirmation that belongs to an open sheet replaces the sheet's content instead of stacking.
- **Format panel:** one component replaces `TextStylePanel` and `PadStylePanel`. It opens directly under the Aa button, above the bar, and scrolls only if the window is too short. Web draws it as a *portal*: attached to the page itself, so no pane can cover it. `ModalSheet.web.tsx` already does this.
- **Phone format bar and panel, modelled on Apple Notes for iPhone** (Adam, 2026-12-20, with a 66-second recording). This replaces backlog item 3, "Polish the floating format bar". Measured from the recording, in points on a 390-wide screen:
  - **The bar:** 48 high, fully rounded, 12 from each side, 13 above the keyboard. It's one sideways-scrolling row with about 54 from one icon's centre to the next, and icons about 20 wide. An active button fills with the accent colour. Order: Aa, checklist, table, attach, B, I, U, S, highlighter, link, outdent, indent, block quote, lists. We leave out what we can't do yet.
  - **Aa opens the format panel in the keyboard's place.** The keyboard slides down as the panel slides up, in about half a second, and the text stays selected. ✕ brings the keyboard back.
  - **The panel:** about 270 high, 8 from the sides and the bottom, corners about 36. It has a "Format" title and ✕, then a scrolling row of styles (Title to Monostyled) with the active one as a filled pill, then B I U S beside highlighter and colour dot, then the three lists, outdent and indent, and block quote. Rows are 43 high with 14 between them, and each group is one capsule with thin dividers.
  - **Reused:** the panel's contents are the same component as the iPad and web panel. Only where it opens differs.
  - **Risk to test first:** our editor must keep the selection, and keep applying formats, while its keyboard is hidden.
- **Use less power and memory while developing** (Adam, 2026-12-20). Find out what uses the most, then:
  - pause the OrbStack services when no task needs the dev backend, and write down how to bring them back;
  - look at which of the Supabase containers (Studio, analytics, storage, realtime) dev really needs;
  - stop Metro servers and shut down simulators that aren't in use.
  - **Already in force:** iOS by default, and the Android emulator runs only for a check that needs it, then closes.
- **Note menu** gets Settings and Sync & Devices as above, reusing the rows from `AvatarMenuTrigger`. "Account & Devices" becomes **"Sync & Devices"** in the menu, the sheet title and the instructions.
- **One menu style:** same row height, icon size, corner radius and separators in every menu, including folder and note context menus.

## Stage 4: list and editor details (branch `i4-editor-polish`)
- **Selected note:** no separator on the selected row or the one above it.
- **Scrollbars on web:** thin, tinted, and visible only while hovering or scrolling.
- **Tap anywhere to edit:** tapping below the text puts the cursor at the end. My one web test, well below the text, already did this. So I test each device (beside short lines, the bottom padding, a one-line note, an empty note) and fix what fails. Swipe to indent and reading without the keyboard must keep working.
- **Every editing move, compared with Apple Notes** (Adam, 2026-12-20). Do each move in Apple Notes and in our app, on iPhone, iPad and web, and write both results in a table. Fix what differs, or ask Adam where copying Apple isn't clearly better.
  - **Bullets and sub-bullets first:** Enter at the start, middle and end of an item; Enter on an empty item, top level and nested; Backspace at the start of an item, and on an empty one; deleting across several items; joining two items; splitting an item that has sub-bullets.
  - **The rule to hold:** Enter between two bullets must not change the ones below it: not their level, kind, ticks or text.
  - The same moves on dashed, numbered and checklist items, then the rest: title, headings, block quote, monostyled, paste, undo.
  - Each fix gets a test where the rule lives in our code. Native fixes go in the same new app build as the circle checkboxes.
- **Circle checkboxes:** new patch `0011` in the vendored editor:
  - web: `EnrichedText.css`
  - iOS: `generateCheckboxImage` in `EnrichedConfig.mm`
  - Android: `CheckboxDrawable.kt`

  The tick is cut out of the circle rather than painted, so the background shows through in both themes. The tap area stays larger than the circle.
- **Web dev warnings:** done early, in Stage 3, when Adam hit the pop-up: the "Unknown event handler property" errors came from the phone's swipe handler being given to a web `<div>`.
- **Folder names on iPad:** "Recently Deleted" loses its end when selected, because the bold text is wider than the column allows. Found in Stage 2.

## Stage 5: sign-in, Settings and Sync & Devices (branch `i4-sign-in-settings`)
- **One sheet shape:** on web and iPad, a centred card with a maximum width of 560 for Settings and Sync & Devices, and 420 for sign-in. The phone keeps full-width sheets. Files: `ModalSheet.tsx`, `ModalSheet.web.tsx`, `ManageAccountDialog.tsx`, `app/enable-sync.tsx`.
- **Nothing busy behind a sheet** (Adam, 2026-12-20): "settings and sign-in modals should cover the screen, or seriously blur/fade-out the bg, otherwise its visually overstimulating. The notes app is meant to be therapeutic to use". Applies to Settings, Sync & Devices and sign-in.
  - **Proposed:** the phone's sheets cover the whole screen. On iPad and web the card sits on a plain backdrop in the app's own background colour, about 95% solid, so the notes behind all but disappear.
  - **Why a fade and not a blur:** a blur still leaves moving patches of colour, and on iPhone and iPad it needs a new dependency.
  - Show Adam a light and dark preview of the fade beside a full cover before building.
- **Carried from Stage 3:** confirmations inside a sheet replace its content instead of stacking, and menus and sheets get short matching animations that respect Reduce Motion.
- **Same parts on every screen:** one header, the `settings-group` rows, `AuthButton`, one text-field style, and the Stage 1 sizes. Covers sign-in, check your email, save code, unlock, link a device, start over, the lock screen, and every Settings page.
- **Switches** go from green to our lime.
- **Steps stay as they are.** "Type it back" and "Open Mail" are still your call; I'll ask with the new screens in front of you.
- **Screen gallery** of every state, light and dark, per device, in `dev-docs/design/iteration-4/`.

**Then:** your review, and on your go a release that also covers the pending device checks.

## Extra polish I recommend (inside the stages above)
- Hover and keyboard-focus states on every web button and row (Stage 2).
- A readable line length on wide screens: note text stops at about 720px (Stage 4).
- Short, matching open and close animations for menus and sheets, respecting Reduce Motion (Stage 3).
- Simple empty states for "no note open", "no notes" and "no results" (Stage 4).

## Stage 6: shortcuts, spacing and motion, copied from Apple Notes (branch `i4-apple-feel`)
**Approved 2026-12-20.** When in doubt, copy Apple Notes.

### 1. Lists line up
- **All markers share one centre line:** dots, dashes, numbers and circles. All text starts 28 in, at every level, in any mix. Today numbers sit 2px off, and dots sit further right than circles.
- Numbers of two or more digits grow to the left, so the text never moves.
- **How:** the margins and gaps in `components/RichEditor.tsx`. One small function in `lib/theme/` works them out from the circle's size, with tests, so the two can't drift apart. The vendored editor changes only if a device can't follow those values (patch `0014`).
- Notes themselves don't change. Only the drawing does.

### 2. Keyboard shortcuts
One list, in a new `lib/keyboard/shortcuts.ts`, feeds both the web and the iPad. Cmd on Apple devices, Ctrl elsewhere.

| Action | Shortcut |
|---|---|
| **Strikethrough** | **Shift+Cmd+S** (Shift+Cmd+X still works) |
| Title, Heading, Subheading, Body | Shift+Cmd+T, H, J, B |
| Monostyled, Block quote | Shift+Cmd+M, Cmd+' |
| Bullets, Dashes, Numbers | Shift+Cmd+7, 8, 9 **(changed)** |
| Checklist, tick an item | Shift+Cmd+L **(was 9)**, Shift+Cmd+U |
| Indent, outdent | Cmd+] and Cmd+[, or Tab and Shift+Tab |
| Move a list item up or down (web) | Ctrl+Cmd+Up, Down |
| New note, new folder | Cmd+N, Shift+Cmd+N |
| Search all notes, find in note | Option+Cmd+F, Cmd+F |
| Show or hide folders | Ctrl+Cmd+S on Apple devices, Ctrl+\ elsewhere |

- **Web:** `src/web/pmPlugins/ShortcutPlugin.ts` in the vendored editor for formatting. The rest sits beside the existing Cmd+F handler. Each one stops the browser's own action, such as "Save page".
- **Browser limits:** a normal tab keeps Cmd+N, Shift+Cmd+N and Shift+Cmd+T for itself. They should work in the installed app, which I'll check. The old heading shortcuts (Option+Cmd+1 to 3) stay as the way around it.
- **iPad:** iOS asks the focused view which shortcuts it has (`keyCommands`). The native editor gets that list and reports back to the app, which runs the same code as the buttons. They also show up when you hold Cmd, as in Apple's apps.
- **Limit:** on the iPad they work while the cursor is in a note. New note, search and folders are also added at app level, so they work without one.
- Moving a list item by keyboard is web only for now. On the iPad it needs far more native code.

### 3. Folder pane and list
- **Soft fade, one per theme,** at the top of the folder pane, ending in today's colour:

  | | Dark | Light |
  |---|---|---|
  | Moss | `#2b3020` | `#e3e8d3` |
  | Lime | `#26351a` | `#def0c2` |

  The values join each theme in `lib/theme/tints.ts`, so any future theme must bring its own. React Native can draw this itself, so there is no new dependency. The contrast test covers the new colours.
- **All Notes uses the folder icon,** in the folder pane and the "move to folder" sheet.
- **List spacing on web and iPad, measured from Apple Notes on your Mac:** the group label 15 in, the selected row's box 10 in, the note's text 34 in (ours is 26), and 11 above and below (ours is 10). The phone keeps its cards.

### 4. Four small animations
All use the timings already in `lib/theme/motion.ts`, stay under a third of a second, and switch off with Reduce Motion.
- **Notes** slide into place when added, moved or deleted. Not when the app opens, when you search or change folder, or when sync delivers many at once: that would be a screen full of movement.
- **Folders** open and close smoothly.
- **The tick** fades and grows in.
- **Panes** slide when you maximise a note. Only the panes move. Your text re-wraps once, not on every frame.

**Risk:** on phone and iPad the tick is drawn by the text engine itself. If animating it makes typing slower, I'll leave it on web only and tell you.

### 5. Installed web app without the top strip
- The app's bar moves up into the window's title area, beside the window buttons: on the left on Mac, on the right on Windows. Empty parts of the bar drag the window.
- **How:** Chrome and Edge call this *window controls overlay*. One line in `public/manifest.webmanifest` asks for it, and the browser reports where its buttons are, so the bar keeps clear of them. Whichever pane is leftmost or rightmost makes the room.
- The strip's colour follows light and dark. Today it is always dark.
- A normal browser tab, Safari and Firefox don't change.
- **Needs you, one minute at the end:** I can't install web apps in my browser. Open the installed app on your Mac, and click the small arrow in its title bar if Chrome shows one. I can simulate Windows' button position but not run Windows itself.

### Stage 6 closed (2026-12-20)
The finished parts are merged and out as **0.3.1**, because Adam asked to update the apps before pausing. That is ahead of this plan, which merged only when every check had passed.

- **Web:** live (`20261220-09b2fa8`). **iPad:** installed. **Phone:** the build is ready (`open-notes-live-09b2fa8.apk`) and waits for the phone to be plugged in. No GitHub release: 0.3.0 is still the public one.
- **iPad shortcuts:** all 22 pressed on the iPad simulator by a test that sends real key events. They work with and without the cursor in a note, and stay quiet behind a dialog.
- **Android, looked at once:** a mixed list lines up as on the iPhone, and a tick made there synced to the iPhone simulator with its formatting kept.
- **Everything left over moved** into Stages 7 to 9 below. Nothing else is open here.

### Checking Stage 6
- `npm test`, `npx tsc --noEmit` and `npm run lint`. New tests: marker positions, the shortcut list (no duplicates, every entry has an action), fade contrast in each theme, and which pane makes room for the window buttons.
- **Lists:** measured on web, iPhone and iPad: markers on one centre line within 1px, text at the same place, with dots, dashes, numbers and circles mixed at three levels, including a list that starts indented and a two-digit number.
- **Shortcuts:** every one pressed on web, and on the iPad simulator with its hardware keyboard. If the simulator won't pass one through, I'll say which need a real keyboard.
- **Look:** web at 1440, 1024 and 390, iPad both ways up, iPhone. Light and dark, Moss and Lime, next to Apple Notes.
- **Motion:** recorded, then again with Reduce Motion on. Typing speed in a long note measured before and after.
- **Window strip:** simulated button areas for Mac and Windows, with folders open, closed and maximised.
- **Android:** one pass at the end, then the emulator is closed.
- **Regression:** a note with every list kind opens, edits and syncs between two simulators with its formatting unchanged.

Each part is its own commit. The branch merges to main when all checks pass.

## The queue: UI and UX first (reordered 2026-12-20, Adam)

What you see and feel comes first, then what runs underneath. Each stage gets its own short plan. This replaces the older numbering; the old number is in brackets where a stage had one.

### UI and UX

#### 7. How a note looks (branch `i4-note-look`, approved 2026-12-20)
**What I measured** (Apple Notes on your Mac, your iPhone recording, and your iPad screenshots):

| | Apple | Ours now | So ours is |
|---|---|---|---|
| Mac / web: text on line | 13 on 17 | 14 on 20 | too loose |
| Mac / web: dash to its text | 8.5 | about 18 | twice as far |
| Mac / web: side margin | 23 | 16 | too tight |
| iPhone: text on line | about 17 on 26 | 17 on 24 | too tight |
| iPhone: side margin | about 26 | 16 | too tight |
| iPad: line height | about 25 | 22 | too tight |
| Mac theming | tinted folder pane, grey selection | same on every device | |
| iPad and iPhone theming | one plain background, colour only on what's selected | same on every device | |

##### 1. Text and spacing
- **Line heights:** web 14 on 18, iPad 16 on 24, phone 17 on 26. In `lib/theme/typeScale.ts`.
- **Side margins:** web 24, iPad 24, phone 24, with the buttons above kept in line with the text.
- **Full width:** remove the 720 limit in `lib/layout/readingWidth.ts`. I added it, and it's why text wraps early.
- **Lists:** text moves closer to its marker, from 28 in to about 20 on web, and in proportion elsewhere. Markers keep their shared centre line, and circles stay level with plain text, as you chose before. Dashes and dots take the text's colour, as Apple's do. In `lib/layout/listMetrics.ts`.
- **Space around headings and paragraphs:** measured the same way first, then changed only if it differs.
- **Android** uses its own font (Roboto), so its letters will always differ a little from Apple's.

##### 2. Monospace
- A lighter block with no outline, clearly visible against the note. It takes its colour from the theme: a step lighter than the page in dark, a step darker in light, since nothing can be lighter than an almost white page.
- Each theme brings its own shade: Moss and Lime a hint of their green, Minimal a plain soft grey. Code inside a sentence uses the same shade.
- The editor already takes this colour, so no native change is needed.

##### 3. Icons
- **One line weight** for every icon, 1.75 instead of 2, set in one place (`components/ui/icon/`) instead of icon by icon.
- **Checklist:** same design, a filled dot above an empty circle. I only even out the two circles' sizes and the line weight.
- **Redrawn in `components/icons.tsx`:** dashed list, bullets, numbers, indent and outdent, all on one grid so their lines match.
- **B I U S:** slightly smaller and firmer, with a thinner underline and strike.
- **Why not Apple's own icons (SF Symbols)?** Their licence ties them to Apple's platforms, so web and Android would need a second set. One set of our own looks the same everywhere.

##### 4. Switched-on buttons
- **Hover and tap stay a circle,** as they are in 0.3.1.
- **Switched on:** the same size circle as hover, in a stronger moss or lime, like the selected button in the format bar. Today it's a small, faint 28-point circle. It becomes 32 in the top bars, 36 in the format panel and 40 in the phone's format bar.
- A switched-on button still shows a faint change on hover, so it doesn't look dead.
- In `components/IconButton.tsx`, so every bar and panel follows.

##### 5. The bar that breathes
Copied from your recording, frame by frame:
- **Touch:** the bar grows about 4%, in about 0.15 s.
- **Swipe:** a glow follows your finger under the icons. It's barely there: about a third of the preview's strength, tinted with the theme instead of white, and it fades out at the edges.
- **Let go:** it settles back in about 0.3 s, without a bounce.
- **Tap:** the circle around a button appears slightly brighter, then settles into its normal colour. What's on keeps its circle while you swipe.
- **Where:** the phone's format bar, and the shared button bars and format panel on iPhone, iPad and Android. Not with a mouse on web: bars that move under a passing cursor aren't calm.
- **How:** one shared piece, `components/Breathe.tsx`, with its timings in `lib/theme/motion.ts`. It's off with Reduce Motion, leaving only the colour change.

##### 6. Themes
- **Minimal:** no fade. The note list shares the note's background, with a thin line between them. The folder pane is a slightly raised, rounded panel. The selected note is solid moss, and the selected folder is grey with moss text. It keeps our soft off-white and near-black, because pure black and white would break the calm rule.
- **Moss and Lime** keep today's look.
- **Settings > Appearance:** Minimal, Moss and Lime to pick from, then "Use on: Everywhere | Web | Mobile". A line underneath always says the result, for example "Web: Moss. Mobile apps: Minimal."
- **"Mobile" means the installed iPhone, iPad and Android apps.** The web app in a phone's browser counts as web.
- **How it's stored:** one new synced setting, `theme.v2`, holding the theme and where it applies. Settings are already stored as name and value pairs, so the server doesn't change.
- **What you'll notice on updating:** if Lime is saved, it stays everywhere. If Moss is saved, it's treated as "no choice made", because Moss was the default. So **your iPad and phone switch to Minimal**, and web stays Moss. Devices still on 0.3.1 keep their old setting until updated.
- **How it's built:** a small tested function in `lib/theme/` turns the saved choice and the platform into one theme. Each theme can now bring its own background colours as well as its accent. The few places that read colours directly (the editor, the fade, the list's bar) ask the theme instead.

##### 7. The tick animation on iPhone, iPad and Android
The tick fades and grows in, as on web. It's a small change to our copy of the editor (patch `0015`). **If typing in a long note gets slower, I leave it out and tell you.**

##### Checking it
- **Code:** `npm test`, `npx tsc --noEmit` and `npm run lint`. New tests:
  - which theme shows, for every theme, every place and both platforms, including old saved settings;
  - text contrast of at least 4.5:1 in Minimal, light and dark;
  - marker and text positions at the new sizes;
  - monospace text contrast of at least 4.5:1 on its block, in every theme.
- **Text:** the same note in our app and in Apple Notes, measured again: line height, margins and marker distance within 1 point of the targets above. Long lines reach the pane's edge at 1440 and 1024.
- **Themes:** change the theme on web and see it arrive on the iPad simulator, then each "Use on" option on both.
- **Buttons and bar:** hover, press and on states for every bar, as screenshots. The bar's touch, swipe and release recorded and compared with your recording, then again with Reduce Motion on.
- **Look:** web at 1440, 1024 and 390, iPad both ways up, iPhone; light and dark; all three themes.
- **Editor patch:** a note with every kind of list, code and highlight opens, edits and syncs between two simulators with its formatting unchanged. Typing speed in a long note measured before and after the tick.
- **Android:** one pass at the end, then the emulator is closed.

The branch merges to main when all of this passes.

##### How it went (2026-12-20)
Pictures: `design/iteration-4/note-look-before-after.jpg` and `themes-web.jpg`.
- **Measured on web:** lines 18 apart, margin 24, text 20 in from its marker, and the note uses the pane's full width.
- **Themes:** all three, and all three "Use on" options, changed on Android and seen arriving on the iPhone, dark and light. Web: Moss (dark and light), Lime and Minimal.
- **The bar** was recorded on the iPhone, Android and both iPad bars: it swells, glows under the finger and settles.
- **The tick** plays on a tap, never when a note opens. Typing doesn't pay for it: 3 of 1,763 samples were in drawing checkboxes.
- **Fixed on the way:** the monospace block was almost invisible on the devices (the editor thinned its colour to 40%); numbered lists sat 8 points right on Android; the format bar was wrong at the end of a note that had just opened on iOS.
- **Not checked:** a theme change arriving from the web app (the test copy is signed out; Android to iPhone was used instead), the tick with Reduce Motion on (written, not run), and anything on a physical device.

#### 7b. Formatting within reach (branch `i4-format-reach`, approved 2026-12-20)
##### What changes

###### 1. The centre of the top bar (iPad and web)
- **Aa, then your top two,** in one capsule, centred. It starts as bold and highlight. Each button lights up when it's on.
- **Table and paperclip** go too, since neither works yet. They come back when they're built. The checklist stays in the Aa menu and on Shift+Cmd+L.
- **What's counted:** bold, italic, underline, strikethrough, highlight, the bullet, dashed and numbered lists, and block quote, whether you use a button, a menu or a shortcut. **The checklist is never picked,** because you asked for it off the bar. Tell me if you'd rather it could earn a place.
- **So the buttons don't jump around:** the pair only changes when you open a note, and only when another button is clearly ahead. Older use slowly counts for less, so it follows your habits.
- **Stored** as one new synced setting, `formatuse.v1`. The server doesn't change. If both devices save at the same moment, a few counts are lost, which doesn't matter here. Only counts are stored, never text.
- **Files:** a small tested function in `lib/notes/formatUse.ts`; `lib/settings/settingKeys.ts`; `components/DesktopTopBar.tsx` and `components/PadTopBar.tsx` share one new centre group; counting happens in `runTool` in `components/RichEditor.tsx`, which every route already passes through.

###### 2. Aa on web: a list
- With a mouse, Aa opens a compact list like a Mac menu: styles, then lists, then quote, then a row with B I U S and highlight. The current style has a tick, and shortcuts are on the right.
- Arrow keys, Enter and Escape work.
- **Touch keeps today's panel:** iPad, phones, and the web app on a touch screen.
- **The cursor goes back to the note when the menu closes.** Today it doesn't on web, which I found in Stage 7.
- **Files:** new `components/FormatMenu.tsx`. It reuses `placeUnder` (`lib/layout/formatPanel.ts`), the names and keys in `lib/keyboard/shortcuts.ts`, and the same active and dimmed rules as the panel.

###### 3. Sync & Devices first, then Settings
In the note's ⋯ menu and the menu with no note open (`components/NoteEditorPane.tsx`). The phone's badge menu already has this order.

###### 4. Optional name, and Anonymous
- **Full name is optional.** The sheet closes without it. Username and email are still needed.
- **An "Anonymous" checkbox** under Full name. Ticking it:
  - clears the name, deletes it from your profile, and hides the field;
  - fills in a random name such as `quiet_comet` or `velvet_otter`, with a shuffle button. You save it with the tick, as today.
- **If you already have a username,** it stays until you shuffle and save. The server allows one change every 30 days, so shuffle first, then save. The sheet will say when you can't change it yet.
- **No database change:** "anonymous" simply means no name is saved. Unticking shows the field again.
- **Your badge** shows the first letters of your username when there's no name. Today it would use your email, which isn't very anonymous.
- **What it doesn't hide:** your email, which sign-in needs. If you signed in with Google, the sign-in record on the server still holds the name Google sent. The app won't show it or copy it, and the sheet won't claim otherwise.
- **Files:** `components/ManageAccountDialog.tsx`, `lib/auth/initials.ts`, and a tested word list in `lib/auth/randomName.ts` that keeps to the username rules (20 characters at most, no double underscores). Names are checked for being free with the existing `suggestAvailableUsername`.

###### 5. Softer strikethrough
- **Web:** plain CSS.
- **iPhone, iPad and Android:** a small change to our copy of the editor, patch `0016`. The grey is only how it's drawn. **It must never be saved into the note as a text colour,** so I test that a struck line saves exactly as it does now.
- Highlighted text keeps its highlight colour when struck.
- **The S button** gets the thinner, fainter line too (`components/formatLetters.ts`).
- The letters stay readable: at least 4.5:1 contrast in every theme, with a test.

###### 6. The deformed cursor on web
- Nothing in our code sets the cursor's shape on web; the browser draws it. So this is something about the line it's in, or about an edit arriving.
- **I look first:** the cursor on every kind of line, empty and full (headings, lists, checklists, monospace, quote), then while another device edits the same note, in 0.3.1 and in the new version.
- Your screenshot will point me to the right one. **Paste it whenever you can;** I'll start without it. If I can't reproduce it, I'll say so rather than guess at a fix.

##### Checking it
- **Code:** `npm test`, `npx tsc --noEmit`, `npm run lint`. New tests: which two buttons are chosen, including ties, old habits fading and never the checklist; 1,000 random names against the username rules; initials without a name; strikethrough contrast.
- **Web:** the bar and list at 1440, 1024 and 390, light and dark; every row of the list used with the mouse and the keyboard; the cursor back in the note after it closes; the panel still opens on a touch screen.
- **iPad simulator:** the new bar both ways up. Use italic often on the iPad and see it arrive on web's bar after the next note opens, with both signed in to the same dev account.
- **Account, on the dev server:** a new account closes the sheet without a name; Anonymous deletes the saved name, checked in the database; shuffle, save, and the 30-day message.
- **Strikethrough:** a struck and highlighted line on web, iPhone, iPad and Android. The saved note is identical before and after.
- **Android:** one pass at the end, then the emulator is closed.

#### 7c. About, and a log out you can find (Adam, 2026-12-20: "we need to do the about soon")
- **About:** the app's name and version at the bottom of Settings, as a link. It opens a small About card with the version, the author, a one-line description, and a link or two (the website and the source code). **Moved 2026-12-23** (Adam, from four drawn options): the link is now a full row under Settings in the profile menu and in the iPad and web note menu, "Notes 0.3.3" with the number muted and a Beta pill, and it opens About directly. The small line at the bottom of Settings is gone, so About is reached only from the menu.
- **Log out is hard to spot, mostly on phones.** Make it easy to find without making it louder than it needs to be. Look at where Apple puts Sign Out before choosing.
- Small, so it goes before Stage 8. Its own short plan first.

**How it went (done 2026-12-21 on `i4-about`):**
- **About** is a page inside Settings, reached from a quiet "open-notes 0.3.2" line under the last group: icon, name, version, one line, "Made by", and Website and Source code links. The words and links live in `lib/about.ts`, so the Stage 11 rename touches one file.
- **The version comes from expo-constants,** which a build copies out of app.json when it is built, not at prebuild. Checked: the 0.3.2 release build carries 0.3.2. Old debug builds show the version they were built at (the simulators said 0.2.5 and 0.3.1), which is right for them.
- **Log Out** is a red row in its own group, the last thing in Sync & Devices, with the 128-point gap gone. It has no chevron, because it doesn't open a page. Same handler, so the unsynced-changes check is unchanged.
- **Checked:** web 1440 dark and 390 light (version line, About, back; the Website link asked to open a new tab, which the test browser blocks); iPhone simulator, dark (the Log Out row at the end of Sync & Devices, About); iPad simulator, About both ways up, light. 656 tests, tsc, lint (no new warnings).
- **Not checked:** tapping Log Out itself, to keep the test account signed in; Android.

#### 8. How writing feels
1. **Slow typing** (was 8). First in the stage, so the items after it are judged against a known speed. Measure with a long note, with sync on and off, then fix what the numbers show.
   - **Lead from Stage 7:** on iOS, nearly all of the time goes into turning the whole note into HTML on every key (1,683 of 1,763 samples in an 82-line checklist; 40 to 85 ms a key in a debug build).
   - **Check on a real device:** letters went missing twice on the simulator while two test tools were typing at once. 950 letters typed afterwards all arrived.
   - **Web, two small ones:** closing the format panel doesn't give the cursor back to the note. Typing in the same instant as the first click into a note put the text at the top; with a normal pause it was right.
2. **Indenting a bullet moves only that bullet** (Adam, 2026-12-21: "sub-items dont move with it unless selected"). Only the selected lines move, by every route: Tab, the buttons, the shortcuts and the swipe, on web, iOS and Android. Whether outdenting needs a change to how notes are stored is still open (see "Needs Adam's call").
3. **Swipe to indent works along the whole line,** including the space before the marker (Adam). The outer 24 points stay with the iPhone's and Android's own back swipe.
4. **Tapping anywhere on a line puts the cursor in it** (Adam), including the space before the marker. A tap on the circle itself still ticks it.
5. **Smart spacing** (Adam): if the two headings before it are each followed by an empty line, a new heading gets one too. If they aren't, it doesn't. Undo takes it away again.
6. **Copy, cut and paste keep their formatting** (was 9), inside the app and to and from other apps.
7. **Undo that keeps its history** (was 11) across launches and other devices' edits.

**Item 1, how it went (2026-12-21, measured on Adam's Galaxy over cable with test builds 0.3.2-1 to -5):**

| Step | A key, start to finish | What it fixed |
|---|---|---|
| 0.3.2 | ~1 key a second, letters arriving late | — |
| Pane stops redrawing on every key (`100e16e`) | no change felt | iOS: pane redraws 24 → 4 per 40 keys |
| Save after a 1 s pause, not 200 ms; unchanged notes keep their object | "small improvement" | fewer saves, each ~58 ms, no longer one per key |
| Patch 0017 (list spans) | 435–990 ms → ~50 ms, "much faster" | the real cause |

- **The cause:** a system trace showed each key's `commitText` taking ~600 ms, almost all of it ~130 Android text re-layouts. The editor's list, checkbox and quote spans (and the whole-note line-height span) told Android they change text size, so Android re-laid out every one after the cursor, twice, on every key. They don't change size; patch 0017 drops that and re-lays out once when one is added or removed. Details in `vendor/react-native-enriched-html/VENDORED.md`.
- **Not the cause:** building the note's HTML (1–2 ms on the phone), the app's per-key style work (~12 ms), JavaScript.
- **Still there, harmless to typing:** JavaScript pauses ~250 ms once a second while it saves. Typing no longer waits on it.
- **Measuring stays,** switched off: `lib/perf/keyTiming.ts`, on only in a build with `EXPO_PUBLIC_KEY_TIMING=1`. Test builds show their number in About ("0.3.2-5") via `EXPO_PUBLIC_TEST_BUILD`.
- **Saving now:** after a 1 s pause, and straight away on leaving the note or the app going to the background (the last 200 ms of typing used to be lost on leaving a note).
- **The two web ones:** closing the format panel already gave the cursor back (`1692130`, Stage 7); checked by Escape, a click outside, Aa again and picking a style. Typing in the same instant as a click was only wrong for a click in the blank space below the text: the key went to the top. Patch 0018 puts the caret at the end on that click, at once. Checked in the browser: click below the text and type at once, the letter lands at the end; a click on a line still lands on that line. The list-gap patch is now 0019.

**Item 2, how it went** (patch 0019, 2026-12-21)
- **Stored as planned:** a gap is `data-indent` on the nested list, the levels it skips from the item it's in. Web, iOS and Android write the same HTML for it (`<li>item 3<ul data-indent="1" data-type="dash">`, checked from each one's saved HTML). The C normalizer already kept the attribute.
- **What moves now:** indent and outdent move only the selected lines; Enter on an empty line, Backspace and Delete leave sub-items put (`liftBranch` is gone on web; on iOS and Android the integrity pass used to pull a gapped line up, and indent dragged sub-items along). Moving a line up or down still carries its sub-items, gap and all.
- **Checked:**
  - `tests/listLines.test.ts`: the gap cases, plus the random test now builds lists with gaps and requires sub-items to stay exactly put (3,000 rounds).
  - Web: Shift-Tab on a parent leaves its sub-items two levels under it (40 px where one level is 20); Tab closes the gap.
  - iPhone simulator: swipes made the same gap; it survived a relaunch and typing in the gapped line.
  - Android emulator: it read the iPhone's gap, closed and re-made it with swipes, and the iPhone picked up the result.
- **Not checked:** the iPad, at the stage's final test.

**Item 3, how it went** (patch 0020, 2026-12-21)
- **Found by measuring on the iPhone simulator:** swipes already worked from the space before a marker. Two things didn't:
  - A swipe that started right of a wrapped item's first line did nothing (web had the same bug).
  - A tap in the note's outer 24-point margin did nothing, because that margin is the editor's padding and the text view never saw the touch.
- **A race, found while testing:** the note pane's own back swipe (`NoteEditorPane`) claimed swipes starting within 32 points of the edge, and swipe-to-indent claimed them from 24. So a swipe between the two indented a line one time and left the note the next. The back swipe now uses the same 24 (`EDGE_RESERVED`).
- **Fixed:** iOS taps and swipes in the margin, the wrapped-line check on iOS and web, and the edge measured from the screen rather than the editor. Android already handled both.
- **Checked:**
  - iPhone simulator:
    - Margin taps at about 17 points (left) and in the right margin put the caret at the start and the end of the line beside them.
    - Swipes right of a wrapped first line, from 27 points, and from the right margin, all indented or outdented the right line.
    - Three swipes in a row from 27 points: one indent, no back navigation.
    - A swipe from 11 points still went back to the list.
  - Android emulator:
    - A swipe from 36 dp indented; one starting right of a wrapped first line outdented.
    - A margin tap at 15 dp put the caret at the line's start.
  - Web: a click left of a bullet or circle puts the caret at the line's start (already did). The new wrapped-line check was confirmed against the live editor's layout at phone width.
- **Android's own back gesture** covers 30 dp from each edge on the emulator, wider than our 24, so on Android a swipe starting in that strip goes back. That's the system's rule, and the app can't claim it.
- **Not checked:**
  - A checkbox tap after this change: its code is untouched, and the new margin tap only takes touches outside the text view.
  - The final small iOS change (letting React Native still see a margin tap) was built but not run.
  - Swiping beside the note on the iPad (the reason the edge is now measured from the screen), at the stage's final test.

**Item 4, how it went** (patch 0021, 2026-12-21)
- **The rule** lives in `lib/notes/headingSpacing.ts`, with tests: a Return at the end of a heading leaves an empty line and then the cursor when each of the two headings before it is followed by an empty line.
- **Web** does it inside the editor (patch 0021, an Enter shortcut in `EnrichedHeading.ts`), as one step.
- **iOS and Android** have no command to insert text, so `RichEditor` sees the Return (the key event arrives before the text change), reads the note's HTML, and writes back the spaced version, as Undo already does.
- **Found while testing:**
  - iOS doesn't write a note's last line when it is empty, and reads a final `<br>` as that line. So at the end of a note the rule writes two `<br>`s, not one.
  - Android drops every empty line at the end of a note whenever its content is set. So on Android the rule only runs when the note doesn't end in an empty line, which means in the middle of a note, not at the end (Adam's call, below).
  - The first iOS run doubled the test note. That was the stale-merge bug fixed on `i4-fix-stale-ancestor` (merged first); the rule had only started the save.
- **Checked:**
  - Web: the Return under "Three" gave the empty line and the cursor below it; one Cmd+Z restored the note.
  - iPhone simulator, after the merge and a fresh launch:
    - Under a heading with only one spaced heading above: a plain Return.
    - Under "Two" with two spaced headings above: the empty line, then the cursor ("b" landed below the empty line). The note stayed single 8 seconds later.
    - One Undo straight after took the note back to just "Two".
  - Android emulator:
    - At the end of the note: a plain Return, kept.
    - In the middle (a line "C" below "Two"): the empty line, then the cursor, then "C". One Undo took both back.
- **Older, not new:** on iOS, a note ending in empty lines comes back one line short after Undo or reopening, because of the unwritten last line. Not changed here.

**Item 5, how it went** (patch 0022, 2026-12-21)
- **Already there:** all three editors already put formatted HTML and plain text on the clipboard when copying, and read HTML when pasting. The work was in what a paste brought in.
- **Fixed:**
  - **Other apps' fonts, sizes and colours** were stored in the note (Google Docs puts black Arial 11pt on every run). A paste now keeps a span's colours only when they are the app's highlight; all other styling of that kind goes. Loading a note is unchanged, so nothing already stored changes.
  - **Apple's apps** (Notes, Mail, Pages, TextEdit) write HTML with the formatting in a `<style>` block of classes. The cleaner now reads those, so bold, italic, underline and strikethrough survive. Code font doesn't: Apple only marks it with a Courier font, which is dropped like any other font.
  - **iOS read a whole pasted document as its own format** (it was wrapped in `<html>`), skipping the cleaner. Now only the app's own bare HTML skips it.
  - **iOS paste into a Title** made every pasted line a Title, and lists came in indented. Now the first pasted line joins the line you paste into and keeps its style, and the rest keep their own, as on web.
  - **Android:** Cut put plain text on the clipboard (Copy didn't); now both keep formatting. A paste starting with a heading or list into an empty line left that empty line above it; now it replaces it, as on web and iOS.
- **Checked** (test HTML in the shape Google Docs and web pages write, and Apple's own output, captured on the simulator):
  - Web (browser pane, real paste events): headings, bold, italic, highlight, link, bullets, quote, code, strikethrough, underline kept; Google Docs' fonts and red dropped. The same with Apple's format.
  - iPhone simulator: the same two pastes, and a whole note copied and pasted into a new note came back identical.
  - Android emulator: the same paste, plus Cut and paste of a bold word.
  - The C cleaner's paste rule passes the same seven cases as the web one.
- **Not checked yet:** copying from the real apps (Safari, Notes, Mail, Chrome) on a device, at the stage's final test. The keyboard's own clipboard suggestion on Android (Gboard's chip) may paste plain text; that is the keyboard's choice.

**Item 6, how it went** (2026-12-21)
- **Kept on the device:** a new local-only table, `undo_history`, one row per note, in the encrypted database. It never syncs and nothing on the server changed. Phones and the iPad only; web keeps its editor's own history.
- **Small rows:** each step is stored as only what changed from the next one, so 100 steps of a 20 KB note take about 25 KB, not 2 MB. A history that would still pass 400 KB loses its oldest steps.
- **When it's written:** 1.5 seconds after the last change, and at once when the app goes to the background. Opening a note just to read it writes nothing, so reading doesn't push real histories out of the 50.
- **Another device's edit is a step:** it used to wipe the history (`resetTo`). The same words redrawn in another spelling still don't count. A note changed elsewhere while closed gets that version as its newest step on reopening.
- **Cleared** on sign-out, on switching account, and by Reset local data (memory first, then the table goes with the rest of the device's data).
- **The test runner waited for nothing:** it exited before async tests reached their checks, so those (the issue log's too) always passed. It now runs every test in turn and waits. All 709 pass.
- **Checked on the iPhone simulator with the Android emulator, dev stack:** typed two words, force-quit, relaunched: Undo was available and took off one word. Android typed a word into the open note; on the iPhone, Undo went back past it and on past the iPhone's own word, and Redo twice brought Android's word back. Both devices ended on the same text.
- **Not checked:** sign-out clearing the table on a device (it relies on PowerSync clearing local-only tables, its default); the iPad, at the final test.

**Stage 8 final test passed** (Adam, 2026-12-21, on his iPad with test build 0.3.2-6, live stack): typing, lists, heading spacing, paste from Safari, Notes and Mail, undo after closing the app and past another device's edit. "Looks good." Not released yet.

#### 8b. Feel and small fixes (Adam, 2026-12-21)
After Stage 8, before 9. Each gets a short plan, with previews where the look changes.

**Scrolling**
- **Scrolling a note feels sticky.** It needs to follow the finger and keep its momentum after a flick, as Apple Notes does.

**Format bar (phone)**
- **On a list line:** indent and outdent sit right after Aa. Anywhere else, that slot shows the list type you last used.
- **Truly floating:** remove the background the bar sits on, so it floats over the text.
- **The right-most expand button** from before: remove it if it's still in the code.

**Top format island (iPad and web, larger screens)**
- After Aa, show what you last used:
  - the heading you last picked (the other headings show only their icon);
  - the list type you last picked;
  - the last format tool you used, besides those already shown and besides indent, outdent and body.
- **Press and hold Highlight** opens the colour picker.

**Search**
- **The search text is too small on a phone,** and can't be read in the dark when the screen is dimmed.
  - Recommendation: 17 pt text (the size of body text), with the typed text in full-contrast colour and the placeholder one step brighter than now. Preview first.

**Keys**
- **Shift+Return** makes a normal new line, the same as Return.
- **Tab with text selected** indents the selected lines; **Shift+Tab** outdents them (the Stage 8 rule: only what is selected moves).

**Smart editing**
- **With text selected,** typing a quote mark, bracket or brace wraps the selection in it: `"`, `'`, `(`, `[`, `{`, and their closing partners.

**Looks**
- **Installed web app icon:** use the app's own icon in the window header, not the browser's icon with its thick border, if the browser allows it. Do this along with the header change.
- **The Minimal theme:**
  - On iPad, the selected note in the list has a deep green background. It should be light, close to (or the same as) the folder highlight.
  - Menu items stay plain, the same in every theme.
- **App icons** (Adam's new set, kept in `dev-docs/icons/`, with `favicon/` for the web): Default, Dark, Clear light and dark, Tinted light and dark, plus "notes smile".
  - **Found:** the icon doesn't change in dark mode, because the app only has one icon. iOS can use the Dark, Clear and Tinted versions.
  - **Found:** the browser tab icon looks rough at the corners in light mode. Replace it with the new favicon set.
- **The version on the splash screen, while in beta** (Adam, 2026-12-21): small and well placed, fading in, in the light or dark colours to match the splash.
  - **Found:** the phone's own splash is a fixed picture, so it can't fade or show the version. The app takes over with an exact copy of the splash, and the version fades in on that copy.
  - **Adam's call:** show the version only while loading takes anyway; never hold the splash longer for it.

**Sync (to plan, not to build yet)**
- **Sync when the app is in the background,** so a device is already up to date when it's opened.
  - iOS only gives apps short background turns at times it chooses, so this can be "often up to date" but not instant. Android can do more.
- **Sync over the local network without a server:** answer whether it's worth it. My early read: it's a lot. It would be a second sync system, with devices finding each other, pairing them securely, and merging without the server. That's weeks of work, and every sync bug would have two places to live. To assess properly before deciding.

**8b, how it went** (2026-12-22, branch `i4-feel-fixes`)
- **Android scrolling:** the text field had no momentum at all. A flick stopped dead on the lift (emulator: 900 px of finger moved the note ~830 px). Patch 0023 adds a fling, and a drag at the top or end of a note no longer lands as a tap that raises the keyboard. Checked on the emulator: a flick now carries on to the end, a tap still places the caret. Adam's phone, test build 0.3.2-7 (live): "scroll good" (2026-12-22). **8b checkpoint passed.**
- **Phone bar:** floats with nothing behind it. On iOS the note scrolls on under it; Android shows text there only at the end of a note, because its text field hides text in the space kept for the bar. The slot after Aa is Outdent and Indent on a list line, otherwise the last list type.
- **iPad/web island:** the last heading, list and tool, stored as `last` in the synced `format_use` setting beside the old counts. Checked on web: picking Subheading, then a numbered list, then Highlight moved each into its slot at once.
- **Hold Highlight** opens the Aa panel on its colours (iPad/web) or the colour row (phone). Checked on web and the iPhone simulator.
- **Search:** 17 pt with the placeholder at 75% (web, measured). **Minimal:** the open note uses the folder highlight.
- **Keys:** Shift+Return makes a new line everywhere (web needed the fix; iOS and Android already did). A quote or bracket typed over a selection wraps it, on all three editors (`tests/wrapPairs.test.ts`; checked on web, the iPhone simulator, and Android with both Gboard and a hardware key). Tab and Shift+Tab with list lines selected nest every one of them: web already did; iOS and Android hardware keyboards typed a tab character, and now nest too.
- **Icons:** iOS light, dark and tinted (tinted is the light icon in greyscale, which iOS tints). New web icon set and a 180 px Apple touch icon. The installed web app's header icon depends on how Chrome draws its window: for Adam to look at after the next web deploy.
- **Splash:** the version fades in on the app's copy of the splash while loading, in the splash's colours. Checked in dark on the iPhone simulator.
- **Sync write-ups:** in `iteration-5-plan.md`, item 7. Background sync: periodic background work first; it needs the database key readable while the phone is locked (a security change, Adam's call). Local-network sync: not worth building; a self-hosted server at home already gives it.

#### 9. Finding and moving around
1. **Find in a note, as Apple Notes does it** (Adam, with a screenshot). Cmd+F puts the cursor in the field. Enter goes to the next match. The arrows point left and right, in one capsule with a line between them. Then "Done", then "Replace" as a checkbox. The count and a clear button sit inside the field.
2. **The main search box grows to the left when focused** (Adam: "about 100%, recommend"). Recommendation: double its width over 200 ms, and give way to the formatting icons rather than cover them. It shrinks back when left empty.
3. **Double tap a note in the list to open it maximised** (Adam), on iPad and web. On a phone a note already fills the screen. A single tap must not become slower while waiting for a second one.
4. **A quiet sync indicator, and pull down to sync** (from the sync stage, as they are things you see).
5. **Checks carried from Stage 6:** Reduce Motion; numbers, deeper levels and light mode on Android; the installed web app's title bar on Adam's Mac.

**9, how it went** (2026-12-22, branch `i4-finding`)
- **Find bar (iPad, web):** Apple's Mac layout: field with the count and clear inside, ‹ › in one capsule, Done, Replace as a checkbox. Cmd+F puts the cursor in it; Return and Shift+Return step; the note starts below the bar. Checked on web and the iPad simulator.
- **Find paints its match** instead of selecting it, so the cursor stays in Find and a second Return never types into the note: dark words on solid yellow, on web (0024), iOS (0025) and Android (0026). Checked: web; iPhone simulator (dark); iPad simulator, light and dark ("2 of 24", "3 of 24", Done clears); Android emulator ("2 of 20", Done clears).
- **Phone find bar:** one solid card like the format bar, Done at the end of the find row, flat ‹ ›, a second row only for replace. Checked on the Android emulator and the iPhone simulator.
- **Web search grows left** to double width on focus, taking formatting room (never Aa, never below one icon). Checked at 913 px: 200 → 249 with two icons stepping aside; maximised: 400 with all icons; stays wide with a query, shrinks on Escape. The 200 ms animation itself can't be watched in the automated browser.
- **Double tap to maximise (iPad, web):** checked with a mouse double-click on web. The simulator tool can't send two taps inside 300 ms, so the iPad gesture is for Adam to try.
- **Pull-down saying (phone):** checked on the iPhone simulator, centred, source on a second line.
- **Not checked, carried to the 0.3.3 release test** (the next pass on real devices, where these need a device anyway): Reduce Motion; numbers, deeper levels and light mode on Android; the installed web app's title bar on Adam's Mac (needs a web deploy); the Android saying pill.
- **Slip during testing:** on the emulator, two mis-aimed taps edited the dev note "Typing test long" (typed text, then one Replace). Both were undone in the app and the text checked restored.

**Device checks on Adam's phone** (0.3.3, Galaxy S21, Android 15, 2026-12-22)
- **Pass:** numbered lists, four levels, getting back out, leaving a list; light mode in the list, note and format panel; the pull-down saying in light and dark; no blank rows after hard drags; Reduce Motion (keyboard and bar 11 frames to 1, format panel 6 to 3).
- **Found, and fixed on `i4-phone-fixes` (2026-12-23, merged).** Each was seen on the Android emulator before and after, except where noted. **Adam confirmed all five on their phone** (test build 0.3.3-1, 2026-12-23).
  1. **The notes list could stop answering taps.** Repeated on the emulator: flick to the top, then touch again 0.26 s or 0.4 s later. React Native had announced "started gliding" and never "stopped", so the list treated every tap as "stop the glide". The pull-down control had taken the second touch. The Android list no longer asks for those two messages (`renderQuietScroll` in `components/NoteListPane.tsx`). With the fix, taps worked in all 12 timed rounds, and a note opened in all 3 full runs. Tapping to stop a glide behaves as before: Android does that itself.
  2. **Long list numbers lost their first digit.** Android cut off drawing at the text's left edge, though the number was drawn in the right place. The editor now draws into the side margin (patch `0027`). Checked to 103, light and dark.
  3. **The black reload arrow** now sits far above the list, out of sight. The sayings still show.
  4. **Uneven hairlines.** Row edges landed on parts of a pixel and neighbours rounded them differently. It needs rows of whole pixels and a list that doesn't start on exactly half a pixel; either alone still failed (`lib/layout/pixels.ts`). Showed at density 420, not at 440. After the fix, evenly spaced at 420, 450, 480 and 540.
  5. **Clock and battery** now change with the theme while Settings is open. A sheet is its own Android window, and React Native only tells the main one, so a small Android module of ours tells them all (`modules/open-windows`). Android 11 and newer; on older ones they catch up when Settings is reopened.
- **The pull-down saying on Android** was a pill over the list. Adam wanted it under the list, then (after trying a version that slid by itself, 0.3.3-2) wanted the finger in control (2026-12-23: "i prefer the user has control over the pull, it can snap for a few seconds").
  - The list now follows the finger with iPhone-like resistance. Let go with most of the saying showing and it rests open 4 seconds; earlier, it closes. Pushing up closes it.
  - It is our own drag (`components/PullForSaying.tsx`), because Android's pull control never moves the list. That control is gone from Android, and it was also the cause of item 1.
  - Checked on the emulator: drag, reverse, early release, rest, scrolling, row swipe, long-press menu, the item 1 trigger (4 of 4 taps worked), opening a note while a saying shows. iPhone simulator and web unchanged. **Adam confirmed it on their phone**, with the Google search (0.3.3-3, 2026-12-23).
- **Every saying names a source, or says "unknown author"** (Adam, 2026-12-23). Accepted wording: most of these were written for the app, so "unknown author" is a convention there, not a fact found.
- **Tapping a saying searches Google for its meaning** (Adam, 2026-12-23), in the phone's browser. Only the saying, its source if known, and the word "meaning" are sent; nothing about the user or their notes. iPhone's saying now rests 4 seconds like Android's, to leave time to tap, and goes when the rows are pushed up over it.
- **Seen, not fixed:** on the emulator's debug build, back-to-back machine-speed swipes sometimes open a note (1 in 45 with this change, 1 in 54 before it). And Back, with the long-press menu open, left the app instead of closing the menu.
- **Lines between notes** are even now, but Adam finds them a little too subtle ("dont mind it much"). Left as they are.
- **Still for Adam:** double tap on the iPad, and the installed web app's title bar.

##### How it went (2026-12-20)
Picture: `design/iteration-4/format-reach.jpg`.

- **The cursor on web** was never the wrong shape. The bar's fade reached 24 below the bar, and a note's first line starts at 12, so it drew over the top of the title and its cursor. It now ends at 12, on every device.
- **Checked:** web at 1440, 1280, 1024, 820, 780 and 390, light and dark: the list by mouse and by keys, the cursor returning to the note, the pair changing and surviving a reload, and the touch panel with a faked touch pointer. iPad simulator both ways up: the bar, the pair uploaded, and a change made on the dev server picked up at the next note. The account sheet against the dev database: name saved, deleted by Anonymous, dice, save, the 30-day message, and the sheet reopening ticked. Strikethrough on web, iPad and Android: every editor saves a plain `<s>`.
- **Not checked:** two signed-in devices both showing the bar, since the web test copy is signed out; the iPad in a narrow Split View (the width rule is tested, the window isn't); physical devices.

### Finishing the iteration

#### 10. Better website screenshots (Adam, 2026-12-20)
The pictures on notes.casa "can look better". After 7b, 8 and 9, so they show the finished app.
- **(Adam, 2026-12-21)** A **Beta** pill replaces the apologetic sentence about the app being early.
- **(Adam, 2026-12-21)** In the desktop screenshot, the note needs empty lines between its parts so it looks cleaner.
- **About in the app (Adam, 2026-12-21):** remove the "Made by" line, and add "Beta". Done with this item, so the site and the app say the same thing.

**10, how it went (2026-12-22, `i4-website-pictures`; the site is on `beta-pictures`, waiting for 0.3.3):**
- **Pictures:** `scripts/site-pictures/` takes them all in about a minute, from made-up notes in a throwaway signed-out Chrome. The desktop note has empty lines between its parts, and the list spreads over Today, Yesterday and Previous 7 Days. The phone shows a checklist note with the format bar up. The share image uses the new desktop picture.
- **Site:** the Beta pill sits beside the name, and the "Expect rough edges" sentence is gone.
- **About:** the Beta pill beside the name, no "Made by". `ABOUT.stage` in `lib/about.ts` is the one place to change in the app.
- **To publish, with release 0.3.3:** merge `beta-pictures` into `main` in `open-notes-website` and push. On the server, pull it into `bench-casa`, then migrate and clear the cache for `notes.casa`. Then check that `https://notes.casa/builder_assets/tokens.css` answers 200: locally it failed once, for one of six visits at the same moment just after a cache clear, and that visit saw the page without its colours. If the pictures are older than the release, retake them first.

#### 11. Rename `open-notes` to `notes`
With its own short plan:
- **GitHub:** rename the repo. GitHub forwards the old links, as long as no new repo takes the old name. First check that your account has no other repo called `notes`.
- **This repo:** the README, `CONTRIBUTING.md`, `SECURITY.md`, the issue forms, `docs/self-hosting.md`, the release notes template and the shortcuts module. Old plans stay as they are, because they're history.
- **The website:** its text and its download and source links.
- **Supabase:** the project's name and the sign-in email wording. You do the dashboard steps, or I do them with you there.
- **The server:** the web app's folder is called `open-notes`. Nobody sees it, so it moves only if that's free of risk.
- **What doesn't change:** the app is already called Notes, and its app ID stays, so your installed apps and notes aren't affected.

#### 12. Last: iPhone and iPad renewal, and the Apple guide
   - **The problem:** with a free Apple account, the app stops opening after 7 days. Until this is done, `npm run ios:live` with the iPad plugged in renews it.
   - **The solution: [Sideloadly](https://sideloadly.io)**, the one you picked on 9 December. It's free, runs on Mac and Windows, supports iOS 27, and renews the app by itself over Wi-Fi while the computer is on.
   - **The work:** make an app file (IPA) without your signature, since a signed one carries your name and your devices' IDs. Test on your iPad that renewing keeps your notes and sign-in. Then rewrite the guide's "The catch" section on notes.casa with a link and short steps, and update `docs/building.md`.
   - **Your call in that plan:** whether to attach the IPA to each GitHub release. Then people could install without Xcode.
   - **Worth knowing:** Sideloadly isn't made by Apple and asks for an Apple account password. The guide will say so and suggest a spare account. You'd type yours yourself.
   - The link goes in once I've tested the steps, so the guide never sends people to something unproven.

**Release 0.3.3, how it went (2026-12-22, `20d2381`):**
- **Devices:** installed over 0.3.2 on the phone and the iPad. Adam checked that all the notes are there on both.
- **Web app:** `20261222-20d2381` is live. Previous: `20261220-1b83877`; to go back, point `~/web-apps/open-notes/current` at it.
- **Website:** `beta-pictures` merged and published (`dee5cb7`). Four pages answer 200; the home page was looked at live.
- **GitHub:** released with `notes-0.3.3.apk` (SHA-256 `9dd6fcb7...aec007`, the same file as on the phone). The upload took several tries on a connection that was losing packets, so Adam chose to publish the website first.
- **The iPad signature still ends 26 Dec 14:47.** `-allowProvisioningUpdates` reuses a profile that is still valid, so reinstalling adds no days. Stage 12 needs a new profile.
- **Website Android link:** the live setting still says `dawoodjee/open-notes/releases/latest`. GitHub forwards it; change it in Open Notes Website Settings.
- **Still to check on devices:** Reduce Motion; on Android, numbered lists, deeper levels, light mode and the pull-down saying; the installed web app's title bar; double tap to maximise on the iPad.

### Needs Adam's call
- Nothing open: outdenting was settled 2026-12-21 (Decisions Log, "Indenting moves only what is selected").

### Investigation: a note typed into itself on reopen (2026-12-21, branch `i4-fix-stale-ancestor`)
**Seen:** iPhone 17 Pro sim, dev stack, while testing heading spacing. A note saved as `Spacing test / One / a / Two / x`. Two Backspaces removed the `x` line, then the app was killed. It reopened as `Spacing testSpacing test … Two / One … Two / x`: the newer version spliced into the older one, right after the title's text. The dev server holds the same spliced body (its ciphertext is exactly 147 bytes of plaintext).

**Cause: the editor's save, not the upload, and not the kill.** Only one ancestor reproduces the reopened text byte for byte: the editor's own rendition of the new-note seed, which is exactly what RichEditor's mount report sends. A Fast Refresh landed between the save of `x` and the Backspaces.
1. The layout tracks, per note, the version the editor's text is built on (`known`). RichEditor reports it once when it mounts.
2. A Fast Refresh (here, editing `lib/notes/headingSpacing.ts`, which RichEditor imports) re-runs a mount-only effect. It used the values it had at mount, so it reported the **new-note seed** `<html>\n<h1></h1>\n</html>` again. `known` went back to the seed.
3. The next save, of the two Backspaces, found the row (its own previous save) different from `known` and merged, with the seed as the ancestor. Seed → editor text and seed → row are both "add the whole note after the empty title". They collide, so diff-match-patch inserted one into the other. It reported `merged`, so no issue was logged.

**Fix, in two layers:**
- `resolveEditorWrite` takes `lastWritten`, the text the layout last saved for the note. If the row is still exactly that, no other device has touched it, so the editor's text is written as-is, whatever `known` says. This holds for any way `known` goes stale, not only Fast Refresh.
- RichEditor's mount report now runs once per mount, even if the effect re-runs.

Tests: `tests/editorWrite.test.ts`, "a save is never merged into itself", has the exact bodies. One case pins the splice that the stale `known` produces. The other two show the guard writing plainly, and a real remote edit still merging.

**Second repro, live, no quit (same day, ~19:04):** after a heading Return the editor showed the text after the title twice, with no key pressed. It's the same splice. `known` was stuck at an early version (`<h1></h1>` + a blank line), and the save's merge came back into the editor through the database watch as if it were a remote edit. The same guard catches it (test: "second repro"). Why `known` stuck there isn't pinned yet. RichEditor was being edited with Fast Refresh at the time, and a remount is the likely route.

**Not changed, and worth knowing:** the upload has a similar window. If the app dies after the server accepted a write but before `note_sync_base` is updated, the ancestor stays one version behind. Usually the next upload finds server = local and heals. But if the person typed more meanwhile and the server already has the previous upload, the merge can duplicate text the same way. That didn't happen here. Fixing it means recording the in-flight body before the network write (a local-only column). It changes sync code, so it's Adam's call and is not scheduled.
---

## Checking it
**After every stage:**
- `npm test`, `npx tsc --noEmit` and `npm run lint` pass. New rules get tests: palette match, type scale, pane rules, one overlay at a time.
- **Web** at 1440, 1024 and 390 wide; **iPad simulator** in portrait and landscape; **iPhone simulator**. Light and dark on each. **Android** gets one pass in Stage 4, where native code changes, and one before the release, to save memory (Adam, 2026-12-20).
- Before and after pictures beside Apple Notes, sent to you.

**Measured, not judged by eye:**
- Every top-bar control shares one centre line, within 1px, from the rendered positions.
- The format panel is fully visible and under Aa at every width, including a short window.
- Opening any menu or sheet closes the one before it.
- The checkbox is 75% of the line height and centred, at two text sizes.
- Text contrast is at least 4.5:1 in both themes.

**Regression checks:** a note with nested lists, checkboxes and highlights opens, edits and syncs between two simulators with its formatting unchanged. No stored data changes in Stages 1 to 5.

**Merging:** each stage merges to main once its checks pass. Releases and device installs wait for your go.

---

## Decisions Log

### 2026-12-20: look and feel (Adam)
- **Palette: moss grey**, over "barely tinted" and "olive". Why: neutral greys with a visible hint of the lime, which is how Apple tints its own greys. Accepted: every screen shifts colour at once.
- **Text sizes: Apple Notes on Mac sizes for web (14/13)**, over the recommended 15/14; iPad 16/15, phone 17/16. Accepted: web is denser than most web apps.
- **Web panes behave like the iPad's:** "lets style it similar to the ipad, maximize the editor from the button within". The sidebar button hides folders only. Accepted: the list can't be hidden on its own.
- **Circle checkboxes on every device**, over a squircle: "circle on every device but the checkmark needs to look better, more centered to the bottom, use the background color, and the whole circle should be about 75% of the line height, vertically centered". Accepted: phone and iPad show it only after a new build, and the vendored editor gains a patch (`0011`; Stage 3 took `0010`).
- **The username change is dropped.** Adam struck "Remove Full Name and just have username" from the request.

### 2026-12-20: Stage 2 calls (Claude, within the approved plan)
- ~~A 1024-wide web window floats the Folders pane~~ Undone the same day: with undo and redo gone from the mouse layout, all three columns fit at 1024 again.
- **In the narrowest web bar, Table and Attach drop out.** Neither does anything yet, and something had to give for undo and redo to fit beside an open list.
- **"Empty" in Recently Deleted stays beside the notice on iPad and web,** not in the header: the column is too narrow for both.

### 2026-12-20: after Adam's Stage 2 review (Adam, branch `i4-moss-theme`)
- **Moss is the default accent; Lime is a theme** in Settings > Appearance. Moss keeps the stored name `flat`, so no saved setting changes. An older build that syncs the value `lime` ignores it and stays on its own look. The sign-in button follows the theme too.
  - **Accepted:** Lime's light-mode text stays at 2.7:1, as it was. Its sign-in button in dark is a slightly deeper green than before, so its label reaches 4.5:1. Both themes' selected rows use full-colour text, because grey fell short on the tint.
  - **The sign-in email still has a lime button.** The live copy is in the Supabase dashboard, so it changes in Stage 12 with custom email sending.
- **Delete can't remove the Title style** in an empty note or in front of a title with words. It can when the title line is empty and there is text below. Choosing Body still works. Android waits for the Stage 4 pass.
- **Web picks its layout by width and by finger or mouse.** Under 768px: phone. Wide with a finger (an iPad in Safari): the iPad's bar, with undo and redo. Wide with a mouse: the desktop bar without them.
  - **Accepted:** with a mouse, undo is only Cmd/Ctrl-Z.
- **Aa is regular weight. The count sits beside the pane's name. The resize line shows a small grip on hover.**
- **The floating format bar stays on web under 768px,** where the window is a phone layout.

### 2026-12-20: Stage 3 calls (Claude, within the approved plan)
- **The phone bar no longer reorders itself** around the cursor, matching the recording. Consequence: indent and outdent are a short scroll away on a list line; swiping the line still works.
- **Inline code stays on the phone bar**, at the end, though Apple has no such button. Table, attach and link are left off until they work.
- **The editor gained a native setting** (patch `0010`) to hide the keyboard without losing the selection. Consequence: the phone panel needs a new app build, which Stage 4 needs anyway.
- **One thing open at a time is a small module** (`lib/layout/overlay.ts`), not the React context the plan named: the things that open live in separate layers, and nothing has to redraw when one takes over.
- **A tap outside an open menu or panel only closes it.** It doesn't also press what's underneath, as on a Mac.
- **A dialog opened from inside a sheet still sits on top of it** (new folder in the folder picker, passcode, and the system's own confirm alerts). The plan said a confirmation replaces the sheet's content; that moves to Stage 5, which rebuilds those sheets.
- **Open and close animations** for menus and sheets also move to Stage 5, with the sheets. The phone bar and panel are animated.
- **Dev backend:** `scripts/dev-backend.sh` starts only what the app uses (about 500 MB, was 2.1 GB) and pauses it when idle. OrbStack itself stays on, because other projects use it.
- **Known gap:** in a phone's browser, the panel can't put the browser's keyboard away. The apps are fine. Check on a real phone before the release.

### Stage 5 (2026-12-20)
- **Stage 5 went before Stage 4**, at Adam's request: the busy note list behind Settings and sign-in was "visually overstimulating".
- **Sheets cover a phone and are a card on iPad and web**, over the app's own background colour at 95%. Faded, not blurred: a blur keeps patches of colour and needs a new native library. Solid is one number away (`BACKDROP_OPACITY`). Made solid on 2026-12-20, see "Before the release".
- **Steps, not paragraphs** (Adam: "we have to be concise and lighten cognitive load"). Link a device is three numbered steps on both sides, and the other help texts are cut to a sentence or two. Accepted: less explanation of how the encryption works inside the app. Warnings about losing notes stay.
- **Questions are asked in the page, not in a system pop-up.** React Native's `Alert` does nothing in a browser, so three buttons looked dead on web: leaving key setup, removing an endpoint, and logging out with unsynced changes.
- **Sync & Devices can't be dragged closed**, because it can refuse to close (missing name) and a drag has already hidden it by then. Settings and the folder picker still can.
- **Menus have no open animation.** Stage 3 moved this here; leaving it out is the calmer choice. Sheets fade on web (not with Reduce Motion) and slide on devices.
- **New Folder still opens over the folder picker.** It is a small naming box, not a confirmation, so it stays.
- **The link code carries the logo** (Adam chose A of three): round dots, soft square eyes, and the pencil smile in the middle. The smile covers under 5% of a code that survives losing about 15%. Accepted: a little less tolerance for glare. It stays dark on light in dark mode, because many cameras can't read an inverted code. Scanned from the rendered page with Apple's decoder; a real phone camera is still to be tried.
- **"Type it back" and "Open Mail" both stay** (Adam, 2026-12-20).

### Stage 4 (2026-12-20)
- **Delete at the start of a list item joins the line above in one press**, on every device, as Apple Notes does. Before, the first press only removed the bullet. Consequence: removing just a bullet is now the list button, or Delete on the first item.
- **Enter on an empty sub-item comes out one level** at a time, on every device.
- ~~**Accepted limit:** when an item leaves the list, its sub-items come up one level together; Apple leaves them indented.~~ Replaced the same day: the indent is now stored, see "Before the release".
- **Format buttons use the system font** (Adam: "i also dont like the font on the icons", "Aa is good"), so B, I, U and S are real letters like Aa.
- **Bullets, numbers and checkboxes share one text column** on iPhone and iPad, 28 points in. Bulleted text there moved 8 points right.
- **Note text stops at 720 wide**; the left edge stays put.
- **Seen, not changed:** with an external keyboard attached, the iPhone hides the format bar along with the on-screen keyboard.

### Before the release (2026-12-20, branch `i4-pre-release`)
- **A list can start indented, and the indent is stored** (Adam: "Yes, store the indent"). `<ul data-indent="1">`, 1 to 8, on any kind of list. Before, a bullet could only sit one level under the bullet above it, so a blank line between a parent and its sub-bullets pulled them back to the edge, and a first bullet could not be indented.
  - **Accepted tradeoff:** a device on an older version shows those bullets un-indented, and editing the note there drops the indent for every device. So the phone, the iPad and the web app must be updated together.
  - Markdown export has no way to write it, so an exported list starts at the edge.
- **Sub-bullets move with their parent** when it is indented or outdented, on every device, like Apple Notes.
- **Changing one line's kind changes only that line.** On web, turning off a parent bullet that had sub-bullets used to fail.
- **Checkbox 16 points on a phone, 15 on iPad, 13 on web** (Adam chose A). The circle starts where the parent's text starts, and follows the theme.
- **The sheet backdrop is solid**, so nothing shows behind Settings or sign-in.
- **The signed-out badge is a plain person** in one circle. It was a circled person inside a circle.
- **Sign-in text:** "Sync your notes" / "End-to-end encrypted, only your devices can read them."

### Stage 6 choices (2026-12-20, Adam)
- **When in doubt, copy Apple Notes.**
- **Folder pane: a soft fade,** its own colour in each theme. Apple's own is an almost flat tint that follows the wallpaper.
- **Mixed lists share one marker line and one text line,** with circles level with the start of plain text.
- **Apple's shortcuts, on the iPad too.** Accepted: Shift+Cmd+7, 8 and 9 now mean bullets, dashes and numbers, and the checklist moves to Shift+Cmd+L.
- **Four animations:** notes in the list, folders, the tick, and the panes. All off with Reduce Motion.
- **The hover circle** (Adam asked for a circle, size left open): it fills a lone button, and inside a capsule it stops 2 points short of the top and bottom. Selected is tinted, so the two don't look alike.
- **iPad shortcuts live in a small module of ours** (`modules/app-shortcuts`), not in the vendored editor as planned. iOS asks the app's outermost screen for shortcuts too, so one list covers the editor and the app.
- **Renewal is queued** (Stage 7 then, Stage 11 since the reorder), with Sideloadly, and the guide gets its link once the steps are tested.

### Stage 7 choices (2026-12-20, Adam)
- **Monospace:** a lighter block without an outline, in each theme's own shade.
- **Web text:** 14 on an 18 line.
- **Icons:** redraw the formatting ones, give every icon the same slightly thinner line, and **keep the checklist icon's design**.
- **Buttons:** hover stays a circle. A switched-on button gets the format bar's larger, stronger circle instead of the small one. This replaces your earlier note about lighting up the whole button.
- **Format bar:** the motion as previewed, with a much fainter glow.
- **Last in the iteration:** rename the repo from `open-notes` to `notes` (Stage 13).
- **Themes:** a new **Minimal** theme, with Moss and Lime still selectable. One theme is selected at a time, with a switch for where it applies: **Everywhere, Web or Mobile**. Anywhere it doesn't apply gets the default: **Moss on web, Minimal on the mobile apps**.
- **Accepted with the themes:** a saved Moss counts as "no choice made", so the iPad and phone switch to Minimal on updating. The theme moves to a new setting, `theme.v2`, and a device on an older version keeps its old theme until updated.
- **The switch is labelled "Apply"**, not "Use on" as the plan above says (Adam, after the merge).
- **SF Symbols stay out:** their licence ties them to Apple's platforms, and web and Android would need a second set.

### Stage 7b choices and the new order (2026-12-20, Adam)
- **Top bar:** Aa and your own two most used formatting buttons, the same on iPad and web. Checklist, table and paperclip leave the bar. The checklist is counted out even if it's used most, because it was asked off the bar.
- **Accepted with it:** counts are one synced setting (`formatuse.v1`), so two devices saving at the same moment lose a few. Only counts are stored.
- **Anonymous** gives a random username. It means "no name saved", so nothing changes in the database. The email stays, and a Google sign-in record on the server still holds Google's name.
- **Strikethrough:** a thin grey line and softer grey letters, drawn only, never saved in the note.
- **Web gets a list menu for Aa; touch keeps the panel.**
- **The order now:** 7b, 8, 9, then website screenshots (10), the rename (11), and the renewal setup last (12). Sync hardening and the sign-in and upkeep work moved to iteration 5 (`iteration-5-plan.md`). The stage numbers in older entries are the old ones.
- **What it costs:** the known sync bugs, and the iPad scrolling when the web edits, wait until iteration 5. The iPad needs a manual renewal every 7 days until Stage 12; the next is due by 27 December.

### Stage 7b calls (2026-12-20, Claude, within the approved plan)
- **A newcomer needs five more uses** than the button it replaces, and all counts are halved past 200. It takes the less used one's place, so the other doesn't move.
- **The list also has Indent and Outdent,** which the sketch didn't: the touch panel has them.
- **Choosing a row closes the list; the bottom line (B, I, U, S, highlight) doesn't,** because those are often wanted together.
- **Struck letters are drawn at 68% strength.** Much fainter would be under 4.5:1 on the light themes. On Android the line can't be fainter than the letters.
- **Anonymous keeps an existing username** until the dice is used and saved, because of the 30-day limit.
- **Noticed, not fixed:** the buttons inside the account fields (save, dice) don't show up in the iPad's accessibility tree, so VoiceOver may not reach them. The save button was already like this. Goes with the sign-in and upkeep work in iteration 5.

### Indenting moves only what is selected (2026-12-21, Adam)
- **Indent or outdent moves only the selected lines;** sub-items stay where they are unless they are selected too. Why: Adam's call, over the 2026-12-20 rule "sub-items move with their parent, like Apple Notes" (`editor-moves.md`), which it replaces. Accepted: this differs from Apple Notes, and all three editors (web, iOS, Android) and every route to indent change with it.
- **Outdenting leaves sub-items exactly where they were,** even when that puts them two levels deeper than the line above. Why: Adam chose it over letting them come up just enough to stay attached. Accepted: notes must be able to store that gap, which today only the first line of a list can, so how lists are stored changes on all three editors. A note with such a gap may look wrong in 0.3.2 and older until every device is updated. Several days of Stage 8.
- **Moving a line up or down keeps its sub-items** (Adam: "whatever's more stable when the last two are done"). Claude's call: carrying the sub-items is the stable one, because a moved line never leaves its children under the wrong parent and a move never creates a gap. Checked again once indent and outdent are built.

### Stage 8 choices (2026-12-21, Adam)
- **Undo lasts across launches,** stored on the device only in a local-only table, never synced. Why: phones close apps in the background, so memory-only history was usually gone. Accepted: one new local table; the last 100 steps for the 50 most recently edited notes.
- **Undo can go back past another device's edit, and Redo brings it back** (Adam: "we can undo past their edit if we can redo back their edit"). Accepted: while undone, the other device's edit is gone everywhere, because the undone version syncs like any edit.
- **Typing is measured on the phone mid-stage** (Adam: "the issue is mostly on the phone"), with one test build installed over 0.3.2; the iPad gets the final test at the end.

### Stage 8 calls (2026-12-21, Claude, within the approved plan)
- **A list line only moves when you act on it.** Deleting a line or turning it into plain text leaves its sub-items where they are, as Apple Notes does. Indenting still goes at most one level deeper than the line above, so gaps only come from outdenting or deleting.
- **The back swipe's edge strip is 24 points, not 32** (item 3). It's the same strip swipe-to-indent leaves alone, as the plan says. Before, a swipe starting 24 to 32 points in was claimed by both. Going back from the note now needs a swipe that starts a little closer to the edge.
- **Pasting keeps what the app can show** (bold, italic, underline, strikethrough, highlight, headings, lists, quote, monospace, links) and drops other fonts, sizes and colours.

### Heading spacing goes after the heading (2026-12-21, Adam)
- **Chosen: A.** When you press Return at the end of a heading, and each of the two headings before it is followed by an empty line, the Return leaves an empty line and then the cursor. Nothing is added above a heading.
- **Why:** it matches how a note that spaces its headings is already laid out, and it happens at the moment you finish the heading, so one Undo takes the whole Return back.
- **Accepted:** a heading made some other way (turning an existing line into one, or pasting) gets no automatic line.
- **Android, at the end of a note: no automatic line** (Adam, 2026-12-21: "Skip it on Android"). Android's editor drops every empty line at the end of a note when its content is set, so writing the line back there would delete the Return itself. The rule still works in the middle of a note on Android. Accepted: on Android, writing at the end of a note, the usual place, gets no automatic line. Fixing it means changing how Android loads every note.

**Replaced 2026-12-23** by drawn space: see "Last polish".

### Stage 8b choices (2026-12-21, Adam)
- **Sticky scrolling is the Android phone's.** Fixed and measured there; iOS and web unchanged unless the cause is shared.
- **The iPad/web island after Aa shows what you last used,** not the two you use most (replaces 2026-12-20): one button for the last heading picked, then the last list type, then the last other tool. Stored beside the counts in the synced `format_use` setting. Accepted: an older app version that writes the setting drops the "last used" part, and the island falls back to Heading, Bulleted list, Bold.
- **The phone bar keeps its capsule;** only what's drawn behind and around it goes, so the note shows either side.
- **"notes smile" is not used.**

### Stage 9 choices (2026-12-22, Adam)
- **No sync indicator.** Skipped; nothing about sync shows in the list.
- **Pulling down the list is not a sync.** On phones, pulling far enough shows a short zen or Buddhist saying, one of 100, as an easter egg. Sync still runs on its own; there is no manual way to nudge it.
- **The new find bar (Apple's Mac layout) is iPad and web only.** The phone keeps the iOS bar above the keyboard, gaining only the count and clear button in the field.
- **Find paints its match natively on iPhone and iPad** (Adam, 2026-12-22, option A of three). Showing a match used to select it, which needs the note focused, so a second Return typed a line break over it. Web paints the match with the browser's highlighting (patch 0024); iOS now paints it in the native editor and keeps the cursor in Find. **Cost accepted:** native code in the vendored iOS editor and an iOS rebuild. Android was not named and keeps the old behaviour for now.
- **Android paints too, and the paint is solid everywhere** (Adam, 2026-12-22: "paint the match on Android too, not transparent though"). Solid yellow behind light text is unreadable in dark mode, so every platform redraws the matched words in dark ink on the yellow, as Apple Notes does (patch 0026). **Cost accepted:** native drawing code in the vendored Android editor and the iOS layout manager, and one more patch to carry on upstream updates.
- **The phone find bar is one solid card** (Adam, 2026-12-22). With the format bar's backing gone, words showed through the bare capsules. It now sits on the format bar's opaque `bg-popover` card, grows a second row only for replace, ends its row with Done, and uses flat ‹ › instead of an up/down capsule to save room. This departs from `mobile-find-and-replace-in-note.png` (Done at the left of a second row) on Adam's say.

### Stage 10 choices (2026-12-22, Adam)
- **The phone picture is a note with a checklist,** not the list again. On a phone visit it's the only picture shown.
- **The Beta pill sits beside the name at the top of notes.casa.** The version number leaves the page, so it can't go out of date.
- **The site goes live with release 0.3.3,** so its pictures match what people get. Accepted: notes.casa keeps the old pictures and the "rough edges" sentence until then.

### The new name and words (2026-12-22, Adam; brings most of Stage 11 forward)
- **The name is Notes everywhere people read it:** the app's About, the website, the README, the guides and the issue forms. The source moves to `github.com/dawoodjee/notes`, and Android files are called `notes-X.Y.Z.apk` from 0.3.3. The GitHub repo has to be renamed **before** these branches are merged or published, or the new links lead nowhere.
- **The headline is "A calm place to think in the AI age."** It replaces "Notes that stay yours." (and, for a few hours, "A refined notes experience for the AI age."). In the site's own copy, "minimal" replaces "simple"; "Open source, free forever" replaces the address on the link image.
- **The logo in About and on the link image is the smile alone,** in the splash screen's two inks. The app icon itself doesn't change.
- **Website links lead with `www`.** `www.notes.casa` forwards to `notes.casa`, so the browser still ends up showing the short address.
- **Kept:** the website page's internal address, its Frappe app name (`open_notes_website`) and the server folder. Nobody sees them, and changing them risks the live site.

### The website redesign (2026-12-22, Adam; live on notes.casa as `d0392c5`)
- **Layout:** the smile leads the page. Downloads are white boxes on desktop and one narrow white box on phones, where the headline is smaller and each sentence of the intro has its own line. Brand logos sit beside the titles, not in the buttons.
- **iPhone and iPad: a one-line installer** (`scripts/install-ios.sh`, Adam, 2026-12-22). One pasted line downloads the ready-made app, has Xcode sign it with the person's own Apple Account, and installs it. An hourly check renews it when under 4 days are left. It replaces the build-from-source guide and Adam's own weekly rebuild.
  - **Sideloadly was rejected:** version 0.80 for Mac is unsigned (macOS refuses it) and Intel-only.
  - **The unsigned IPA stays in every release,** only for the installer. Accepted: two more files per release, and a release without them breaks the install line.
  - **New versions are announced, never installed by themselves.** Accepted: some people will stay on old versions. The gain is that a bad release, or a stolen GitHub account, can't spread on its own.
  - **App ID:** `casa.notes.<team id>` for each person, because an app ID belongs to one Apple team. Adam's stays `com.adawoodjee.notes`. It must never change: a new one is a second, empty app.
  - **Accepted:** it needs a Mac with Xcode and iOS 17 or later (the app itself allows 16), and the Mac awake near the device in the last 4 days.
  - **Not proven:** another person's Mac and Apple Account. Ask a friend before sharing the guide widely.
- **The version is on the website:** "Beta 0.3.3" links to the latest GitHub release. **Every release has to update that number** in the website's `open_notes.json`, after the GitHub release is out.
- **"Beta · Open source · Free forever" is one plain line** under the buttons. A green Beta pill competed with the green Open button, so Open is the only solid green there.
- **The story is a signed letter with no section title.** It opens with Adam's line about loud and unclear thoughts.
- **Copy is agreed with Adam line by line.** Don't reword the site without asking.
- **Accepted:** the site mentions connecting AI and external apps before that is built.

### Stage 11 finished (2026-12-22)
- **Supabase project:** already called Notes. Nothing to rename.
- **Sign-in email:** the subject is "Sign in to Notes", with the moss button. It carries no logo, because a picture in an email loads from a server, and many mail apps block it. Checked on the dev stack with a real email: the code and the link both sign in.
- **Live doesn't send it yet.** A hosted project can't use its own template without custom email sending (iteration 5). Paste `supabase/templates/magic_link.html` and the subject into the dashboard then, and check that live's link also lasts an hour, because the email says so.

### The Apple guide (2026-12-22, Adam)
- **Plan approved, then replaced** the same day by the one-line installer (see the Decisions Log).
- **Each GitHub release will carry an unsigned IPA,** once the real app has renewed over Wi-Fi with its notes and sign-in intact. People can then install without Xcode.
- **Accepted:** one more file to build and check per release, and that file only works with the hosted service. Self-hosters still build from source.
- **Still open:** the website wording needs Adam's approval, after the steps are tested.

### Last polish (2026-12-23, Adam; branch `i4-last-polish`)
From previews of ten items (1 new, 2A, 3B, 4B, 5B, 6A, 7B, 8 new, 9 new):
- **Space under headings and lists is drawn, not typed.** 6 points on web, 7 on iPad, 8 on a phone, under every heading and under the last item of a list. It replaces the automatic empty line after headings (2026-12-21), which is removed everywhere. **Why:** typed lines end up in the note, sync, and double up when someone adds their own. **Accepted:** notes that already have empty lines keep them, so those gaps are a little larger than before.
- **It can be turned off** in a new page, Settings > Writing, where Fonts (coming soon) moved too. The choice syncs (`writing.v1`).
- **About closes** back to where you were, not to Settings.
- **The version row is all grey,** with a heavier smile drawn for that size. About keeps the pencil smile and the green pill.
- **The badge keeps its size;** the icons under it are centred in a column as wide as it, so all the words line up.
- **Heading buttons** are a light H with a small number; B is semibold.
- **The installed web app has one bar across the top** in the note's colour, and the folders and list start below it. **Why:** the browser paints a single colour behind both top corners. **Accepted:** the list starts 56 points lower in that window.
- **One set of colours:** one grey for plain buttons, one red, one highlight for menu and list rows.
- **On a phone the count sits beside the folder's name,** as on iPad and web. It's 20 pt and light there (option A): at 13 pt it looked lost beside a 30 pt title.
- **Android's Back closes an open menu** instead of leaving the app.
- **Monospace sits on the note list's grey** (1A), not a yellow-green. **Accepted:** a quieter block, so the palette test now asks for 1.08:1 against the note instead of 1.12:1. The text on it is still well over 4.5:1.
- **The browser tab icon is the smile alone** (3B, redrawn from the app icon's pen shape and thicker for its size): pen grey on light, cream on dark, following the computer's setting. The old tile stays for browsers that can't show an SVG icon. The website has the same icon since 2026-12-23.
- **Checkboxes** (2A): same size, a solid grey ring, a larger and heavier tick.

**Release 0.3.4, how it went (2026-12-23, tag `v0.3.4`, `c420e4b`):**
- **Devices:** installed over the old app on the phone and the iPad, the iPad with the public installer. Adam checked that all the notes are there on both. The iPad's signature lasts until 30 Dec 17:34 and renews by itself.
- **GitHub:** public, with all three files.
- **Web app:** `20261223-f590ae1` is live. Previous: `20261222-20d2381`; to go back, point `~/web-apps/open-notes/current` at it. It is one commit newer than the tag: Chrome was choosing the old tab icon until the `.ico` got `sizes="32x32"`.
- **Website:** "Beta 0.3.4", and the story now shows one paragraph and opens by itself after a slow read (two words a second, counted only while it's on screen). **Accepted:** someone who scrolls past quickly doesn't see the AI and privacy part.
- **Files,** in `~/React/notes-apk`: `notes-0.3.4.apk` (SHA-256 `17b0e3ad...8c7851`), `notes-0.3.4.ipa` (`4749a178...7c3395`), `install-ios.sh`, `release-notes-0.3.4.md`. The web build is made from the same commit.
- **Checked:** each file says 0.3.4 and holds only the live server's address. The Android file installed and opened on a blank emulator, and typing worked. The web build opened at desktop and phone width with no errors. The iPhone file can't run in the simulator, so the iPad is its first real run.

### Know if Notes is working, without watching anyone (2026-12-23, Adam; branch `i4-numbers` in both repos)
Adam asked for the story of marketing and product fit, "strictly no spying on users, max privacy even if authorities force checked". The test for every number: handed over by force, the analytics says nothing about any person.
- **Website: our own counter feeding Builder's charts** (Adam: "A & C now, B later"). Google Analytics and Clarity wait for iteration 5.
- **App: no change and no release.** Counts come from the sync server, as totals. The fuller version is the first item of iteration 5.
- **The report: `/numbers` on notes.casa**, for System Managers only.
- **Privacy page wording approved by Adam** with the plan. The app's own promise did not change.
- **Accepted gaps:** we can't tell whether a visitor returned on another day, follow anyone from visit to sign-up, see people who never sign in, see opens of the web app, or tell a new download from an update or our own test. Adam's own accounts are in the sync totals.
- **What the promise does not cover:** the sync service still holds emails, sign-in records and encrypted notes, and the web server's visit log holds addresses for about two weeks. The privacy page says so.
- **Calls (Claude):** weekly groups under 5 are hidden; "too early to tell" below 30 accounts or 10 older than four weeks; 40% and 20% as the strong and weak lines, which are rules of thumb; GitHub and the sync server are asked every six hours, not daily.
- **Found while building:** Builder's tracking switch loads a browser-fingerprinting script and opens two public addresses that save browser details. Turning the script off does not close the addresses, so `hooks.py` does both. Frappe's error log saves every value in play, so a failed count or fetch logs only its kind.
- **Live 2026-12-23** (website `01ba77f`; `product_totals` and `product-totals` on live Supabase). One real visit and click counted, then removed. First totals: 13 accounts, 1 active that week, 3 with a synced note, 32 downloads ever. Those are nearly all our own.
- **Publishing Python or hook changes needs a restart of the site's processes** (`sudo supervisorctl restart bench-casa-web: bench-casa-workers:`), because gunicorn runs with `--preload`: the old code stays in memory, and could be put back in the cache.

### The order of what's left (2026-12-20, Adam)
- **UI and UX come first:** how a note looks, then how writing feels, then finding and moving around. Sync, renewal and sign-in follow.
- **What this order costs (Claude, pointed out to Adam):** the known sync bugs wait for three stages, and the iPad needs a manual renewal every 7 days until Stage 11.

---

# Backlog (as written before this plan)

## Candidate scope (Adam, 2026-12-09)

### 1. Sync hardening: the most important feature after writing notes
- **Seal the remaining sync bugs.** Start from what's already known:
  - the unexplained Android self-duplication ("f1 f2 f5 f4 f31…", iteration-3 investigation, 2026-12-04);
  - the `app:sync` Issues row, never yet seen on a device;
  - a device returning from a long offline spell. Upload coalescing landed 2026-12-09; check it holds at scale on a real device.
    - **What should happen to its offline edits (Adam, 2026-12-10):** "is it possible to try and merge? how does apple resolve this conflict?" and "same as apple notes".
    - **Apple Notes:** it merges automatically, with no time limit and no conflict copies. Two lines added offline on two devices both survive. Apple doesn't publish how; its "TopoText" patent describes a graph-based merge where combining devices is a union.
    - **Ours already merges** every upload (three-way, on HTML). The gap:
      - when a merge can't be made whole, "this device wins" (2026-12-10), and a device stale for days would be "this device";
      - fuzzy placement can still misplace edits in repetitive text.
    - **The stage plan decides:** whether the stale device should lose those fallbacks, and whether a structural merge (on the document, not the HTML string) or a CRDT is worth it.
- **Sync indicator:** subtle and minimal, like iOS Notes. It sits on the list view, just below the nav bar.
- **Pull down on the list to sync now.**

### 2. Standardise and beautify sign-in, its screens, and the menus
Match the app's overall theme and feel. That covers the sign-in sheet (email link, code fallback, Google), the key screens (save code, unlock, link a device, start over), and the ⋯ / avatar menus.

**Already done in iteration 3 (2026-12-09)**, see the iteration-3 Decisions Log entry "Sign-in polish" and the gallery `dev-docs/design/sign-in-2026-12/README.md`:
- **One shared button component** (`AuthButton`) on the sign-in sheet and every key screen.
- **Sign-in sheet:** "Sign in" title, labelled email field, Open Mail, resend with a countdown, plain-language errors.
- **Account row in the ⋯ / avatar menu:** two lines (badge, then name or email, then "User Devices"), with a red "Sign in" when signed out.
- **The emailed link works on web** (iteration-3 plan, "Web: the email sign-in link…").

**Still open here:**
- The gallery's decisions for Adam:
  - which steps to cut ("Type it back", "Open Mail");
  - white-on-lime contrast (1.9:1);
- Google flow polish;
- the rest of the ⋯ menus;
- the hands-free testing below.

**Requirement (Adam, 2026-12-09): sign-in and linking must be testable without anyone touching a device.** What matters is which screens appear, their layout and look, what success and error screens show, and how many steps and options each flow has. Proposed approach, for the stage plan:
- **Simulate the provider, not the app.** On dev, a Mac-side script mints a session for a test account (Supabase admin API) and delivers the same `notes://` redirect Google or the email link would, into the simulator (`simctl openurl`). Every line of the app's sign-in code runs; only Google's page and the inbox are skipped. Nothing test-only ships in the app. Finish with one real Google run.
- **Scenario runner plus a screen gallery:** each scenario is scripted, each step captured, and the result published as a page per scenario showing screens, step count and options. Scenarios:
  - new account;
  - returning account on the same device;
  - returning account on a new device: unlock with the code, link a device, or start over;
  - Google, new and existing account;
  - spent link;
  - cancel at each step;
  - offline;
  - switching accounts.

  Use the web build in the browser pane for text and layout (readable DOM), and iOS and Android for native link handling and the keychain.
- **Show code entry only where a code can arrive: decided and built (2026-12-09).** Adam chose the per-stack build setting: `EXPO_PUBLIC_EMAIL_CODE`, off in `eas.json`'s live profile. Iteration-3 Decisions Log, "Sign-in polish".

### 3. Polish the floating format bar
**Moved into Stage 3 (2026-12-20):** modelled on Apple Notes for iPhone.

It looks cluttered, and expanding it looks unrefined.

### 4. Undo that keeps its history (Adam, 2026-12-10)
"Undo isn't working to satisfaction. It's usually got no history." Two causes are known from the code:
- **History is in memory only:** `lib/notes/undoStore.ts` holds it until the app closes, as decided 2026-12-04. On a phone, iOS and Android end apps in the background often, so it is usually gone.
- **Every version from another device wipes it:** `resetTo` in `RichEditor.handleChangeHtml`. With two devices syncing, a note's history rarely survives a minute. Seen 2026-12-10: Undo was greyed out on both devices right after the flattened-note incident.

The stage plan decides how long history should last (per note? across launches?) and how undo should treat other devices' edits (step over them, or undo only this device's).

## Pending device tests (Adam, 2026-12-10: "group all the pending tests and do them at once later")
Run together in one session with both devices to hand. **The 0.2.5 checklist** (30 checks in run order, covering the 0.2.4 and 0.2.5 changes too) is at https://claude.ai/artifact/6a41YTgapM6CuiVEJdFXUx. It's private to Adam, and "Copy results" gives text to paste back. The list below is its source:
1. **0.2.3 swipe to indent,** on the phone and iPad:
   - while reading, then while editing;
   - the same note on both at about the same time: formatting must survive, and Issues may show "this device's version was kept".
2. **Google sign-in under the iOS 27 scene lifecycle** on the iPad: sign out, then sign in with Google, with the recovery code or the phone's QR ready. It also checks that the duplicate "Check your email" screen is gone on a live build.
3. **Menu:**
   - "Account & Devices" row and sheet title;
   - Issues empty after normal use;
   - smaller bullets, and — next to • in the format bar.
4. **Swipe edge cases:**
   - iOS: a swipe from the far left edge still goes back, not nest;
   - Android: whether a vertical drag on a short note raising the keyboard also happens on 0.2.1, or is new.
5. **New in 0.2.5** (installed on both, 2026-12-19):
   - phone: solid lime New note, grey badge;
   - iPad: no bar under the list, search from the top bar, the folders button in Recently Deleted;
   - iPad in a narrow Split View: the phone layout, with its search bar.

6. **Web app at web.notes.casa** (in a normal browser, since the in-app one can't run service workers):
   - an edit reaches the phone, and one from the phone reaches the web;
   - it opens offline;
   - passkey unlock.

## Carried in from iteration 3: where each was deferred, and what forces it

| Item | Deferred in | What forces it |
|---|---|---|
| **Expo SDK 58 upgrade**; delete `plugins/withSceneLifecycle.js` | iteration 3 Decisions Log, 2026-12-08 (iOS 27 scene lifecycle) | Any further Expo or React Native update; the plugin's guard throws if the template changes |
| **Custom SMTP** for sign-in email; unlocks the code template on live | Decisions Log, 2026-12-08 (link sign-in) | As soon as possible: the web app was announced 2026-12-19 without it. Turn the Supabase Email provider back on once it works, and the app offers email again by itself |
| **PKCE** for the email link and Google | same entry | Same moment as custom SMTP: tokens in the `notes://` URL |
| **Announce the web app:** drop `noindex`, set the website's Web App URL, merge `notes-casa-subdomains` | iteration 3 Decisions Log, 2026-12-19 (notes.casa is live) | **Done 2026-12-19**, before SMTP and PKCE (iteration 3 Decisions Log) |
| ~~**Double "Check your email" screen**~~ **fixed 2026-12-09** (`app/+native-intent.tsx`), proven on the dev simulator; confirm on the 0.2.1 devices | "Release 0.2 to live" | Checked during the 0.2.1 install (iteration-3 plan, "Release 0.2.1") |
| **Issues noise:** "Couldn't check the note's title line (Component unmounted)" | release rehearsal, 2026-12-08 | Small; anytime |
| **Google sign-in flow polish** (Adam: works, "needs perfecting") | 2026-12-09 | Folds into stage 2 |
| **iPad 7-day re-sign:** Sideloadly (Adam, 2026-12-09), or the paid Apple program for TestFlight | 2026-12-09 | Every 7 days until automated |

## Housekeeping (not features)
- ~~Delete `~/React/notes-apk/backups/live-2026-12-08.sql`~~ **done 2026-12-11** (Adam: "delete"). It held sign-in tokens, and it was the only copy of the to-do note's formatting from before 2026-12-10. Adam chose not to recover that.
- The 0.2.2 GitHub release is left as it is, with no pointer to 0.2.3 (Adam: "no").
- Dev test accounts from 2026-12-09 (`linksim-…`, `scene-…`, `skills-…`); harmless.
