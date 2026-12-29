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
6. **Optimizations & Midnight Mode (6):** Baseline-ready R8 full mode + resource shrinking + ABI splits (`arm64-v8a`, `armeabi-v7a`, universal), hardware AES-GCM, pure JVM `:core` (KMP-ready without KMP bloat), dirty-column delta sync, Top Note Notification Slot, and Midnight Mode theme/schedule hooks (dark IME + OLED black nav bar by default; `SYSTEM_ALERT_WINDOW` keyboard veil kept opt-in for Phase 1).

## Modules

- **`:core`** (pure Kotlin JVM, zero Android imports): `enc:v1:` AES-256-GCM envelope, HKDF-SHA256 + BIP39 `words12` / legacy `crockford25` recovery codes, immutable `NoteDocument` + HTML codec, line-by-line "keep both" 3-way merge, dirty-column tracking, mid-flight write-back merger.
- **`:data`** (Android library): Android Keystore vault, Room + SQLCipher + FTS local DB, `NoteListItem` lightweight projection, `SyncTransport` interface, direct `SupabaseAuthClient` + `SupabaseSyncTransport`, `SyncEngine`, `NoteRepository`.
- **`:app`** (Jetpack Compose): `SpannableHtmlBridge` + `NotesEditText` + `SegmentEditorView`, Moss/Minimal/Midnight theme tokens, `TopNoteNoticeSlot`, Notes List, Note Editor, Sync & Settings sheet (with About links + dev 5,000-line stress note generator).

## Environments

- **`dev` flavor:** `com.adawoodjee.notes.poc.dev`, reads `../.env` (defaults to `http://127.0.0.1:54321`). Automated tests never hit live Supabase.
- **`live` flavor:** `com.adawoodjee.notes.poc`, reads `../eas.json` (`build.live.env`). Only for explicit device testing against real notes.

## Exit Gate (Before Merging or Starting Phase 1)

- All `:core`, `:data`, and `:app` unit tests green (including cross-engine TypeScript crypto vectors, MockWebServer sync tests, and 5,000-line editor stress test).
- R8-minified `devRelease` and `liveRelease` APKs build cleanly.
- Verified by hand on Galaxy S21 and Mobiwire (cold start, APK size, 5,000-line typing smoothness, two-device sync).
