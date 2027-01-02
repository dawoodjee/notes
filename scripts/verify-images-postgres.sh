#!/usr/bin/env bash
#
# Stage 4b: the image rules only the real database can answer. Who may read and
# write a row, that only the server can say a file was sent, and that the limits
# hold when many uploads ask at once. Same approach as verify-folders-postgres.sh.
#
# Usage: scripts/verify-images-postgres.sh   (with scripts/dev-backend.sh up)
set -uo pipefail

CONTAINER="supabase_db_notes"
FAILED=0
q() { docker exec -i "$CONTAINER" psql -U postgres -d postgres -qtAc "$1" 2>&1; }
check() { # name, expected (a part of the answer, or = for an exact one), answer
  local ok=0
  if [[ "$2" == "="* ]]; then [[ "$3" == "${2#=}" ]] && ok=1; else [[ "$3" == *"$2"* ]] && ok=1; fi
  if [[ $ok == 1 ]]; then echo "PASS  $1"; else FAILED=$((FAILED + 1)); echo "FAIL  $1"; echo "      got: $3"; fi
}
A=$(q "select gen_random_uuid()"); B=$(q "select gen_random_uuid()"); IMG=$(q "select gen_random_uuid()")
# Real uploads on this database count towards the limits; they are put back at the end.
cleanup() {
  q "delete from auth.users where id in ('$A','$B'); delete from public.image_uploads where user_id in ('$A','$B')" >/dev/null
}
trap cleanup EXIT
for u in "$A" "$B"; do
  q "insert into auth.users (id, instance_id, aud, role, email) values ('$u','00000000-0000-0000-0000-000000000000','authenticated','authenticated','$u@test.invalid')" >/dev/null
done
as() { # user, sql
  q "begin; set local role authenticated; set local request.jwt.claims = '{\"sub\":\"$1\",\"role\":\"authenticated\"}'; $2; commit"
}
insert() { echo "insert into public.images (id,user_id,key,bytes) values ('$1','$2','$3',$4)"; }
reserve() { q "select public.reserve_image_upload('$1','$2',$3)"; }

check "the owner adds an image" "=" "$(as "$A" "$(insert "$IMG" "$A" enc:v1:x:y 5)")"
check "the owner reads it" "=$IMG" "$(as "$A" "select id from public.images")"
check "another account can't read it" "=" "$(as "$B" "select id from public.images")"
check "nor change it" "=" "$(as "$B" "update public.images set wanted_at = now() where id = '$IMG' returning id")"
check "nor add one in someone else's name" "row-level security" "$(as "$B" "$(insert "$(q "select gen_random_uuid()")" "$A" enc:v1:x:y 5)")"
check "a bare key is refused" "images_key_check" "$(as "$A" "$(insert "$(q "select gen_random_uuid()")" "$A" secret 5)")"
check "a file over 5 MB is refused" "images_bytes_check" "$(as "$A" "$(insert "$(q "select gen_random_uuid()")" "$A" enc:v1:x:y 5242881)")"
check "the app can't say a file was sent" "permission denied" "$(as "$A" "update public.images set sent_at = now()")"
check "nor delete the row with the only key" "permission denied" "$(as "$A" "delete from public.images")"
check "the app can ask for a file again" "=$IMG" "$(as "$A" "update public.images set wanted_at = now() where id = '$IMG' returning id")"
check "the app can't touch the limits" "permission denied" "$(as "$A" "select public.reserve_image_upload('$A','$IMG',5)")"
check "nor read them" "permission denied" "$(as "$A" "select * from public.image_uploads")"

# 50 uploads of 5 MB at once, and room for 40.
q "delete from public.image_uploads where user_id in ('$A','$B')" >/dev/null
answers=$(for _ in $(seq 50); do reserve "$A" "$(uuidgen | tr A-Z a-z)" 5242880 & done; wait)
check "50 at once: exactly 40 fit in 200 MB" "=40" "$(grep -c '^ok$' <<<"$answers")"
check "and the rest are told why" "=10" "$(grep -c '^account full$' <<<"$answers")"
one=$(q "select image_id from public.image_uploads where user_id = '$A' limit 1")
check "sending the same image again takes no more room" "=ok" "$(reserve "$A" "$one" 5242880)"
check "another account still has room" "=ok" "$(reserve "$B" "$(uuidgen | tr A-Z a-z)" 5242880)"
q "update public.image_uploads set reserved_at = now() - interval '9 days' where user_id = '$A'" >/dev/null
check "room comes back after 8 days" "=ok" "$(reserve "$A" "$(uuidgen | tr A-Z a-z)" 5242880)"
q "insert into public.image_uploads select gen_random_uuid(), '$B', 5242880 from generate_series(1, 1700)" >/dev/null
check "everything stops at 8 GB" "=store full" "$(reserve "$A" "$(uuidgen | tr A-Z a-z)" 5242880)"

check "start over removes images" "=0" "$(as "$A" "select public.reset_account_encryption()" >/dev/null; q "select count(*) from public.images where user_id = '$A'")"
check "sync can read the table" "=t" "$(q "select has_table_privilege('powersync_role','public.images','select') and exists (select 1 from pg_publication_tables where pubname='powersync' and tablename='images')")"

echo; if [[ $FAILED == 0 ]]; then echo "all passed"; else echo "$FAILED failed"; exit 1; fi
