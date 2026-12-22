# Building the app

For iOS/iPadOS and Android, from source. Two paths per platform: a **development
build** you run on your own device while editing code, and a **distributable
build** you install and keep.

You need a backend first — either [self-host one](self-hosting.md) or point at
one you already have. The app cannot be built without `EXPO_PUBLIC_*` values.

---

## Expo Go will not work, and it is not a configuration problem

Expo Go is a pre-built app that loads your JavaScript. It contains a fixed set
of native modules, and this project needs several that are not in it:

- `@op-engineering/op-sqlite`, compiled against **SQLCipher** — the encrypted
  local database
- `expo-secure-store` — the Keychain/Keystore the data key lives in
- `expo-local-authentication` — Face ID / fingerprint / device passcode unlock
- `expo-web-browser` and `expo-auth-session` — the OAuth flow

Native code cannot be added to Expo Go from JavaScript. So every path below
builds a real app. In practice this means one slow first build, then normal fast
reloads.

**`ios/` and `android/` are not in the repository.** They are generated:

```bash
npx expo prebuild
```

That is a required step after cloning, not an optional one. Re-run it with
`--clean` after changing `app.json`.

---

## Prerequisites

**Everyone:** [Node.js](https://nodejs.org) 20 or newer, and Git.

```bash
npm install
```

**iOS/iPadOS** — a Mac. Nothing else builds for Apple platforms.

- Xcode from the Mac App Store, then open it once to accept the licence and let
  it install components.
- CocoaPods: `sudo gem install cocoapods`, or `brew install cocoapods`.
- For a physical device: connect it over USB, trust the Mac, and enable
  Developer Mode (Settings → Privacy & Security → Developer Mode).

**Android** — Mac, Windows or Linux.

- [Android Studio](https://developer.android.com/studio). During setup install
  the SDK, the SDK Platform-Tools, and an emulator image if you want one.
- A **JDK 17**. Android Studio bundles one; if `java -version` shows 1.8 you have
  an old system Java that Gradle will refuse. Point `JAVA_HOME` at the bundled
  JDK rather than replacing your system one.
- Set `ANDROID_HOME`, e.g. on macOS:

  ```bash
  export ANDROID_HOME=$HOME/Library/Android/sdk
  ```

- For a physical device: enable Developer Options and USB debugging, connect,
  and accept the prompt. Check with `adb devices`.

---

## Development builds

Compiles the app, installs it on a simulator/emulator or a connected device, and
attaches the dev server so edits reload.

```bash
npm run ios
```

```bash
npm run android
```

First run takes several minutes — it is compiling SQLCipher and every other
native dependency. After that:

```bash
npm start
```

starts just the dev server against the already-installed app.

### Android cannot reach `127.0.0.1`

This one bites everybody. Inside the emulator, `127.0.0.1` is the *emulator's*
own loopback, not your machine's — so a `.env` pointing at `127.0.0.1:8000`
works on the iOS simulator and silently fails on Android.

The fix is to forward the ports, not to edit `.env`:

```bash
adb reverse tcp:8000 tcp:8000 && adb reverse tcp:8080 tcp:8080
```

Re-run after every emulator restart. On a **physical** Android device use your
machine's LAN IP in `.env` instead, and make sure your firewall allows it.

### SQLCipher is a compile-time switch

`package.json` carries:

```json
"op-sqlite": { "sqlcipher": true }
```

This is read by the native build, not at runtime. Changing it requires a full
rebuild — a Metro reload will not pick it up. Without it the encryption key is
accepted and silently ignored, and every note is stored in the clear. The app
asserts this at startup so the mistake fails loudly rather than quietly.

### If CocoaPods dies with an encoding error

```
Unicode Normalization not appropriate for ASCII-8BIT
```

is not a Ruby bug — it means your shell has no `LANG` set. Fix:

```bash
export LANG=en_US.UTF-8
```

---

## Distributable builds

An app you install and keep, with the JavaScript bundled in, that runs with no
dev server and no computer attached.

### Android

The straightforward one. There is no signing expiry and no paid account.

```bash
npx eas build --platform android --profile preview
```

That builds an APK on Expo's servers and gives you a download link — free tier,
queued. Requires a free Expo account (`npx eas login`).

To build locally instead, add `--local` (needs the full Android toolchain on
your machine), or use Gradle directly after a prebuild:

```bash
cd android && ./gradlew assembleRelease
```

Install with `adb install <path-to-apk>`, or just download it on the phone.

### iOS and iPadOS

**Most people don't need to build it.** [www.notes.casa/apple](https://www.notes.casa/apple)
has one line to paste on a Mac. It downloads the ready-made app, signs it with
your own Apple Account and keeps it renewed. It uses the hosted service.

Build it yourself to change the code, or to
[use your own server](self-hosting.md).

#### What Apple allows

Every app must be signed, and the terms depend on your account.

- **Free.** Any Apple Account, your own devices. A signature lasts 7 days, then
  the app stops opening until it's renewed. Your notes stay on the device.
- **Paid** ([Apple Developer Program](https://developer.apple.com/programs/),
  $99 a year). A signature lasts a year, and you can use TestFlight, the App
  Store and EAS over-the-air updates.

#### Build it

You need Xcode (open it once), Node.js 20 or newer, and CocoaPods
(`brew install cocoapods`).

1. Get the code:

   ```bash
   git clone https://github.com/dawoodjee/notes.git
   cd notes
   npm install
   ```

2. Choose where it syncs. For the hosted service, the same as the web and
   Android apps:

   ```bash
   node -e 'const e=require("./eas.json").build.live.env; for (const k in e) console.log(k+"="+e[k])' > .env
   ```

   For your own server, put its addresses in `.env` instead.

3. Make the Xcode project and open it:

   ```bash
   npx expo prebuild --platform ios
   open ios/Notes.xcworkspace
   ```

4. In Xcode, click **Notes** at the top of the left sidebar, then the **Notes**
   target, then **Signing & Capabilities**. Choose your **Team**, and change the
   **Bundle Identifier** to something only you would use, like
   `com.yourname.notes`. Keep the same one from then on: iOS treats a new one as
   a different app, with no notes in it.

5. Under **Product > Scheme > Edit Scheme**, set **Run** to **Release**. A Debug
   build fetches its code from your Mac each time it opens, so it only works
   beside it.

6. Plug in your device, pick it at the top of the window and press **Run**.

To renew by hand, press Run again.

#### The installer

`install-ios.sh` is attached to each release. Its source is
[scripts/install-ios.sh](../scripts/install-ios.sh).

- **It needs** a Mac with Xcode, and iOS 17 or later.
- **Already built it yourself?** The installer finds your copy and asks whether
  to update it, so your notes stay. That replaces your build with the released
  one, which uses the hosted service. If you run your own server, answer no.
- **More than one device?** Run it once for each. Use the same Mac.
- **It checks every hour** while the Mac is awake, and renews when under 4 days
  are left. The device has to be plugged in, or paired and on the same Wi-Fi.
- **New versions:** the Mac tells you when one is out. Nothing updates by itself.

To see how long is left, or to stop renewing:

```bash
bash ~/Library/Application\ Support/NotesRenewal/install-ios.sh status
```

```bash
bash ~/Library/Application\ Support/NotesRenewal/install-ios.sh remove
```

`npm run ios:live` is the maintainer's shortcut. It always builds against the
hosted service, whatever your `.env` says, and so does the `live` profile for
Android. Don't use either for a self-hosted build.

---

## Web

```bash
npm run web
```

The development server. Web is the same app as iOS and Android, reading the same
`.env`.

```bash
npm run build:web
```

The distributable build: a static site in `dist/`, with the installable-app
(PWA) tags and the offline file list written in after the export. Serve `dist/`
from any static host. Two things to know:

- **It must be served over HTTPS** (or from `localhost`). The encrypted local
  database, the service worker and passkeys all need what browsers call a secure
  context, and fail without one.
- **To serve it under a path** (e.g. `https://example.com/web`), build with
  `WEB_BASE_URL=/web npm run build:web` and serve `dist/` at that path, with
  unknown paths under it falling back to its `index.html`. Every path the app
  uses — its service worker, its database worker, the manifest — moves with it.
- **The backend addresses are baked in at build time.** `EXPO_PUBLIC_*` values
  are read when you build, not when the page loads, so build with the
  environment of the backend the site should talk to. Environment variables set
  in the shell win over `.env`, **but Metro's cache keeps the old values**: when
  switching backends, export with `--clear`
  (`npx expo export --platform web --clear`, then
  `npx tsx scripts/inject-pwa-head.ts`), and check the result with
  `grep -rl <your-project-ref> dist/_expo`. Without `--clear` the build succeeds
  and quietly talks to the previous backend.

The web editor has no tables or attachments. See [roadmap.md](roadmap.md) for
what is left.

---

## Command reference

Everything in `package.json`:

| Command | What it does |
|---|---|
| `npm start` | Dev server only; app must already be installed |
| `npm run ios` | Build, install, and run on iOS simulator or device |
| `npm run android` | Build, install, and run on Android emulator or device |
| `npm run web` | Web dev server |
| `npm run build:web` | Static web build into `dist/`, with PWA tags and offline list |
| `npm test` | Unit tests |
| `npm run lint` | ESLint |
| `npm run ios:live` | Maintainer's shortcut — always builds against the hosted service |

Plus, not in `package.json`:

| Command | What it does |
|---|---|
| `npx expo prebuild --clean` | Regenerate `ios/` and `android/` after an `app.json` change |
| `npx tsc --noEmit` | Type-check |
| `npx expo-doctor` | Check for dependency and config problems |
