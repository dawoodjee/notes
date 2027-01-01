# Android Kotlin PoC Plan (Phase 0)

**Branch:** `android-kotlin-poc` (off `main` at `485f713`)  
**Directory:** `android-native/` (side-by-side package ID `com.adawoodjee.notes.poc`, leaving live Notes untouched)

## Goal

Prove that a pure Kotlin + Jetpack Compose Android app solves long-note lag, shrinks APK/startup footprint, and keeps full E2EE compatibility with existing live Notes data before migrating the full app and backend.

## Approved Decisions Log (2026-12-29)

1. **Model routing (1A):** Orchestrator (Neon) plans/reviews; Gemini Carbon (Medium) implements core engine (`:core`, `:data`, editor bridge/view); Gemini Helium handles scaffolding, theme, Compose screens, and build verification. *Tradeoff:* Lower weekly quota burn than running Carbon for boilerplate.
2. **PoC sync backend (2B):** Direct Supabase REST/GoTrue (`SyncTransport` interface) with zero PowerSync so the PoC can sync immediately with the existing live iPad. *Tradeoff:* ~15% throwaway Supabase client code to be swapped for `FrappeSyncTransport` in Phase 1.
3. **Native editor architecture (3A):** Hybrid Segment Editor — native `AppCompatEditText` (`DynamicLayout`, non-`MetricAffectingSpan` paragraph spans) for contiguous text runs + Compose segment slots reserved for future Link Cards and Images. *Tradeoff:* Slightly more complex than pure `LazyColumn` blocks, but preserves native Gboard/Samsung IME, multi-paragraph selection, and fling scrolling.
4. **Local storage boundary (4):** Store decrypted plaintext + FTS inside Room + SQLCipher locally; encrypt to `enc:v1:` AES-256-GCM strictly at the sync boundary. *Tradeoff:* Relies on SQLCipher + OS Keystore for at-rest protection (which the app already required), eliminating double encryption, JS decrypt cache bloat, and slow in-memory search.
5. **Repo layout & SDK (5):** New branch `android-kotlin-poc` with `android-native/` multi-module Gradle project (`:core`, `:data`, `:app`), `minSdk 24` (covering both Galaxy S21 and older Mobiwire), `compileSdk 36`, `targetSdk 36`.
6. **Optimizations & Midnight Mode (6):** Baseline-ready R8 full mode + resource shrinking + ABI splits (`arm64-v8a`, `armeabi-v7a`, universal), hardware AES-GCM, pure JVM `:core` (KMP-ready without KMP bloat), dirty-column delta sync, and Midnight Mode theme/schedule hooks (dark IME + OLED black nav bar by default; `SYSTEM_ALERT_WINDOW` keyboard veil kept opt-in for Phase 1).
7. **Phase 0 polish refinements (`35416c9`):** Moved **Pin/Unpin** inside the editor `•••` menu (no separate pin button); removed in-note sync/offline notices completely (`TopNoteNoticeSlot.kt` deleted); excluded network/connectivity (`IOException`) errors from `sync_issues` (shows offline status only); kept a **list-only 4B escalation micro-pill**, hidden unless the opt-in `showSyncNotices` setting is ON (default OFF), a specific issue exceeds **3 occurrences** (`>= 4`), or it persists for **>= 24 hours**. Verified at `35416c9`: **71/71 unit tests passing** (`:core` 27, `:data` 25, `:app` 19) and R8-minified `liveRelease` APKs at **`7.6 MB` (`arm64-v8a`)** / **`5.9 MB` (`armeabi-v7a`)** (23 MB universal).

## Modules

- **`:core`** (pure Kotlin JVM, zero Android imports): `enc:v1:` AES-256-GCM envelope, HKDF-SHA256 + BIP39 `words12` / legacy `crockford25` recovery codes, immutable `NoteDocument` + HTML codec, line-by-line "keep both" 3-way merge, dirty-column tracking, mid-flight write-back merger.
- **`:data`** (Android library): Android Keystore vault, Room (v2 with `MIGRATION_1_2`) + SQLCipher + FTS local DB, `NoteListItem` lightweight projection, `SyncTransport` interface, direct `SupabaseAuthClient` + `SupabaseSyncTransport`, `SyncEngine`, `SyncNoticePolicy`, `NoteRepository`.
- **`:app`** (Jetpack Compose): `SpannableHtmlBridge` + `NotesEditText` + `SegmentEditorView`, `HighlightPalette`, Moss/Minimal/Lime/Midnight theme tokens, `NotesIcons` (1.75dp custom vector set), `ChromeButtons`, floating pill & `Aa` `FormatChrome`, Notes List (3A floating bottom search + `SquarePen`, list-only 4B escalation micro-pill), Note Editor (zero in-note notices), Sync & Settings sheet (with About links + dev 5,000-line stress note generator).

## Environments

- **`dev` flavor:** `com.adawoodjee.notes.poc.dev`, reads `../.env` (defaults to `http://127.0.0.1:54321`). Automated tests never hit live Supabase.
- **`live` flavor:** `com.adawoodjee.notes.poc`, reads `../eas.json` (`build.live.env`). Only for explicit device testing against real notes.

## Exit Gate (Before Merging or Starting Phase 1)

- All `:core`, `:data`, and `:app` unit tests green (including cross-engine TypeScript crypto vectors, MockWebServer sync tests, and 5,000-line editor stress test).
- R8-minified `devRelease` and `liveRelease` APKs build cleanly.
- Verified by hand on Galaxy S21 (cold start, APK size, 5,000-line typing smoothness, two-device sync). *Mobiwire testing deferred until after Phase 1 (see below).*

## Phase 0 S21 Device Findings & Phase 1 Inputs (2026-12-29)

Captured from Adam's hands-on testing of `com.adawoodjee.notes.poc` (`35416c9`) on the Galaxy S21 (`SM-G991B`) to address in Phase 1:

1. **Two-step list `•••` menu:** Match the original mobile `NoteListPane.tsx` — tapping `•••` on the list opens a compact popover menu (*Select notes*, *Sync / Account*, *Settings*, etc.) instead of jumping directly into Settings.
2. **Centered highlight pill margins:** Replace Android's default `BackgroundColorSpan` (which paints through `lineSpacingExtra`, making top/bottom padding uneven) with a custom vertically centered highlight painter balanced evenly around glyph ascent/descent.
3. **Proportional, subtle heading spacing:** Scale `BlockSpacingSpan` gently relative to heading level (`h1` > `h2` > `h3`) rather than adding a flat excessive gap on top of line spacing.
4. **Smooth in-note scrolling & thin iOS-style scrollbars:** Match `LazyColumn`'s smooth fling physics inside the note editor (dedicated `OverScroller` / Compose scroll host) and render thin (~3dp) rounded fading overlay scrollbars.

### Deferrals

- **Mobiwire device testing** — **Lands:** post-Phase 1 verification gate before `0.6.0` switch-over (not required to close Phase 0 or begin Phase 1).

## Phase 1 Plan & Decisions (2026-12-29)

Full Android switch-over targeting `0.6.0` (side-by-side `com.adawoodjee.notes.poc` at `0.6.0-dev*` until Stage 1.5 cutover). Astra leads implementation, orchestration and review. Any work assigned to Sol requires Astra supervision and verification.

### Locked Decisions
- **1A — Backend timing:** Keep `SupabaseSyncTransport` for Android `0.6.0` (immediate sync with live iPad/web); Frappe Notes app + `FrappeSyncTransport` lands in **Phase 2**.
- **L1 — Sync issue LED only (no pill):** Single amber `#E5A93B` LED on the top-right avatar rim; hidden when healthy or merely offline, shown only on real escalated issues (`showSyncNotices` ON, `> 3` occurrences, or `>= 24h`).
- **3B — Avatar / Initials button:** User initials circle when signed in (`UserInitials.kt`), `UserRound` circle when signed out; opens the two-step popover menu (`Sync & Devices`/`Sync`, `Select`, `Settings`, `Notes <version> Beta` → standalone `About`).
- **4 — New features scope (`4B + 4C`):** **`0.6.0`** ships pure OG parity + S21 polish (Stages `1.1`, `1.2`, `1.3`, and `1.5` S21/Mobiwire gate & cutover). **`0.6.1`** ships **Midnight Mode only** (full Midnight Mode spec). **Voice to Note (Experimental)** is deferred past `0.6.1` (Phase 2 / `0.6.2+`).
- **5B — API Gate UI:** Deferred to Phase 2 (synced `is_hidden_from_api` column preserved untouched).
- **6A — Enhancements & optimizations bundle approved:** Baseline/Startup Profiles (`androidx.profileinstaller`), foreground realtime + `WorkManager` retry queue, zero-alloc 120Hz drawing, strict APK budget (`< 9 MB` `arm64-v8a`, `< 7 MB` `armeabi-v7a`, `material-icons-extended` removed), and Expo `0.5.x` → `0.6.0` local-only note migration check.

### Stages
1. **Stage 1.1 (`8a4b070`, `0.6.0-dev1`):** Verbatim Lucide SVG icons (`1.75dp`) + `SmileMark`, L1 LED + 3B avatar + two-step popover + concise wording + standalone About + working multi-select & long-press card, centered highlight pills, proportional heading spacing (`h1` 6dp, `h2` 4dp, `h3` 2dp, list-end 4dp), `NestedScrollView` smooth fling + 3dp rounded fading iOS-style scrollbar.
2. **Stage 1.2 (`0.6.0-dev2`, done):** Room v3 (`MIGRATION_2_3`, exported `3.json`) with `folders`, `undo_history`, `user_settings`, `account_deletions`; encrypted folder sync (sorted `depth ASC`, `decryptFailed` protection, hard-deleted folder reconciliation); 30-day trash purge; `FoldersScreen`, `FolderPickerSheet`, `RecentlyDeletedScreen` (`Restore`, `Delete Forever`, `Empty`); multi-select `Move`/`Delete`; docked `FindBar` with zero-focus-steal match highlights & single-step Replace undo; persistent 50-note Undo history; left-edge swipe-back (`24dp`, clear of swipe-to-indent).
3. **Stage 1.3 (`0.6.0-dev3`, `versionCode = 4`, done):**
   - Grouped Settings: `Appearance`, `Writing`, `Security` (Biometric/PIN lock), `Data`, `Advanced` (Issues), plus a standalone `AboutSheet` with the official smile PNG.
   - `AccountSheet` (`Sync & Devices`): magic link / dev auth, profile edit, recovery code setup / unlock / rotation, link-a-device guide, logout with destructive-wipe confirm.
   - `LockScreen` (Biometric/PIN); `AccountSuspendedOverlay` with purged-tombstone safety (local data is wiped only on an explicit `was-purged` 2xx `purged == true`).
   - SAF `.zip` Markdown export/import, Weekly counts diary (local only), `SyncRetryWorker`, `androidx.profileinstaller`, official adaptive launcher icons.
   - Option A `EmptySmileWatermark`: a quiet 112dp smile at 24% opacity on plain `colors.background`, replacing the empty list, folder and Recently Deleted placeholders; intended also for any future tablet no-note-selected editor canvas. Searching with no matches still says "No results".
   - **Verified:** **118/118 unit tests passing** (`:core` 45, `:data` 43, `:app` 30; 0 failed, 0 skipped); `devDebug` and R8-minified `liveRelease` build. APKs: **`8.50 MB` (`arm64-v8a`, 8,495,882 B)**, **`6.73 MB` (`armeabi-v7a`, 6,733,998 B)**, `24.37 MB` universal (24,374,453 B). Room stays at `version = 3`. Hands-on device checks are still open.
4. **Stage 1.4 (`0.6.1` follow-up):** Midnight Mode only (full spec). *Voice to Note (Experimental) deferred past `0.6.1` (Phase 2 / `0.6.2+`).*
5. **Stage 1.5 (`0.6.0` release gate):** Galaxy S21 + Mobiwire gate & `0.6.0` switch-over to `com.adawoodjee.notes`.

### 0.6.1 (code 28) — Android reliability

Back and Trash wait for the latest body write. A failed write keeps the editor open with Retry. Save and Trash check the affected row count. Undo history for notes containing images is stored per text segment and restored only for matching content. Remote structural changes rebuild the segment layout.

179 local tests passed. The new reconnect test uses two Room databases with a shared test account and a simulated transport. Five S21 device tests passed across navigation, swipe, links and paragraph editing. All three APKs verified with the production certificate. Physical Mobiwire testing, a two-phone reconnect exercise and a fresh disposable Expo migration with account recovery remain open.

The [mobile and desktop plan](mobile-to-desktop.md) supersedes the earlier feature order for future releases.

### Stage 1.5 — 0.6.0 (code 27, production cutover)

Switched `android-native` to production package `com.adawoodjee.notes`, label `"Notes"`, deep-link scheme `notes://`, and release signing with the EAS production keystore (`/Users/quan/React/notes-apk/notes-eas-release.jks`, SHA-256 cert `f07d7219...`) via gitignored `keystore.properties` for seamless in-place upgrades over Expo 0.5.x. All 173 unit tests passed. Signed release APKs: `23 MB` universal (`notes-0.6.0.apk`, SHA-256 `3cb93cd99a283011bdac9c79717ee98bdd3551cfb28341a038d503dee1070bc2`), `8.2 MB` `arm64-v8a`, `6.5 MB` `armeabi-v7a`.

### Stage 1.5 — 0.6.0-dev25 (code 26)

Added automatic Midnight scheduling (`MidnightSchedule`, 21:00–06:00 local time) and a quiet moon icon (`NotesIcons.Moon`) in the list and editor headers during late-night hours. Entering Midnight saves the user's previous theme (`previousThemePreset`) and restores it automatically after 6 AM (or immediately when tapping the moon icon off, with per-night dismissal so Auto Midnight doesn't re-enable the same night). Both **Auto Midnight** and **Night header icon** are toggleable in Appearance settings.

All 173 unit tests passed (including `MidnightScheduleTest`).

### Stage 1.5 — 0.6.0-dev24 (code 25)

`SpannableHtmlBridge.refreshBlockSpacingSpans` now triggers a single-paragraph layout reflow (`pulseForceRedraw`) whenever `BlockSpacingSpan` is added, resized, or removed, so changing a heading to body, another heading size, quote, or list updates spacing immediately. Inline monospace (`InlineCodeSpan`) now renders its background via the same centered rounded-rect pill painter as highlights instead of `TextPaint.bgColor`. Removed the `"Live"` badge from the Settings header (retaining `"Dev"` on dev builds only). Tapping the version number in About opens a quiet, minimal changelog view.

All 169 unit tests passed (including `HeadingSpacingAndCodePillTest`).

### Stage 1.5 — 0.6.0-dev23 (code 24)

Added smooth animated transitions when switching to/from Midnight mode (interpolating all `NotesColors` tokens and ramping window screen brightness over 320 ms, with instant fallback when Reduce Motion is enabled). In Appearance settings, the bottom `Apply to` scope controls stay in place and dim smoothly when Midnight is active so the sheet layout never shifts, and the explainer text is condensed to a single line (`Themes sync; Midnight stays on this device.`).

All 166 unit tests passed (including `MidnightTransitionTest`).

### Stage 1.5 — 0.6.0-dev22 (code 23)

Extended horizontal line swipes inside `NotesEditText` so swiping right/left indents/outdents list items (with spacing refresh and subtle haptic tick) and switches block layout on non-bullet lines along `h1` ↔ `h2` ↔ `h3` ↔ `p` ↔ `blockquote` (right = deeper/indented, left = higher/promoted, clamped at both ends; code blocks stay untouched). Horizontal swipes request parent disallow-intercept once committed, ignore touches starting within the 24 dp system/back-swipe edges or while text is actively selected, preserve unfocused reading mode without opening the keyboard, and record undo boundaries.

All 165 unit tests passed (including `NotesEditTextSwipeTest`). `LineSwipeDeviceTest` was added in `androidTestDevDebug` (S21 screen was asleep during the instrumentation run, so hands-on swipe verification on S21 remains open).

### Stage 1.5 — 0.6.0-dev21 (code 22)

Tapping an explicit `<a href="...">` link, a plain-text URL (`http://`, `https://`, `www.`, `mailto:`), or a link card opens a compact `LinkOptionsSheet` with **Open** (validated against safe schemes), **Copy link**, **Edit link** (display text + URL with undo support, also promoting plain-text URLs to explicit links), and **Remove link** (strips the link span while preserving text, with undo support). Tapping a link while unfocused opens the options sheet without popping up the keyboard; tapping empty whitespace to the right of a line ending in a link does not trigger the sheet.

All 163 unit tests passed (including `EditorLinkUtilsTest` and `NotesEditTextLinkTest`), and `LinkTapDeviceTest` passed on the S21 (whitespace guard, reading-mode link tap, edit link + HTML verification, remove link + text preservation).

### Stage 1.5 — 0.6.0-dev20 (code 21)

Reopens the last open note on cold launch when owned by the current session, not trashed, and decryptable; returning to the list clears the remembered note, and deep links or missing/trashed/locked notes fall back to the list. Loading states show a small spinner under the brand smile after a 350 ms delay so fast local reads never flash. New notes request editor focus and show the keyboard immediately; opening Find waits for window focus after the options menu dismisses before focusing the find field and showing the keyboard.

All 157 unit tests passed (including `LoadingSmileTest`), and `EditorNavigationTest` passed on the S21 (new-note focus, Find focus, recreate-to-last-note, back-to-list, trashed/missing fallback). The R8-minified release scroll audit (`ScrollAuditActivity`, 1,500 notes, 2,800 dp over 1.8 s across 3 passes on the S21) measured median frame times of 9.7 / 8.2 / 10.3 ms, 95th percentiles of 12.4 / 12.2 / 12.9 ms, and 0 frames over 32 ms across 624 frames, confirming the Dev19 debug jank was debug-build overhead. `ScrollAuditActivity` is gated behind `-PscreenAudit=true` on the `dev` flavor and excluded from `liveRelease`.

Deferred from Dev20 into separate follow-ups so cursor placement and selection can be tested independently:
- **Dev21:** Tap link to display options (open, copy, edit/remove, and link suggestions).
- **Dev22:** Horizontal swipe gestures to indent/outdent list items and cycle block layout on non-bullet lines.

### Stage 1.5 — 0.6.0-dev19 (code 20)

The Move sheet composes destinations on demand, expands ancestors of the current folder, marks the current destination and keeps New Folder in reach. Folder lists use the same fading scrollbar as notes. Thumb position accounts for padding and row spacing. Swipe movement now updates placement directly, uses a density-aware pin limit and settles even when a gesture finishes within a frame.

All 156 local tests passed, including action geometry after a 45 ms swipe and a 320-folder destination test. ScreenAuditTest renders synthetic notes on an isolated debug activity. The S21 light and dark captures covered the list, folders and editor. A 2,800 dp scroll over 1.8 seconds with 1,500 notes produced a Dev18 median frame duration of 63.5 ms. Two final Dev19 debug runs measured 56.4 and 88.8 ms. These runs do not establish a speedup. Repeat with a release-equivalent build before drawing conclusions about scrolling.

### Stage 1.5 — 0.6.0-dev18 (code 19)

Merged the planned Dev19 editor stability work into Dev18. Prediction and spell-check behavior stays unchanged. Normal composing-word replacements skip list reconstruction. Remote update checks now test whether typing is idle before scanning composing spans. Debounced autosave waits for 400 ms of quiet when the timer fires during typing, with at most two additional seconds per timer. Back and lifecycle flushes remain immediate.

Undo preserves the selected range when the keyboard replaces text. Return at the start of a checked task keeps the checkmark with the original text. Pasting a newline-terminated selection preserves the untouched following paragraph, including headings and task state. Clipboard paste keeps a literal dash-space, while typing the same prefix starts a list.

All 155 unit tests and both S21 ParagraphDeviceTest cases passed. Two S21 debug runs of TypingLatencyTest with frame pacing passed full and cached HTML checks on 5,000 lines. Median commit times were 10.51 and 10.00 ms. Median composing updates were 16.87 and 16.16 ms, with 95th percentiles of 30.68 and 22.16 ms. Composition can still exceed 16 ms. These timings exclude the keyboard app and rendering. Mobiwire was unavailable. Next planned work is the UI and device performance audit.

### Stage 1.5 — 0.6.0-dev17 (code 18)

TypingProfileTest sampled the main thread on a Galaxy S21 (SM-G991B, API 35). During Dev16 keyboard commits, 74 of 179 sampled stacks included Android autofill notification and 54 included getAutofillValue. Those calls can copy a styled prefix of a long note. Counts overlap and the sampler affects timings. Dev17 declares only the note body ineligible for Autofill. Login fields, keyboard suggestions and accessibility remain unchanged. A second change classifies each shifted style once and reuses a dispatcher during that replacement. Genuine changes still reach watchers in priority order.

TypingLatencyTest mounted the native editor in NotesScrollContainer with 5,000 generated lines. Each pass rotates targets at lines 19, 2,499 and 4,999. Each mode has 70 measured calls after two warm-up passes. Times below are median / 95th percentile in milliseconds. Commit sends one character via InputConnection. Compose replaces the growing word via setComposingText. Tests check cached and full exports against expected HTML after every burst.

| S21 debug build | Direct insert | Commit | Compose |
| --- | ---: | ---: | ---: |
| Dev16 | 26.10 / 75.03 | 24.12 / 54.17 | 28.66 / 57.63 |
| Autofill change alone | 8.23 / 60.69 | 8.43 / 49.13 | 18.26 / 30.67 |
| Dev17 | 11.31 / 39.64 | 4.90 / 35.26 | 15.25 / 23.91 |
| Dev17 repeat | 8.32 / 40.65 | 5.06 / 32.81 | 15.22 / 30.52 |
| Dev17 with a frame between keys | 9.95 / 13.37 | 10.42 / 15.52 | 15.46 / 23.35 |

Run the test with the AndroidJUnitRunner class selector, optionally adding `-e pace frame`. Pipe one run of the raw Latency17 log tag into `python3 tools/typing_latency.py` from android-native. Run TypingProfileTest separately for stack sampling. The timing excludes frame waits, actual keyboard app processing, drawing, and disk and sync work. Individual slow calls remain, especially during composition.

The earlier EditorComparisonTest single-editor control measured 182 / 187 / 92 ms per 14 direct insertions at top / middle / end, with all 15 measured exports exact. Export medians were 6.8 / 14.7 / 5.8 ms. Middle export was slower than Dev16 in this run. All 150 unit tests and the S21 ParagraphDeviceTest passed. Verify real keyboard feel on Samsung Keyboard, Gboard and Mobiwire separately.

### Stage 1.5 — 0.6.0-dev16 (code 17)

Dev16 retains a single native selection, input connection and undo stack. Long notes cache encoded HTML in groups of at least ten paragraphs where possible. Boundaries fall outside lists and boxes. Rebuild the changed groups and one following group so a new list can merge with its neighbor. Reassemble full HTML for the existing persistence and sync paths. Very long uninterrupted lists can still require a large rebuild.

Spacing refresh now uses neighboring paragraphs and numbered lists restart from the surrounding list run. Unchanged downstream paragraph styles moving by the edit delta skip redundant display invalidations. Paste creates separate list markers and continued tasks start unchecked. Capture pending typing and selection before a structural edit for undo.

S21 devDebug results using [the mounted Dev15 method](dev15-editor-benchmark.md) with the single editor, two warm-ups and five measured passes. Times in milliseconds for 14 synchronous insertions and separate full HTML export. The 30 measured exports matched their expected canonical documents. These runs preceded the final fix for a heading spanning a cache boundary. The final build passed the dedicated regression and mounted structural test.

| 5,000-line fixture | Top | Middle | End |
| --- | ---: | ---: | ---: |
| Prose edits | 571.7 | 442.1 | 316.5 |
| Prose export | 6.2 | 5.7 | 6.1 |
| Mixed-style paragraph edits | 514.4 | 419.2 | 373.3 |
| Mixed-style export | 6.7 | 6.7 | 5.3 |

Prose open median rose from 1,609 to 1,670 ms in this debug harness, which prepares the cache on the main thread. The app prepares initial single-segment documents on a worker. The runs measure neither keyboard-to-frame latency nor disk or network saves. The timing ranges for typing overlap with Dev15. Long-note typing remains the priority.

All 148 unit tests passed. ParagraphDeviceTest on the S21 verified the native selection range after undo, composing text, checkbox continuation and exit, and history restore after reloading HTML. The phone normalized selection direction before replacement. Physical keyboard app testing with Samsung Keyboard and Gboard, scrolling, sync and Mobiwire checks remain open.

### Stage 1.5 — 0.6.0-dev15 (code 16)

Dev15 keeps the existing native editor. Undo history encoding runs off the main thread, and repeated saves skip unchanged history after a successful write. All 142 unit tests passed. See the [S21 editor comparison](dev15-editor-benchmark.md) for the RecyclerView and Compose Rich Editor experiments, timing ranges, compatibility findings and remaining gates.

### Stage 1.5 — 0.6.0-dev14 (code 15)

Dev14 reuses one HTML matcher per document, builds the span index in bulk, and writes adjacent text with identical formatting as a run. Large edits reuse full-document watcher lookups only for the duration of a replacement. Range-specific listeners still use Android’s normal lookup.

The new LongNoteDeviceTest uses the same 5,000-line fixture as the development Settings screen, entirely in memory. It checks the complete saved HTML after inserting 14 characters at lines 19, 2,499 and 4,999. Run the devDebug Android test on a selected device and filter logcat for LongNoteTest. The test measures synchronous editor work without a keyboard, disk writes or screen rendering.

Single runs on the same Android 17 emulator, dev13 then dev14, in milliseconds

| Operation | dev13 | dev14 |
| --- | ---: | ---: |
| Parse | 4069 | 298 |
| Build spans | 290 | 68 |
| Layout | 337 | 354 |
| Insert 14 characters near top / middle / end | 203 / 93 / 12 | 179 / 42 / 14 |
| Serialize near top / middle / end | 182 / 160 / 134 | 75 / 84 / 47 |

All 141 unit tests passed. The S21 dev13 baseline took 16,575 ms to parse. After reconnecting, the S21 passed the same test with dev14 and parsed the fixture in 1,225 ms. Keep the S21 and Mobiwire keyboard, scrolling, migration and sync checks open.

### Stage 1.5 — 0.6.0-dev13 (code 14)

The S21 confirmed dev12 recognized dash-space but left a final empty list marker invisible. Dev13 draws that marker and offsets the caret without inserting placeholder characters. Verified on the S21 development build with a dashed item, Return, another item, two Returns to exit and reopening the note. A native graphics regression covers all four marker types.

Large notes use platform emoji glyphs and draw a buffered viewport. Profiling the mixed 5,000-line test still showed layout work for each shifted metric span below an edit. The follow-up build skips those redundant notifications for unchanged app-owned styles outside the edited paragraph. Automated coverage checks shifted formatting, selection updates and edits within a styled range. All 140 tests passed.

S21 dev13 isolated debug retest, mixed 5,000-line fixture. Two flings produced 1 janky frame in 207 (95th percentile 11 ms). A 14-character input near line 19 produced 8 janky frames in 17 (95th percentile 150 ms). Nine characters on the last line produced 2 in 15 (95th percentile 23 ms). These are short Android gfxinfo samples, not keystroke latencies. Reopening took roughly 13 seconds including a 1.45-second frame. Both edits and surrounding formatting survived reopening. The last line remained visible above the keyboard.

- [ ] Improve long-note opening and typing near the beginning. Repeat in an isolated optimized build, including emoji, undo, redo and middle-of-document edits. Repeat on Mobiwire.
- [ ] Complete the outstanding migration and offline sync checks before cutover.

### Stage 1.5 — 0.6.0-dev12 (code 13)

Reproduced literal dash-space on S21 dev11. Dev12 converts a leading hyphen and space to a dash marker. Undo restores the literal prefix. Mid-sentence hyphens, longer pasted text, existing lists, quotes and code blocks stay literal. Return on a whitespace-only item behaves like an empty item. Backspace at a marker outdents before removing list formatting. Deleting a line break between populated list items retains the left marker.

All 138 automated tests passed, including nine new list regressions. Verify on the S21 with a software keyboard, especially visibility of the empty marker at the end of a note, and repeat after reopening.

The optimized dev11 debug retest still dropped frames with the 5,000-line mixed fixture. Android reported a 1.75-second frame during opening and a 3.54-second frame around text input. These are individual frame durations, not total load or keyboard latency. Keep long-note performance open.

### Stage 1.5 — 0.6.0-dev11 (code 12)

Installed on the S21 alongside Expo. Bottom navigation A is unchanged. The editor now measures the formatting and Find controls separately from the text viewport. Done dismisses the panel without first requesting the keyboard. Opening the list menu or folders closes revealed swipe actions. The Settings groups use the sheet’s standard spacing.

All 129 tests passed. The new viewport test reproduced the hidden caret before the fix and now verifies both caret visibility and manual scroll preservation. A second test edits a formatted 5,000-line note and compares the full document after undo, redo and reload. These tests do not establish hardware typing latency.

S21 dark-mode checks passed for the toolbar, format panel, Done, closing swipe actions on menu open and Settings spacing. In the isolated debug build the mixed 5,000-line fixture produced a roughly 12-second slow frame during opening and additional long frames while typing. The follow-up build moves large document parsing and initial single-block span construction off the main thread and reuses the undo snapshot for saving. Retest before claiming smooth performance. The emulator service used Java 8 and could not run avdmanager, which requires Java 17.

Remaining device checks

- [ ] On a 5,000-line note, verify smooth typing and scrolling on the S21 and Mobiwire. Keep the caret and last line visible when opening or dismissing the keyboard and formatting panel.
- [ ] Dismiss the menu or sheet and confirm the row stays closed, with no action triggered or change in scroll position.
- [ ] Check light and dark modes, larger text and a simulated sync error for a muted, single-line notice.
- [ ] Test a same-package Expo 0.5.3 upgrade on a disposable install. Verify encrypted local notes, folders, trash, lock, repeat launch, search, sign-in and recovery.
- [ ] Measure Mobiwire cold launch and verify offline edits, reconnect and last-edit timestamps across both phones before production cutover.

### Stage 1.5 — 0.6.0-dev10 (code 11)

Dev9 testing on the S21 confirmed folder switching and swipe alignment. Text scrolled behind the editor controls and gesture bar. The list showed a spinner for roughly 1.4 seconds on a recorded cold start.

Dev10 keeps the smile visible through local loading and adds a small spinner after 1.8 seconds. This changes the loading presentation only. The editor reserves space for the top controls and navigation bar, with Done on the far right. List and folder groups use 14 dp corners, menus use 16 dp corners, and the About row uses the smile PNG. Settings groups and sync messages have been revised. Option A was selected. Keep the existing bottom search field and separate circular compose button.

- [x] S21 dark cold launch showed the centered smile directly followed by the populated list. No flash or separate loading screen observed.
- S21 dark mode at current text size confirmed the Settings groups and muted single-line “Synced” and “No sync issues” states. No live errors were present. Done dismissed the keyboard.
- [ ] Scroll a long note with the keyboard open and closed. Check the first and last lines, Done, undo, redo, share and menu.
- [ ] Review About, Settings and sync notices with larger system text.

### Stage 1.5 — S21 feedback checkpoint (0.6.0-dev9, code 10)

Installed in place on the Galaxy S21 on 2026-12-30. Package version verified. Await hands-on feedback before changing the next build.

- [ ] Cold launch in light and dark modes. Check smile size, centering and any flash before the list appears.
- [ ] Switch rapidly between populated and empty folders. Check that the title and rows agree immediately and stay correct after returning from the editor.
- [ ] Swipe short and multiline rows, cancel midway, then swipe another row. Check action alignment and that only one row stays open.
- [ ] Compare title and menu positions across folders, list and editor. Scroll a long note and toggle the keyboard. Check the status bar stays clear and formatting survives reopening.

For each issue, record the starting screen, action, expected and actual result, and whether it repeats. Reproduce feedback first, then run the outstanding migration, performance and sync checks below before cutover.

### Stage 1.5 candidate — 0.6.0-dev4 (versionCode 5), 2026-12-30

- Polished list spacing, folder metadata, selection title, swipe tracking, search controls and keyboard insets. Browse and search preserve separate scroll positions through editor navigation. Bulk deletion freezes the target IDs when confirmation opens. Restored 24-hour times, weekday labels, month headings this year and year headings for older notes.
- Expo upgrade runs before the main UI in the same app sandbox. It reads the SDK 54 SecureStore entries and opens the PowerSync SQLCipher database read-only. Unowned folders and notes import together into Room with their original IDs and metadata. The source stays in place. Unreadable rows, conflicting IDs, unresolved note/folder queue entries and pre-v2 databases pause the upgrade. Account-owned data still requires sign-in and recovery. The side-by-side APK cannot open the production sandbox.
- Passed 124 unit tests (45 core, 47 data, 32 app), including four Room import tests and two calendar tests. The 5,000-line JVM benchmark recorded 132.37 ms to build spans and 22.78 ms to convert back. Built devDebug, devRelease and liveRelease. Live arm64 was 8,512,266 bytes and armv7 was 6,750,382 bytes.
- Installed over Notes PoC on the Galaxy S21 SM-G991B. Verified version 5 and one 246 ms cold activity launch. Expo 0.5.3 remained separate.
- **Release gate open.** Before production signing and package switch, exercise an actual same-package Expo 0.5.x upgrade on a disposable install with local-only notes, encrypted folders, trash and app lock. Confirm repeat launch, search, login and recovery, and check pending-account handling. Verify list and 5,000-line editor behavior on S21 and Mobiwire, Mobiwire cold start and two-device offline/reconnect sync. No production migration or release is implied by fixture tests.
