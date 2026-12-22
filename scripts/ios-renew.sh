#!/usr/bin/env bash
#
# Keep Notes opening on an iPhone or iPad signed with a free Apple Account.
#
# A free signature lasts 7 days. This re-signs a SAVED COPY of the installed app
# with a fresh one and installs it over the top, so notes and sign-in stay. It
# never builds from this folder, so unfinished code can't reach the device.
#
#   scripts/ios-renew.sh setup <udid>   save the app that ios-live.sh last built,
#                                       and check every hour from now on
#   scripts/ios-renew.sh save           save a newer build (ios-live.sh does this)
#   scripts/ios-renew.sh run [--force]  renew if under 4 days are left
#   scripts/ios-renew.sh status
#   scripts/ios-renew.sh remove         stop checking; the app stays installed
#
# The hourly check runs a copy of this script kept with the saved app, because
# this one changes or vanishes when you switch branch. `setup` refreshes it.

set -euo pipefail
export PATH="/usr/bin:/bin:/usr/sbin:/sbin"
export LANG=en_US.UTF-8

HOME_DIR="$HOME/Library/Application Support/NotesRenewal"
LABEL=casa.notes.renewal
PLIST="$HOME/Library/LaunchAgents/$LABEL.plist"
PROFILES="$HOME/Library/Developer/Xcode/UserData/Provisioning Profiles"
SAVED="$HOME_DIR/Notes.app"
RENEW_UNDER_DAYS=4
WARN_UNDER_DAYS=2

say() { echo "$(date '+%Y-%m-%d %H:%M') $*"; }
notify() {
  say "NOTICE: $*"
  osascript -e 'on run a' -e 'display notification (item 1 of a) with title "Notes on your iPad"' -e 'end run' -- "$*" >/dev/null 2>&1 || true
}

# One value from a provisioning profile: a path into its plist, or `expires`
# in seconds since 1970.
profile() {
  security cms -D -i "$1" 2>/dev/null | /usr/bin/python3 -c '
import plistlib, sys, calendar
p = plistlib.loads(sys.stdin.buffer.read())
print({
  "expires": lambda: calendar.timegm(p["ExpirationDate"].timetuple()),
  "appid":   lambda: p["Entitlements"]["application-identifier"],
  "team":    lambda: p["TeamIdentifier"][0],
  "devices": lambda: " ".join(p.get("ProvisionedDevices", [])),
}[sys.argv[1]]())' "$2"
}
info() { /usr/libexec/PlistBuddy -c "Print $2" "$1/Info.plist"; }
expires() { profile "$SAVED/embedded.mobileprovision" expires; }
days_left() { echo $(( ($(expires) - $(date +%s)) / 86400 )); }
when() { date -r "$1" '+%A %d %B, %H:%M'; }

save() {
  local app="$1"
  codesign --verify --deep --strict "$app"
  rm -rf "$SAVED.new"
  ditto "$app" "$SAVED.new"
  rm -rf "$SAVED"
  mv "$SAVED.new" "$SAVED"
}

built_app() {
  local root; root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
  echo "$root/ios/build/Build/Products/Release-iphoneos/Notes.app"
}

# An app with nothing in it but our app ID. Building it is the only supported
# way to make Xcode ask Apple for a profile, and it takes seconds.
write_helper() {
  local dir="$HOME_DIR/helper" bundle="$1" team="$2"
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

renew() {
  local udid app_id bundle work fresh moved old_expiry new_expiry identity installed
  udid=$(cat "$HOME_DIR/udid")
  app_id=$(profile "$SAVED/embedded.mobileprovision" appid)
  bundle=$(info "$SAVED" CFBundleIdentifier)
  old_expiry=$(expires)
  work=$(mktemp -d)
  moved="$HOME_DIR/set-aside"
  mkdir -p "$moved"

  # Reachable? And still the app we saved? Installing an older copy over a newer
  # app could leave its database ahead of its code.
  if ! xcrun devicectl device info apps --device "$udid" --bundle-id "$bundle" \
      --timeout 40 --json-output "$work/apps.json" >/dev/null 2>&1; then
    rm -rf "$work"
    if (( $(days_left) < WARN_UNDER_DAYS )); then
      notify "Can't reach the iPad, and Notes stops opening on $(when "$old_expiry"). Unlock it near this Mac, or plug it in."
    else
      say "device not reachable; trying again in an hour"
    fi
    return 0
  fi
  installed=$(/usr/bin/python3 -c '
import json, sys
apps = json.load(open(sys.argv[1]))["result"]["apps"]
print(apps[0].get("version", "") if apps else "")' "$work/apps.json")
  if [[ "$installed" != "$(info "$SAVED" CFBundleShortVersionString)" ]]; then
    rm -rf "$work"
    notify "Not renewed: the iPad has '${installed:-no copy}' and the saved copy is $(info "$SAVED" CFBundleShortVersionString)."
    return 1
  fi

  # Xcode reuses a profile until it runs out, which adds no days. Setting ours
  # aside makes it ask Apple for a new one. Other apps' profiles are left alone.
  for f in "$PROFILES"/*.mobileprovision; do
    [[ -f "$f" ]] || continue
    if [[ "$(profile "$f" appid)" == "$app_id" ]]; then mv "$f" "$moved/"; fi
  done

  write_helper "$bundle" "${app_id%%.*}"
  if ! xcodebuild -project "$HOME_DIR/helper/Helper.xcodeproj" -target Helper -configuration Release \
      -destination "generic/platform=iOS" -allowProvisioningUpdates \
      SYMROOT="$work/out" OBJROOT="$work/obj" build > "$HOME_DIR/xcodebuild.log" 2>&1; then
    cp -n "$moved"/*.mobileprovision "$PROFILES/" 2>/dev/null || true
    rm -rf "$work"
    notify "Couldn't get a new signature from Apple. Open Xcode > Settings > Accounts and check you're signed in."
    return 1
  fi
  fresh="$work/out/Release-iphoneos/Helper.app"
  new_expiry=$(profile "$fresh/embedded.mobileprovision" expires)
  if (( new_expiry <= old_expiry )) || [[ "$(profile "$fresh/embedded.mobileprovision" appid)" != "$app_id" ]] \
      || [[ " $(profile "$fresh/embedded.mobileprovision" devices) " != *" $udid "* ]]; then
    rm -rf "$work"
    notify "Not renewed: Apple's new signature doesn't fit this app and iPad."
    return 1
  fi

  # Re-sign the copy, inside out: the libraries first, then the app that seals
  # them. Same entitlements, so iOS sees the same app and keeps its data.
  identity=$(codesign -dvv "$fresh" 2>&1 | sed -n 's/^Authority=//p' | head -1)
  codesign -d --entitlements - --xml "$SAVED" > "$work/entitlements.plist" 2>/dev/null
  ditto "$SAVED" "$work/Notes.app"
  cp "$fresh/embedded.mobileprovision" "$work/Notes.app/embedded.mobileprovision"
  for f in "$work/Notes.app/Frameworks"/*; do
    codesign --force --sign "$identity" --timestamp=none "$f" 2>/dev/null
  done
  codesign --force --sign "$identity" --timestamp=none --entitlements "$work/entitlements.plist" "$work/Notes.app" 2>/dev/null
  codesign --verify --deep --strict "$work/Notes.app"

  if ! xcrun devicectl device install app --device "$udid" "$work/Notes.app" > "$HOME_DIR/install.log" 2>&1; then
    rm -rf "$work"
    notify "The new signature is ready, but installing it on the iPad failed. Trying again in an hour."
    return 1
  fi
  save "$work/Notes.app"
  rm -rf "$work"
  say "renewed until $(when "$new_expiry")"
}

case "${1:-}" in
  setup)
    [[ -n "${2:-}" ]] || { echo "usage: $0 setup <udid>" >&2; exit 1; }
    mkdir -p "$HOME_DIR"
    save "$(built_app)"
    echo "$2" > "$HOME_DIR/udid"
    cp "${BASH_SOURCE[0]}" "$HOME_DIR/ios-renew.sh"
    cat > "$PLIST" <<XML
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
  <key>Label</key><string>$LABEL</string>
  <key>ProgramArguments</key><array><string>/bin/bash</string><string>$HOME_DIR/ios-renew.sh</string><string>run</string></array>
  <key>StartInterval</key><integer>3600</integer>
  <key>ProcessType</key><string>Background</string>
  <key>StandardOutPath</key><string>$HOME_DIR/renewal.log</string>
  <key>StandardErrorPath</key><string>$HOME_DIR/renewal.log</string>
</dict></plist>
XML
    launchctl bootout "gui/$(id -u)/$LABEL" 2>/dev/null || true
    launchctl bootstrap "gui/$(id -u)" "$PLIST"
    "$0" status
    ;;
  save)
    [[ -d "$HOME_DIR" ]] || exit 0 # never set up here
    save "$(built_app)"
    echo "Saved for automatic renewal."
    ;;
  run)
    if [[ "${2:-}" != --force ]] && (( $(days_left) >= RENEW_UNDER_DAYS )); then exit 0; fi
    renew
    ;;
  status)
    echo "Notes $(info "$SAVED" CFBundleShortVersionString), opens until $(when "$(expires)")"
    launchctl print "gui/$(id -u)/$LABEL" 2>/dev/null | grep -E '^\s*(state|run interval|last exit code)' || echo "automatic renewal is off"
    if [[ -f "$HOME_DIR/renewal.log" ]]; then tail -3 "$HOME_DIR/renewal.log"; fi
    ;;
  remove)
    launchctl bootout "gui/$(id -u)/$LABEL" 2>/dev/null || true
    rm -f "$PLIST"
    echo "Off. The saved copy is still in: $HOME_DIR"
    ;;
  *) sed -n '3,20p' "$0" | sed 's/^# \{0,1\}//'; exit 1 ;;
esac
