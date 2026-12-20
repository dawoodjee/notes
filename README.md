<div align="center">

<img src="assets/images/icon.png" width="96" alt="open-notes icon">

# open-notes

**Private notes that open instantly and sync across your devices.**<br>
No account needed to start. Only you can read what you write.

### [Download for Android](https://github.com/dawoodjee/open-notes/releases/latest)
Tap the download link on that page, then open the file on your phone. Already have the app? It updates and keeps your notes.

### [Install on iPhone or iPad](https://notes.casa/apple)
A step-by-step guide. You need a Mac for now; the App Store version is on its way.

### [Web](https://web.notes.casa)
Nothing to install.

</div>

**Keep your recovery code safe.** When you turn on sync, you get a twelve-word code. If you lose it and all your signed-in devices, nobody can get your notes back.

The apps sync through the hosted service I run; [notes.casa](https://notes.casa)
has its [privacy](https://notes.casa/privacy) and [terms](https://notes.casa/terms).
Or [run your own backend](docs/self-hosting.md).

---

An open-source, cross-platform notes app that opens as fast as Apple Notes,
syncs quietly in the background, and stores nothing the server can read.

Self-hostable. MIT licensed. Built with React Native and Expo, on Supabase and
PowerSync.

---

## The idea

Apple Notes has the feel — instant, frictionless, always synced — and total
lock-in with no API. Obsidian has the openness and a setup process that defeats
people. This is an attempt at both halves: something you can start writing in
before you have an account, that syncs across your devices, that you can host
yourself, and that other apps can build on when you say so.

**Calm to use.** Writing things down is a way to clear a full head: set the
clutter aside, then come back to the thoughts worth keeping. The app should feel
therapeutic, so it stays quiet and out of the way.

**No login wall.** The app opens straight into a note and works offline. Sync is
something you switch on.

**End-to-end encrypted, by construction.** Note titles, bodies and folder names
are encrypted on the device before they are sent. The database holds `enc:v1:` envelopes; the
key lives in your device's Keychain or Keystore, plus one copy on the server
wrapped under a twelve-word recovery code that only you hold. There is no admin
path and no support path. Self-hosting does not change this — the guarantee
never depended on who runs the server.

The direct cost of that: lose the recovery code **and** every signed-in device
and the notes are gone. Not "until support restores them" — gone. The app says
so in those words rather than softening it.

**Access on your terms, not by default.** Every note has a *Visible to Apps*
toggle. Anything reading note content goes through a broker with per-destination
consent, an expiry, single-use grants scoped to named notes, and an audit log of
every disclosure. Default-deny: a tool that does not ask for plaintext gets
metadata.

---

## Status

Working and used daily on iOS, iPadOS and Android: local-first editing, sync,
email and Google sign-in, end-to-end encryption with cross-device key recovery,
folders, per-note app-access control, export and import as a zip of Markdown,
account deletion with a 30-day grace period, dark mode.

**Web works too**, and is newer than the mobile apps. It is the same app in a
browser: the same editor, the same sync, a local database that is encrypted at
rest, and a lock (passkey or a 6-digit PIN) that wipes the keys from memory. It
installs as an app and is built to open offline. Tables and attachments are not
available in the web editor. Passkey unlock and offline launch have had the
least testing.

Not working: a **desktop app** of its own (undecided — see the
[roadmap](docs/roadmap.md)), **Apple sign-in** (needs credentials), and there is
**no MCP server yet**, only the seam it will plug into.

This is a personal project built in the open. Expect rough edges.

---

## Getting started

**Run the backend** — [docs/self-hosting.md](docs/self-hosting.md). One
`docker compose up`, with enough Docker explanation to follow if you have never
used it.

**Build the app** — [docs/building.md](docs/building.md). iOS/iPadOS, Android
and web, development and distributable builds.

**Where it's going** — [docs/roadmap.md](docs/roadmap.md).

**Contributing** — [CONTRIBUTING.md](CONTRIBUTING.md). How to report a problem,
suggest an idea or open a pull request. All are welcome.

**Found a security problem?** — [SECURITY.md](SECURITY.md). Please report it
privately.

**Why encryption shapes everything else** — [NOTES.md](NOTES.md). Which AI
features fit inside the model and which need an explicit opt-in pipe.

---

## Licence

MIT. See [LICENSE](LICENSE).
