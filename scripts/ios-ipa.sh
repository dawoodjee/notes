#!/usr/bin/env bash
#
# Make the two files a release needs for iPhone and iPad, both on the live stack:
#   notes-X.Y.Z.ipa   the app, UNSIGNED
#   install-ios.sh    the installer, which downloads that file and signs it with
#                     the person's own Apple Account
# Attach both to the GitHub release, always as a pair: the installer carries the
# app file's fingerprint and refuses any other.
#
# Unsigned on purpose. A signature carries the maintainer's name, team and
# device IDs, and it would expire after 7 days for everyone at once.
#
# An IPA is only a zip with one folder, Payload/, holding the app.
#
# Usage: scripts/ios-ipa.sh [output folder]     # default: ../notes-apk

set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

# CocoaPods fails without a UTF-8 locale; see ios-live.sh.
export LANG="${LANG:-en_US.UTF-8}"
export LC_ALL="${LC_ALL:-en_US.UTF-8}"

OUT="${1:-../notes-apk}"
VERSION=$(node -p "require('./app.json').expo.version")
NAME=$(node -p "require('./app.json').expo.name")
WORKSPACE="ios/$NAME.xcworkspace"

# ios/ is generated and not in git, so it goes stale without an error.
BUILT=$(/usr/libexec/PlistBuddy -c 'Print CFBundleShortVersionString' "ios/$NAME/Info.plist" 2>/dev/null || true)
if [[ ! -d "$WORKSPACE" || "$BUILT" != "$VERSION" ]]; then
  echo "error: ios/ is missing or stale (it says '${BUILT:-nothing}', app.json says $VERSION)." >&2
  echo "Run: npx expo prebuild --platform ios" >&2
  exit 1
fi

# The same live addresses as the Android file and ios-live.sh.
eval "$(node -e '
  for (const [k, v] of Object.entries(require("./eas.json").build.live.env))
    console.log(`export ${k}=${JSON.stringify(v)}`);
')"

# Its own build folder, so it never disturbs the signed build from ios-live.sh.
BUILD=ios/build-ipa
xcodebuild -workspace "$WORKSPACE" -scheme "$NAME" -configuration Release \
  -destination 'generic/platform=iOS' -derivedDataPath "$BUILD" -quiet \
  CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO CODE_SIGN_IDENTITY= DEVELOPMENT_TEAM= \
  build

APP="$BUILD/Build/Products/Release-iphoneos/$NAME.app"
[[ -d "$APP" ]] || { echo "error: no app at $APP" >&2; exit 1; }

STAGE=$(mktemp -d)
trap 'rm -rf "$STAGE"' EXIT
mkdir "$STAGE/Payload"
ditto "$APP" "$STAGE/Payload/$NAME.app"

STAGED="$STAGE/Payload/$NAME.app"

# OpenSSL arrives signed by the company that packages it. Whoever installs the
# app signs everything again, so start from nothing.
for framework in "$STAGED"/Frameworks/*.framework; do
  if [[ -d "$framework/_CodeSignature" ]]; then
    codesign --remove-signature "$framework"
    rm -rf "$framework/_CodeSignature"
  fi
done

# Expo copies app.json into the app, with the maintainer's Apple team ID. The
# app never reads it.
TEAM=$(node -p "require('./app.json').expo.ios.appleTeamId || ''")
find "$STAGED" -name app.config -print0 | while IFS= read -r -d '' config; do
  node -e '
    const fs = require("fs"), file = process.argv[1];
    const config = JSON.parse(fs.readFileSync(file, "utf8"));
    if (config.ios) delete config.ios.appleTeamId;
    fs.writeFileSync(file, JSON.stringify(config));
  ' "$config"
done

# Refuse to hand out a file that is signed, or names the maintainer's team.
if find "$STAGED" \( -name embedded.mobileprovision -o -name _CodeSignature \) | grep -q .; then
  echo "error: the app has a signature or profile inside" >&2
  exit 1
fi
if [[ -n "$TEAM" ]] && grep -raq -- "$TEAM" "$STAGED"; then
  echo "error: the app still contains the team ID" >&2
  exit 1
fi

mkdir -p "$OUT"
IPA="$(cd "$OUT" && pwd)/notes-$VERSION.ipa"
rm -f "$IPA"
(cd "$STAGE" && zip -qry "$IPA" Payload)
echo "made $IPA"

SHA=$(shasum -a 256 "$IPA" | cut -d' ' -f1)
INSTALLER="$(dirname "$IPA")/install-ios.sh"
sed -e "s/^VERSION=\"\"\$/VERSION=\"$VERSION\"/" -e "s/^SHA256=\"\"\$/SHA256=\"$SHA\"/" scripts/install-ios.sh > "$INSTALLER"
grep -q "^VERSION=\"$VERSION\"\$" "$INSTALLER" && grep -q "^SHA256=\"$SHA\"\$" "$INSTALLER" || { echo "error: the installer wasn't filled in" >&2; exit 1; }
echo "made $INSTALLER"
