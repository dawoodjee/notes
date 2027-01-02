#!/usr/bin/env bash
#
# Release the web app to https://web.notes.casa, or put it back as it was.
#
#   scripts/release-web.sh            build, upload, switch, and check
#   scripts/release-web.sh back       return to the release before this one
#
# Run it from a clean `main` whose checks on GitHub are green; it refuses
# otherwise. Nothing changes for visitors until the switch, which is one symlink.
#
# WHY IT COPIES ON THE SERVER. On 2027-01-01 a dropped upload left its rsync
# running there. Later that one gave up and wrote its half of the app's main
# file over the good one, after every file had been compared, and the site was a
# blank page for 12 minutes. So an upload now only ever touches an incoming
# folder. The release is a copy of that, compared after copying, and no upload
# knows where it is.
#
# WHY IT OPENS THE SITE AT THE END. Matching files prove the upload, not that
# the app starts. If it doesn't start in both engines, the old release goes back.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

HOST=dev
DIR=web-apps/open-notes
SITE=https://web.notes.casa
SSH=(ssh -o BatchMode=yes -o ConnectTimeout=20 -o ServerAliveInterval=10)
remote() { "${SSH[@]}" "$HOST" "cd ~/$DIR && $1"; }

if [[ "${1:-}" == back ]]; then
  remote 'p=$(cat previous) && [ -f "$p/index.html" ] && ln -sfn "$p" current && echo "back to $p"'
  exit
fi

COMMIT=$(git rev-parse HEAD)
[[ -z "$(git status --porcelain --untracked-files=no -- . ':!scripts/cg')" ]] || { echo "There are uncommitted changes." >&2; exit 1; }
[[ "$(git ls-remote origin refs/heads/main | cut -f1)" == "$COMMIT" ]] || { echo "This isn't what is on main." >&2; exit 1; }
[[ "$(gh run list --commit "$COMMIT" --branch main --limit 1 --json conclusion --jq '.[0].conclusion')" == success ]] || { echo "GitHub's checks aren't green for this commit." >&2; exit 1; }

# The live addresses, in a subshell so they don't reach anything else.
(
  eval "$(node -e 'for (const [k, v] of Object.entries(require("./eas.json").build.live.env)) console.log(`export ${k}=${JSON.stringify(v)}`)')"
  # --clear: Metro's cache can quietly keep the dev addresses.
  npx expo export --platform web --clear
  npx tsx scripts/inject-pwa-head.ts
)
grep -rqE '127\.0\.0\.1:(54321|8080)' dist && { echo "The build points at the dev stack." >&2; exit 1; }
REF=$(node -p 'new URL(require("./eas.json").build.live.env.EXPO_PUBLIC_SUPABASE_URL).hostname.split(".")[0]')
grep -rq "$REF" dist/_expo || { echo "The build doesn't point at live." >&2; exit 1; }

REL=$(date -u +%Y%m%d)-$(git rev-parse --short HEAD)
IN=incoming-$REL-$$
remote "[ ! -e $REL ]" || { echo "$REL is already on the server." >&2; exit 1; }
for try in 1 2 3 4 5 6 7 8 9 10 11 12; do
  # Only what the live release doesn't have yet, and compressed: 7 MB of app is about 2.
  rsync -rtz --checksum --copy-dest=../current/ --partial-dir=.partial --timeout=90 --chmod=D755,F644 -e "${SSH[*]}" dist/ "$HOST:$DIR/$IN/" && break
  [[ $try == 12 ]] && { echo "The upload kept failing. Nothing changed." >&2; exit 1; }
  sleep 15
done

sums() { LC_ALL=C sort; }
remote "cp -r $IN $REL && rm -rf $REL/.partial && chmod -R a-w $REL"
diff <(cd dist && find . -type f -print0 | xargs -0 shasum -a 256 | sums) \
     <(remote "cd $REL && find . -type f -print0 | xargs -0 sha256sum" | sums) > /dev/null ||
  { echo "The files on the server differ. Nothing changed." >&2; exit 1; }

remote "readlink current > previous && ln -sfn $REL current"
echo "Switched to $REL. Checking it..."
if node scripts/check-live-web.mjs "$SITE"; then
  remote "rm -rf $IN"
  echo "$REL is live."
else
  "$0" back
  echo "The new release doesn't start, so the old one is back. $REL is still on the server." >&2
  exit 1
fi
