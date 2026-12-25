#!/usr/bin/env bash
#
# Build the copy of the web app that the browser tests use.
#
#   e2e/build.sh         signed-out tests: made-up server addresses, so this
#                        copy cannot reach a real server, live or dev
#   e2e/build.sh sync    syncing tests: this Mac's own dev server, from .env
#
# Same steps as a release (docs/two-stacks.md), different addresses.

set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."
repo=$PWD
kind="${1:-offline}"
out="$repo/e2e/.build/$kind"

case "$kind" in
  offline)
    # .test is reserved: no real site can ever have one of these names.
    export EXPO_PUBLIC_SUPABASE_URL=https://supabase.test
    export EXPO_PUBLIC_SUPABASE_ANON_KEY=made-up-key
    export EXPO_PUBLIC_POWERSYNC_URL=https://powersync.test
    # Weekly counts: a path on the test server itself. e2e/journeys/counts.spec.ts
    # answers it; nothing should ever call it without a yes.
    export EXPO_PUBLIC_COUNTS_URL=/count
    ;;
  sync)
    set -a; source .env; set +a
    for url in "$EXPO_PUBLIC_SUPABASE_URL" "$EXPO_PUBLIC_POWERSYNC_URL"; do
      if [[ ! "$url" =~ ^http://(127\.0\.0\.1|localhost):[0-9]+/?$ ]]; then
        echo "Refusing: the syncing tests only run against this Mac's dev server, and .env says $url" >&2
        exit 1
      fi
    done
    ;;
  *) echo "usage: e2e/build.sh [sync]" >&2; exit 1 ;;
esac
export EXPO_PUBLIC_EMAIL_CODE=true
unset WEB_BASE_URL

# Metro bakes the addresses in and keeps the result (it once put dev addresses
# in a live build). A cache per kind means a stale one can only hold its own.
export TMPDIR="$repo/node_modules/.cache/e2e-$kind"
mkdir -p "$TMPDIR" "$out"
npx expo export --platform web --output-dir "$out/dist"
(cd "$out" && "$repo/node_modules/.bin/tsx" "$repo/scripts/inject-pwa-head.ts")

if grep -rqE 'https://[a-z0-9]+\.(supabase\.co|powersync\.journeyapps\.com)' "$out/dist/_expo"; then
  echo "Refusing: this build names a real server." >&2
  rm -rf "$out/dist"
  exit 1
fi
