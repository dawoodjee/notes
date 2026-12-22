#!/usr/bin/env bash
#
# Install Notes on an iPhone or iPad with your own Apple Account, and keep it
# working. Guide: https://www.notes.casa/apple
#
#   bash -c "$(curl -fsSL https://github.com/dawoodjee/notes/releases/latest/download/install-ios.sh)"
#
# Run it again to update, or to add another device. Add one of these words after
# the closing quote, as `notes <word>`:
#   status    how long each device has left
#   remove    stop renewing; the app stays on your device
#
# What it does: downloads the ready-made app, has Xcode get a signature for YOUR
# account, signs the app, and installs it. A free signature lasts 7 days, so a
# check every hour renews it when under 4 days are left. It never asks for a
# password and never uses sudo.
#
# For developers: `run [--force]` is the hourly check, and `save <app> <udid>` is
# how ios-live.sh hands over a build it has just installed.
#
# The copy in git has no VERSION. ios-ipa.sh fills in both lines for a release.
VERSION=""
SHA256=""

set -euo pipefail
export PATH="/usr/bin:/bin:/usr/sbin:/sbin"
export LANG=en_US.UTF-8

REPO=https://github.com/dawoodjee/notes
DOWNLOADS="${NOTES_DOWNLOADS:-$REPO/releases/download/v$VERSION}"
HOME_DIR="${NOTES_RENEWAL_DIR:-$HOME/Library/Application Support/NotesRenewal}"
LABEL="${NOTES_RENEWAL_LABEL:-casa.notes.renewal}"
AGENT="$HOME/Library/LaunchAgents/$LABEL.plist"
SAVED="$HOME_DIR/Notes.app"
ORIGINAL_ID=com.adawoodjee.notes # what the released app file is built with
RENEW_UNDER_DAYS=4
WARN_UNDER_DAYS=2
WORK=""
LOCKED=""
EXPLAINED=""

# --- Talking to the person ---------------------------------------------------

say() { echo "$*"; }
log() { echo "$(date '+%Y-%m-%d %H:%M') $*"; }
stop() { EXPLAINED=1; echo >&2; echo "$*" >&2; exit 1; }

# Say what to do, and wait. With nobody there to press Return, stop instead.
ask_again() {
  echo; echo "$1"
  printf "Press Return when that's done. "
  if ! read -r _; then EXPLAINED=1; echo; exit 1; fi
}

# A Mac notification. The same words at most once a day, or an hourly check
# would nag.
notify() {
  local mark; mark="$HOME_DIR/notices/$(echo "$*" | shasum | cut -c1-12)"
  log "NOTICE: $*"
  mkdir -p "$HOME_DIR/notices"
  if [[ -n "$(find "$mark" -mtime -1 2>/dev/null)" ]]; then return 0; fi
  touch "$mark"
  osascript -e 'on run a' -e 'display notification (item 1 of a) with title "Notes"' -e 'end run' -- "$*" >/dev/null 2>&1 || true
}

finish() {
  local code=$?
  if [[ -n "$WORK" ]]; then
    # Profiles still here mean signing never finished: put them back.
    if [[ -d "$WORK/aside" ]]; then restore_profiles; fi
    rm -rf "$WORK"
  fi
  if [[ -n "$LOCKED" ]]; then rmdir "$HOME_DIR/lock" 2>/dev/null || true; fi
  if (( code != 0 )) && [[ -z "$EXPLAINED" ]]; then
    echo "Something went wrong. Details may be in: $HOME_DIR" >&2
    echo "Report it at $REPO/issues" >&2
  fi
}
trap finish EXIT

begin() {
  mkdir -p "$HOME_DIR/devices"
  if [[ -n "$(find "$HOME_DIR/lock" -maxdepth 0 -mmin +30 2>/dev/null)" ]]; then rmdir "$HOME_DIR/lock"; fi
  mkdir "$HOME_DIR/lock" 2>/dev/null || stop "Notes is being renewed right now. Try again in a minute."
  LOCKED=1
  WORK=$(mktemp -d)
}

# --- Small facts -------------------------------------------------------------

info() { /usr/libexec/PlistBuddy -c "Print $2" "$1/Info.plist"; }
when() { date -r "$1" '+%A %d %B, %H:%M'; }
days_until() { echo $(( ($1 - $(date +%s)) / 86400 )); }
newer() { [[ "$1" != "$2" && "$(printf '%s\n%s\n' "$1" "$2" | sort -V | tail -1)" == "$1" ]]; }

# One value from a provisioning profile: Apple's permission slip, which names
# the app, the team, the devices, and the day it ends.
profile() {
  security cms -D -i "$1" 2>/dev/null | python3 -c '
import plistlib, sys, calendar
p = plistlib.loads(sys.stdin.buffer.read())
print({
  "expires": lambda: calendar.timegm(p["ExpirationDate"].timetuple()),
  "appid":   lambda: p["Entitlements"]["application-identifier"],
  "devices": lambda: " ".join(p.get("ProvisionedDevices", [])),
}[sys.argv[1]]())' "$2"
}

# --- Xcode and the Apple Account ----------------------------------------------

# xcode-select may point at the small command line tools, which can't sign, so
# look for the real Xcode and use it for this script only.
find_xcode() {
  local dir
  dir=$(xcode-select -p 2>/dev/null || true)
  if [[ "$dir" != *.app/Contents/Developer || ! -d "$dir" ]]; then
    dir=""
    for app in ${NOTES_XCODE_DIR:-/Applications}/Xcode*.app; do
      if [[ -d "$app/Contents/Developer" ]]; then dir="$app/Contents/Developer"; break; fi
    done
  fi
  [[ -n "$dir" ]] || return 1
  export DEVELOPER_DIR="$dir"
}
xcode_ready() { xcodebuild -checkFirstLaunchStatus >/dev/null 2>&1 && xcrun --sdk iphoneos --show-sdk-path >/dev/null 2>&1; }

# "TEAMID<tab>name" for each team Xcode is signed in to.
teams() {
  defaults export com.apple.dt.Xcode - 2>/dev/null | python3 -c '
import plistlib, sys
try: accounts = plistlib.loads(sys.stdin.buffer.read()).get("IDEProvisioningTeamByIdentifier", {})
except Exception: accounts = {}
seen = {}
for group in accounts.values():
    for t in group: seen[t["teamID"]] = t.get("teamName", t["teamID"])
for k, v in seen.items(): print(k + "\t" + v)'
}

# --- Devices -------------------------------------------------------------------

# "udid<tab>name<tab>iOS version<tab>state" for each device in reach.
devices() {
  xcrun devicectl list devices --timeout 20 --json-output "$WORK/devices.json" >/dev/null 2>&1 || return 0
  python3 -c '
import json, sys
for d in json.load(open(sys.argv[1]))["result"]["devices"]:
    hw, dev, link = d["hardwareProperties"], d["deviceProperties"], d["connectionProperties"]
    if hw.get("platform") not in ("iOS", "iPadOS") or link.get("transportType") == "sameMachine": continue  # a simulator
    if link.get("pairingState") != "paired": state = "untrusted"
    elif link.get("tunnelState") == "unavailable": continue
    elif dev.get("developerModeStatus") == "disabled": state = "developer-mode-off"
    else: state = "ready"
    print("\t".join([hw.get("udid", ""), dev.get("name") or hw.get("marketingName", "device"), dev.get("osVersionNumber", ""), state]))' "$WORK/devices.json"
}

# The version of an app on a device, "none", or a failure if it can't be reached.
installed_version() {
  xcrun devicectl device info apps --device "$1" --bundle-id "$2" --timeout 40 \
    --json-output "$WORK/apps.json" >/dev/null 2>&1 || return 1
  python3 -c '
import json, sys
apps = json.load(open(sys.argv[1]))["result"]["apps"]
print(apps[0].get("version", "none") if apps else "none")' "$WORK/apps.json"
}

# Another app called Notes, like one built from source under its own ID. (Apple
# Notes is a system app and isn't listed.)
other_notes() {
  xcrun devicectl device info apps --device "$1" --timeout 40 --json-output "$WORK/apps.json" >/dev/null 2>&1 || return 0
  python3 -c '
import json, sys
for a in json.load(open(sys.argv[1]))["result"]["apps"]:
    if a.get("name") == "Notes" and a.get("bundleIdentifier") != sys.argv[2]:
        print(a["bundleIdentifier"]); break' "$WORK/apps.json" "$2"
}

in_use() {
  xcrun devicectl device info processes --device "$1" --timeout 40 2>/dev/null | grep -q "Notes.app/Notes"
}

# --- Signing -------------------------------------------------------------------

restore_profiles() {
  local dir
  for dir in "$WORK/aside"/*/; do
    [[ -f "$dir/from" ]] || continue
    mv -n "$dir"/*.mobileprovision "$(cat "$dir/from")/" 2>/dev/null || true
  done
}

# Xcode reuses a profile until it runs out, which adds no days. Moving ours out
# of the way makes it ask Apple for a new one. Other apps' are left alone.
set_profiles_aside() {
  local dir n=0 f
  for dir in "$HOME/Library/Developer/Xcode/UserData/Provisioning Profiles" "$HOME/Library/MobileDevice/Provisioning Profiles"; do
    n=$((n + 1))
    [[ -d "$dir" ]] || continue
    mkdir -p "$WORK/aside/$n"
    echo "$dir" > "$WORK/aside/$n/from"
    for f in "$dir"/*.mobileprovision; do
      [[ -f "$f" ]] || continue
      if [[ "$(profile "$f" appid 2>/dev/null)" == "$1" ]]; then mv "$f" "$WORK/aside/$n/"; fi
    done
  done
}

# An app with nothing in it but our app ID. Building it is the only supported
# way to make Xcode ask Apple for a signature, and it takes seconds.
write_helper() {
  local dir="$WORK/helper" bundle="$1" team="$2"
  mkdir -p "$dir/Helper.xcodeproj"
  echo 'int main(void) { return 0; }' > "$dir/main.c"
  cat > "$dir/Helper.xcodeproj/project.pbxproj" <<PBX
// !\$*UTF8*\$!
{
  archiveVersion = 1; classes = {}; objectVersion = 56; rootObject = A00000000000000000000001;
  objects = {
    A00000000000000000000001 = {isa = PBXProject; buildConfigurationList = A00000000000000000000002; compatibilityVersion = "Xcode 14.0"; mainGroup = A00000000000000000000003; productRefGroup = A00000000000000000000003; projectDirPath = ""; projectRoot = ""; targets = (A00000000000000000000004); };
    A00000000000000000000002 = {isa = XCConfigurationList; buildConfigurations = (A00000000000000000000005); defaultConfigurationName = Release; };
    A00000000000000000000003 = {isa = PBXGroup; children = (A00000000000000000000006, A00000000000000000000007); sourceTree = "<group>"; };
    A00000000000000000000004 = {isa = PBXNativeTarget; name = Helper; productName = Helper; productType = "com.apple.product-type.application"; productReference = A00000000000000000000007; buildConfigurationList = A00000000000000000000008; buildPhases = (A00000000000000000000009); buildRules = (); dependencies = (); };
    A00000000000000000000005 = {isa = XCBuildConfiguration; name = Release; buildSettings = {SDKROOT = iphoneos; IPHONEOS_DEPLOYMENT_TARGET = 16.0; }; };
    A00000000000000000000006 = {isa = PBXFileReference; lastKnownFileType = sourcecode.c.c; path = main.c; sourceTree = "<group>"; };
    A00000000000000000000007 = {isa = PBXFileReference; explicitFileType = wrapper.application; path = Helper.app; sourceTree = BUILT_PRODUCTS_DIR; };
    A00000000000000000000008 = {isa = XCConfigurationList; buildConfigurations = (A0000000000000000000000A); defaultConfigurationName = Release; };
    A00000000000000000000009 = {isa = PBXSourcesBuildPhase; files = (A0000000000000000000000B); };
    A0000000000000000000000A = {isa = XCBuildConfiguration; name = Release; buildSettings = {PRODUCT_NAME = Helper; PRODUCT_BUNDLE_IDENTIFIER = "$bundle"; DEVELOPMENT_TEAM = $team; CODE_SIGN_STYLE = Automatic; GENERATE_INFOPLIST_FILE = YES; TARGETED_DEVICE_FAMILY = "1,2"; }; };
    A0000000000000000000000B = {isa = PBXBuildFile; fileRef = A00000000000000000000006; };
  };
}
PBX
}

# sign <app> <bundle id> <team> <destination> — a fresh signature, in place.
# Says nothing on failure: the caller knows who is listening.
sign() {
  local app="$1" bundle="$2" team="$3" destination="$4" fresh identity f
  set_profiles_aside "$team.$bundle"
  write_helper "$bundle" "$team"
  xcodebuild -project "$WORK/helper/Helper.xcodeproj" -scheme Helper -configuration Release \
    -destination "$destination" -derivedDataPath "$WORK/build" \
    -allowProvisioningUpdates -allowProvisioningDeviceRegistration \
    build > "$HOME_DIR/xcodebuild.log" 2>&1 || return 1
  fresh="$WORK/build/Build/Products/Release-iphoneos/Helper.app"
  case "$(profile "$fresh/embedded.mobileprovision" appid)" in "$team.$bundle" | "$team.*") ;; *) return 1 ;; esac

  # Use exactly the certificate and permissions Xcode just used. By fingerprint,
  # because two certificates can share a name.
  codesign -d --extract-certificates="$WORK/cert" "$fresh" 2>/dev/null || return 1
  identity=$(shasum -a 1 "${WORK}/cert0" | cut -d' ' -f1 | tr a-f A-F)
  codesign -d --entitlements - --xml "$fresh" > "$WORK/entitlements.plist" 2>/dev/null || return 1

  # Inside out: the libraries first, then the app that seals them.
  cp "$fresh/embedded.mobileprovision" "$app/embedded.mobileprovision"
  for f in "$app/Frameworks"/*; do
    codesign --force --sign "$identity" --timestamp=none "$f" 2>>"$HOME_DIR/xcodebuild.log" || return 1
  done
  codesign --force --sign "$identity" --timestamp=none --entitlements "$WORK/entitlements.plist" "$app" 2>>"$HOME_DIR/xcodebuild.log" || return 1
  codesign --verify --deep --strict "$app" 2>>"$HOME_DIR/xcodebuild.log" || return 1
  rm -rf "$WORK/aside" # the new profile replaces these
}

save() {
  rm -rf "$SAVED.new"
  ditto "$1" "$SAVED.new"
  rm -rf "$SAVED"
  mv "$SAVED.new" "$SAVED"
}

put_on() { xcrun devicectl device install app --device "$1" "$2" > "$HOME_DIR/install.log" 2>&1; }

# One small file per device: when its copy stops opening, and its name.
remember() { printf '%s\n%s\n' "$(profile "$SAVED/embedded.mobileprovision" expires)" "$2" > "$HOME_DIR/devices/$1"; }
device_expires() { sed -n 1p "$HOME_DIR/devices/$1"; }
device_name() { sed -n 2p "$HOME_DIR/devices/$1"; }
known_devices() { ls "$HOME_DIR/devices" 2>/dev/null || true; }

# --- The hourly check ------------------------------------------------------------

turn_on_check() {
  # Piped into bash, this script has no file of its own: bash keeps the text.
  if [[ -f "${BASH_SOURCE[0]:-}" ]]; then
    if ! [[ "${BASH_SOURCE[0]}" -ef "$HOME_DIR/install-ios.sh" ]]; then cp "${BASH_SOURCE[0]}" "$HOME_DIR/install-ios.sh"; fi
  else
    printf '%s\n' "$BASH_EXECUTION_STRING" > "$HOME_DIR/install-ios.sh"
  fi
  mkdir -p "$(dirname "$AGENT")"
  cat > "$AGENT" <<XML
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
  <key>Label</key><string>$LABEL</string>
  <key>ProgramArguments</key><array><string>/bin/bash</string><string>$HOME_DIR/install-ios.sh</string><string>run</string></array>
  <key>EnvironmentVariables</key><dict><key>NOTES_RENEWAL_DIR</key><string>$HOME_DIR</string><key>NOTES_RENEWAL_LABEL</key><string>$LABEL</string></dict>
  <key>StartInterval</key><integer>3600</integer>
  <key>ProcessType</key><string>Background</string>
  <key>StandardOutPath</key><string>$HOME_DIR/renewal.log</string>
  <key>StandardErrorPath</key><string>$HOME_DIR/renewal.log</string>
</dict></plist>
XML
  launchctl bootout "gui/$(id -u)/$LABEL" 2>/dev/null || true
  launchctl bootstrap "gui/$(id -u)" "$AGENT"
}

# Once a day, see whether a newer version is out. It only reads the address that
# "latest" leads to, and sends nothing about you.
check_for_update() {
  local latest mark="$HOME_DIR/last-update-check"
  if [[ -n "$(find "$mark" -mtime -1 2>/dev/null)" ]]; then return 0; fi
  latest=$(curl -fsS --max-time 20 -o /dev/null -w '%{redirect_url}' "$REPO/releases/latest" 2>/dev/null) || return 0
  latest="${latest##*/v}"
  [[ "$latest" =~ ^[0-9]+(\.[0-9]+)+$ ]] || return 0
  touch "$mark"
  if newer "$latest" "$(info "$SAVED" CFBundleShortVersionString)" && [[ "$(cat "$HOME_DIR/told" 2>/dev/null)" != "$latest" ]]; then
    echo "$latest" > "$HOME_DIR/told"
    notify "Notes $latest is out. To update, paste the install line again: www.notes.casa/apple"
  fi
}

renew() {
  local udid="$1" force="$2" name expiry left bundle team installed saved_version
  name=$(device_name "$udid"); expiry=$(device_expires "$udid"); left=$(days_until "$expiry")
  if [[ -z "$force" ]] && (( left >= RENEW_UNDER_DAYS )); then return 0; fi
  bundle=$(info "$SAVED" CFBundleIdentifier)
  team=$(profile "$SAVED/embedded.mobileprovision" appid); team="${team%%.*}"
  saved_version=$(info "$SAVED" CFBundleShortVersionString)

  if ! installed=$(installed_version "$udid" "$bundle"); then
    if (( left < WARN_UNDER_DAYS )); then
      notify "Can't reach $name, and Notes stops opening there on $(when "$expiry"). Unlock it near this Mac, or plug it in."
    else
      log "$name isn't in reach; trying again in an hour"
    fi
    return 0
  fi
  if [[ "$installed" == none ]]; then
    rm "$HOME_DIR/devices/$udid"
    notify "Notes was deleted from $name, so this Mac stopped renewing it there."
    return 0
  fi
  # An older app over a newer one could find a database it doesn't understand.
  if newer "$installed" "$saved_version"; then
    notify "Not renewed: $name has Notes $installed, newer than the $saved_version saved on this Mac. Paste the install line again: www.notes.casa/apple"
    return 1
  fi
  # Installing closes the app, so wait for a quiet hour while there's time.
  if [[ -z "$force" ]] && (( left >= WARN_UNDER_DAYS )) && in_use "$udid"; then
    log "Notes is open on $name; trying again in an hour"
    return 0
  fi

  # Another device may have renewed the saved copy already.
  if [[ -n "$force" ]] || (( $(profile "$SAVED/embedded.mobileprovision" expires) <= expiry )); then
    ditto "$SAVED" "$WORK/Notes.app"
    if ! sign "$WORK/Notes.app" "$bundle" "$team" "generic/platform=iOS"; then
      notify "Couldn't get a new signature from Apple. Open Xcode > Settings > Apple Accounts and check you're signed in."
      return 1
    fi
    if (( $(profile "$WORK/Notes.app/embedded.mobileprovision" expires) <= expiry )); then
      notify "Not renewed: Apple's new signature lasts no longer than the old one."
      return 1
    fi
    save "$WORK/Notes.app"
  fi
  case " $(profile "$SAVED/embedded.mobileprovision" devices) " in
    *" $udid "*) ;;
    *) notify "Not renewed: Apple's signature doesn't cover $name. Paste the install line again: www.notes.casa/apple"; return 1 ;;
  esac
  if ! put_on "$udid" "$SAVED"; then
    notify "The new signature is ready, but installing it on $name failed. Trying again in an hour."
    return 1
  fi
  remember "$udid" "$name"
  log "$name: renewed until $(when "$(device_expires "$udid")")"
}

# --- Commands --------------------------------------------------------------------

cmd_install() {
  local line="" list count choice udid name os state team bundle team_name installed other lines

  [[ -n "$VERSION" ]] || stop "This copy isn't from a release. Use the line at www.notes.casa/apple."
  say "Notes $VERSION for iPhone and iPad"

  until find_xcode; do ask_again "Install Xcode from the Mac App Store and open it once."; done
  until xcode_ready; do ask_again "Open Xcode, let it finish installing, and include iOS if it asks."; done
  begin

  # The Apple Account
  until list=$(teams); [[ -n "$list" ]]; do
    ask_again "In Xcode, open Settings > Apple Accounts and add yours. A free one works."
  done
  if [[ -f "$SAVED/embedded.mobileprovision" ]]; then
    team=$(profile "$SAVED/embedded.mobileprovision" appid); team="${team%%.*}"
    grep -q "^$team" <<< "$list" || stop "Notes was installed with a different Apple Account. In Xcode, open Settings > Apple Accounts and add that one."
  else
    team=$(choose "Which Apple Account?" "$list")
  fi

  # The device
  while true; do
    list=$(devices)
    if [[ -z "$list" ]]; then ask_again "Plug in your iPhone or iPad and unlock it."; continue; fi
    line=$(choose "Which device?" "$list")
    IFS=$'\t' read -r udid name os state <<< "$(grep "^$line" <<< "$list")"
    case "$state" in
      untrusted) ask_again "Unlock $name and tap Trust."; continue ;;
      developer-mode-off) ask_again "On $name, turn on Settings > Privacy & Security > Developer Mode. It will restart. Then unlock it."; continue ;;
    esac
    break
  done
  if (( ${os%%.*} < 17 )); then stop "$name has iOS $os. This needs iOS 17 or later."; fi

  # The app ID. It must never change: a new one is a second, empty app.
  if [[ -d "$SAVED" ]]; then
    bundle=$(info "$SAVED" CFBundleIdentifier)
    if [[ -n "${NOTES_APP_ID:-}" && "$NOTES_APP_ID" != "$bundle" ]]; then
      stop "This Mac already looks after Notes as $bundle, so it can't use $NOTES_APP_ID."
    fi
  else
    bundle="${NOTES_APP_ID:-casa.notes.$(tr A-Z a-z <<< "$team")}"
    other=$(other_notes "$udid" "$bundle")
    if [[ -z "${NOTES_APP_ID:-}" && -n "$other" ]]; then
      echo; echo "$name already has a Notes app ($other), maybe one you built."
      printf "Update that one and keep its notes? [y/n] "
      read -r choice || stop "Nothing was changed."
      case "$choice" in y | Y | yes) bundle="$other" ;; n | N | no) ;; *) stop "Nothing was changed." ;; esac
    fi
  fi
  installed=$(installed_version "$udid" "$bundle") || stop "Couldn't reach $name. Unlock it, plug it in, and paste the line again."
  if [[ "$installed" != none ]] && newer "$installed" "$VERSION"; then
    stop "$name already has a newer version, Notes $installed."
  fi

  echo; say "Downloading Notes..."
  curl -fsSL --retry 2 -o "$WORK/notes.ipa" "$DOWNLOADS/notes-$VERSION.ipa" || stop "The download failed. Check your connection and paste the line again."
  [[ "$(shasum -a 256 "$WORK/notes.ipa" | cut -d' ' -f1)" == "$SHA256" ]] || stop "The download is damaged. Nothing was installed. Paste the line again."
  ditto -x -k "$WORK/notes.ipa" "$WORK/ipa"
  python3 -c '
import plistlib, sys
path, old, new = sys.argv[1:]
def swap(v):
    if isinstance(v, str): return new + v[len(old):] if v == old or v.startswith(old + ".") else v
    if isinstance(v, list): return [swap(x) for x in v]
    if isinstance(v, dict): return {k: swap(x) for k, x in v.items()}
    return v
with open(path, "rb") as f: info = swap(plistlib.load(f))
with open(path, "wb") as f: plistlib.dump(info, f, fmt=plistlib.FMT_BINARY)' "$WORK/ipa/Payload/Notes.app/Info.plist" "$ORIGINAL_ID" "$bundle"

  say "Signing it with your Apple Account..."
  say "If your Mac asks to use a key, type your Mac's password and choose Always Allow."
  if ! sign "$WORK/ipa/Payload/Notes.app" "$bundle" "$team" "id=$udid"; then
    echo; grep -m3 "error:" "$HOME_DIR/xcodebuild.log" >&2 || true
    stop "Xcode couldn't get a signature. Open Xcode > Settings > Apple Accounts, check you're signed in, then paste the line again.
Details: $HOME_DIR/xcodebuild.log"
  fi

  say "Installing it on $name..."
  if ! put_on "$udid" "$WORK/ipa/Payload/Notes.app"; then
    echo; grep -m3 -i "error" "$HOME_DIR/install.log" >&2 || true
    stop "It couldn't be installed. Unlock $name, keep it plugged in, and paste the line again."
  fi
  save "$WORK/ipa/Payload/Notes.app"
  remember "$udid" "$name"
  turn_on_check

  echo
  if [[ "$installed" == none ]]; then
    say "Done. Open Notes on $name."
    say "If it says the developer isn't trusted: Settings > General > VPN & Device Management, tap your account, then Trust."
  else
    say "Done. $name now has Notes $VERSION, and your notes are still there."
  fi
  say "This Mac renews it by itself, while it's awake and $name is nearby."
}

# choose <question> <list> — the first column of the row they pick. Asks only
# when there is a choice. The question goes to stderr, since stdout is the answer.
choose() {
  local n
  if (( $(wc -l <<< "$2") == 1 )); then cut -f1 <<< "$2"; return; fi
  { echo; echo "$1"; cut -f2 <<< "$2" | awk '{print "  " NR ". " $0}'; } >&2
  while true; do
    printf "Type its number: " >&2
    read -r n || exit 1
    if [[ "$n" =~ ^[0-9]+$ ]] && (( n >= 1 && n <= $(wc -l <<< "$2") )); then sed -n "${n}p" <<< "$2" | cut -f1; return; fi
  done
}

cmd_run() {
  local udid failed=0
  [[ -d "$SAVED" ]] || exit 0
  EXPLAINED=1 # the log and the notifications do the explaining
  find_xcode || { notify "Notes can't be renewed: Xcode is missing."; exit 1; }
  begin
  check_for_update
  for udid in $(known_devices); do
    renew "$udid" "${1:-}" || failed=1
    rm -rf "$WORK/build" "$WORK/helper" "$WORK/Notes.app"
    if [[ -d "$WORK/aside" ]]; then restore_profiles; rm -rf "$WORK/aside"; fi
  done
  exit $failed
}

cmd_save() {
  [[ -d "$HOME_DIR" ]] || exit 0 # this Mac doesn't renew anything
  find_xcode; begin
  codesign --verify --deep --strict "$1"
  save "$1"
  remember "$2" "$(devices | grep "^$2" | cut -f2 | grep . || echo "your device")"
  turn_on_check
  say "Saved for automatic renewal."
}

cmd_status() {
  [[ -d "$SAVED" ]] || stop "Notes hasn't been installed from this Mac."
  local udid
  say "Notes $(info "$SAVED" CFBundleShortVersionString)"
  for udid in $(known_devices); do say "  $(device_name "$udid"): opens until $(when "$(device_expires "$udid")")"; done
  if launchctl print "gui/$(id -u)/$LABEL" >/dev/null 2>&1; then say "This Mac renews it by itself."; else say "Automatic renewal is off."; fi
  if [[ -f "$HOME_DIR/renewal.log" ]]; then tail -3 "$HOME_DIR/renewal.log"; fi
}

cmd_remove() {
  launchctl bootout "gui/$(id -u)/$LABEL" 2>/dev/null || true
  rm -f "$AGENT"
  say "This Mac no longer renews Notes. It keeps opening until its signature runs out."
  say "The saved copy is in: $HOME_DIR"
}

# Last line on purpose: a download cut short defines functions and runs nothing.
case "${1:-install}" in
  install) cmd_install ;;
  run) cmd_run "${2:-}" ;;
  save) cmd_save "$2" "$3" ;;
  status) cmd_status ;;
  remove) cmd_remove ;;
  *) stop "Unknown word: $1. Use status, remove, or nothing to install." ;;
esac
