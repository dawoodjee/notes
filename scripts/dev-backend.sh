#!/usr/bin/env bash
#
# Start, pause or look at the local dev backend (Supabase + PowerSync).
#
#   scripts/dev-backend.sh up       only the services the app talks to
#   scripts/dev-backend.sh up all   everything, for Studio's table browser
#   scripts/dev-backend.sh down     pause; every row is kept
#   scripts/dev-backend.sh status   what is running, and its memory
#
# `up` leaves out Studio, its API, analytics, log shipping, realtime and file
# storage: about two thirds of the memory, for things the app never calls.
#
# OrbStack itself is left running. Other projects' containers live in it too.

set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

# The CLI matches image names, though its --help lists friendlier ones it then
# silently ignores ("analytics" is really logflare).
UNUSED=studio,postgres-meta,logflare,vector,realtime,storage-api,imgproxy

case "${1:-}" in
  up)
    # A running stack ignores -x, so switching between the two needs a stop.
    # It keeps the data.
    supabase stop >/dev/null 2>&1 || true
    if [[ "${2:-}" == all ]]; then supabase start >/dev/null; else supabase start -x "$UNUSED" >/dev/null; fi
    # Supabase makes a new network each start; an old PowerSync container is
    # still attached to the last one.
    docker compose up -d --force-recreate powersync
    "$0" status
    ;;
  down)
    docker compose stop powersync
    supabase stop
    ;;
  status)
    names=$(docker ps --format '{{.Names}}' | grep -E '^supabase_.*_notes$|^notes-powersync' || true)
    if [[ -z "$names" ]]; then echo "paused"; exit 0; fi
    # shellcheck disable=SC2086
    docker stats --no-stream --format '{{.Name}}  {{.MemUsage}}' $names
    ;;
  *)
    sed -n '3,8p' "$0" | sed 's/^# \{0,1\}//'
    exit 1
    ;;
esac
