# Release notes template

Every GitHub release starts with the same plain-language top section: what the
app is, and one obvious way in for each device. The technical part comes after
the line. Someone who has never used GitHub should be able to stop reading at
the line and have the app.

To use it: copy everything below the marker, replace each `X.Y.Z`, and fill in
the two `<…>` parts. Before publishing:

- Open all three links. The iPhone and iPad link must point at the best current
  way to install; when the App Store listing is live, it replaces the guide.
- Keep commands, hashes and file formats out of the top section.
- Name the APK `notes-X.Y.Z.apk`, or the download link breaks.
- Run `scripts/ios-ipa.sh` and attach both files it makes, `notes-X.Y.Z.ipa` and
  `install-ios.sh`, always as a pair. **Every release needs them, even one with no
  iPhone changes:** the install line on notes.casa/apple reads the latest release.
- Publish the release only once all the files are attached. Macs start telling
  people about it within a day.

After publishing, update "Beta X.Y.Z" on the notes.casa home page (`open_notes.json`
in the `open-notes-website` repo).

<!-- copy from here -->
<div align="center">

<img src="https://raw.githubusercontent.com/dawoodjee/notes/main/assets/images/icon.png" width="96" alt="Notes icon">

# Notes

**Private notes that open instantly and sync across your devices.**
No account needed to start. Only you can read what you write.

### [Download for Android](https://github.com/dawoodjee/notes/releases/download/vX.Y.Z/notes-X.Y.Z.apk)
Open the file on your phone to install it. Already have the app? It updates and keeps your notes.

### [Install on iPhone or iPad](https://www.notes.casa/apple)
A step-by-step guide. You need a Mac for now; the App Store version is on its way.

### [Web](https://web.notes.casa)
Nothing to install.

</div>

**Keep your recovery code safe.** When you turn on sync, you get a twelve-word code. If you lose it and all your signed-in devices, nobody can get your notes back.

---

## What's new in X.Y.Z

<one bullet per change, most noticeable first>

## Technical details

- **Android file:** `notes-X.Y.Z.apk`
- **SHA-256:** `<hash of the APK>`
- **Build it or host it yourself:** [building guide](https://github.com/dawoodjee/notes/blob/main/docs/building.md) and [self-hosting guide](https://github.com/dawoodjee/notes/blob/main/docs/self-hosting.md)
- This is a personal project built in the open. Expect rough edges, and export your notes regularly.
