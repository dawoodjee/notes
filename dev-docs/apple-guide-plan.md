# Stage 12, part 2: the Apple guide (plan, 2026-12-22)

**Status: approved by Adam on 2026-12-22. Nothing here is built or tested yet.**
Work branch: `i4-apple-guide`, off main, started only after the iPad renewal
(part 1) is done and recorded. When this closes, move the outcome into
`iteration-4-build-plan.md` and delete this file.

## Goal
The app on Adam's iPad renews itself, and notes.casa/apple tells other people how
to get the same, using only steps we have run.

## Three ideas to know first
- **An IPA is a zip.** It holds one folder, `Payload/`, with the app inside.
- **Signing is separate from building.** Xcode normally does both. We build with
  signing switched off, and Sideloadly signs with the user's own Apple account.
  A signed file would carry Adam's name and his devices' IDs.
- **iOS knows an app by its team and its app ID together.** Same pair: the new
  copy replaces the old one and keeps its data. A different app ID: a second,
  empty app. Same app ID but another team: iOS should refuse the update.
  This matters more for Notes than for most apps: the encryption keys live in
  the Keychain, which is tied to that pair too (`lib/crypto/vault.ts`,
  `lib/crypto/deviceKeyStore.ts`).

## Findings (2026-12-22): Sideloadly is in doubt
- **Part 1 is done.** The iPad has a new profile, ending 29 Dec 21:36, installed over the old app. Setting the old profile aside made Xcode fetch a new one, with no sign-in. Adam still has to confirm that the notes and sign-in are there.
- **Step 1 passed:** `scripts/ios-ipa.sh` makes a 19 MB unsigned IPA with no team, device, name or email in it. Build paths (`/Users/quan/...`) remain.
- **Sideloadly 0.80 for Mac, downloaded but never opened:**
  - Nobody has signed it: not the disk image, the app or its background helper. macOS rejects it.
  - It is Intel-only, so an Apple silicon Mac needs Rosetta. It wasn't found on Adam's.
  - Text inside it says app ID changing ("mangling") can only be turned off with a paid account. If so, a free account gets a second, empty app, not an update. Not proven by running it.

## Changed (2026-12-22, Adam): renew with Xcode, not Sideloadly
- **Decision:** this Mac renews the iPad itself, with `scripts/ios-renew.sh`. Steps 2 to 4 below, which use Sideloadly, are dropped.
- **How:** it keeps a copy of the installed app, builds an empty helper app with the same ID so Xcode fetches a new 7-day profile, re-signs the copy and installs it over the top. An hourly background check does this when under 4 days are left.
- **Tested on the iPad, on the cable:** by hand (17 seconds) and from the background job. Same code, same entitlements. It refuses when the device is out of reach, or when the saved copy isn't the installed version.
- **Tested over Wi-Fi:** cable out, iPad locked, 47 seconds.
- **Not confirmed yet:** Adam opening the app afterwards to see the notes and sign-in.
- **Accepted:** the Mac has to be awake near the iPad at some point in the last 4 days. It warns on the Mac when under 2 days are left.
- **Open for Adam:** whether releases still carry the IPA. Without a tool we'd recommend for signing it, visitors have little use for it.

## Decisions
1. **Attach the IPA to each GitHub release? Yes, once step 4 passes** (Adam, 2026-12-22).
   - Yes: people need no Xcode, and Windows may work too. Cost: one more file to
     build and check per release, and it always uses the hosted service.
   - No: everyone still builds from source on a Mac, then makes their own IPA.
     The guide gets longer.
2. **Website wording: still Adam's to approve.** Draft below; nothing changes on the site before approval.

## What needs Adam's hands
- Before starting: the iPad plugged in and unlocked, and the recovery code to hand.
- Step 2: install Sideloadly (third-party software), and type the Apple password
  and the two-factor code. Use the account that signs the app today, because a
  spare one is a different team.
- Steps 2 to 4: confirm what the iPad shows.
- Step 5: approve the website wording. Step 6: agree to the merge.

## Steps
1. **Make the unsigned IPA.** New `scripts/ios-ipa.sh`: the same live settings and
   stale-`ios/` check as `ios-live.sh`, then `xcodebuild` for
   `generic/platform=iOS` with `CODE_SIGNING_ALLOWED=NO`, in its own build folder,
   zipped as `notes-0.3.3.ipa`.
   *Pass:* no `embedded.mobileprovision` or signature inside; no team ID, device
   ID, Adam's name or email; note any `/Users/...` build paths; the live
   addresses are present; version is 0.3.3.
2. **Rehearse on a throwaway copy, not on the real notes.** Build a copy with the
   app ID `com.adawoodjee.notes.rehearsal`. Install it from Xcode, sign in with a
   test account and write a note. Then install the same copy over it with
   Sideloadly, with that app ID entered by hand.
   *Pass:* still one rehearsal app, its note is there, it is still signed in, and
   notes still open without the recovery code.
   *Fail:* stop. The real app stays on `npm run ios:live`.
   A free account allows 3 installed apps and 10 new app IDs in 7 days. This
   uses one of each, so count what is already on the iPad first.
3. **Do the same to the real app.** First check that Sync & Devices shows
   everything synced and that Adam has the recovery code. Never uninstall.
   *Pass:* the same three checks, and the expiry date is written down.
4. **Prove the automatic part.** Turn on automatic refresh, unplug the iPad, and
   leave it on the same Wi-Fi as the Mac.
   *Pass:* the expiry date moves later without a cable, and notes and sign-in
   survive. A successful install alone does not prove this. It may need several
   days, because a refresh may only happen near the expiry date.
   Also record what happens when the Mac is asleep.
5. **Write it up.** Update `docs/building.md`, then "The catch" on the site after
   Adam approves the words. Also add the IPA to
   `release-notes-template.md` and test the download from a real release.
6. **Close.** Remove the rehearsal app and its test account. Record results and
   decisions in the iteration 4 plan. Merge when Adam agrees.

## Draft for "The catch" (not approved, not tested)
> With a free Apple Account, the app stops opening after **7 days**. Your notes
> stay on the device, as long as you don't delete the app.
>
> **Renew it by hand:** plug in and press Run again in Xcode.
>
> **Renew it automatically:** Sideloadly is a free app for Mac and Windows that
> renews Notes over Wi-Fi while your computer is on. *(tested steps go here)*
>
> Already installed Notes with Xcode? Use the same Apple Account and the same
> Bundle Identifier, or you'll get a second, empty app.
>
> Sideloadly isn't made by Apple, and it asks for your Apple Account password. If
> you're starting fresh, you may prefer a spare account.
>
> A paid Apple Developer membership ($99 a year) stretches the 7 days to a year.

The main plan says to suggest a spare account. That is only safe for a first
install, so this wording limits it to that.

## Not known yet
- **iPadOS 27:** search results conflict. Sideloadly's X account says it works;
  a third-party article from October says it is unconfirmed. Check the iPad's
  version against sideloadly.io before installing.
- **App ID:** Sideloadly may change it on free accounts. Its FAQ, seen only as a
  search summary, says an update needs the same Apple account and app ID.
  Find the exact setting in step 2.
- **Refresh:** how early it renews, and whether iPad and Mac need a one-time
  Wi-Fi setup by cable. Step 4 answers both.
- **Windows:** not tested by this plan. The guide must not promise it until
  someone has run it.
