#!/usr/bin/env bash
# Do the totals behind notes.casa/numbers add up, and can anyone else read them?
#
# Runs against the DEV stack only. The made-up accounts live inside one
# transaction that is rolled back, so nothing is left behind.
#
#   scripts/dev-backend.sh up
#   supabase functions serve --env-file supabase/functions/.env   (for part 2)
#   scripts/verify-product-totals.sh
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

fail=0
check() { if [[ "$2" == "$3" ]]; then echo "ok    $1"; else echo "FAIL  $1: expected $3, got $2"; fail=1; fi; }

result=$(docker exec -i supabase_db_notes psql -U postgres -qAt -v ON_ERROR_STOP=1 <<'SQL'
begin;
-- A clean slate, inside the transaction only.
delete from public.purged_accounts;
delete from auth.users;

create function pg_temp.person(n int, joined interval, seen interval, how text, notes int default 0) returns void language plpgsql as $$
declare uid uuid := ('00000000-0000-4000-8000-' || lpad(n::text, 12, '0'))::uuid;
begin
  insert into auth.users (id, email, created_at, last_sign_in_at)
    values (uid, 'person' || n || '@example.test', now() - joined, case when how = 'signin' then now() - seen else now() - joined end);
  if how = 'session' then
    insert into auth.sessions (id, user_id, created_at, updated_at) values (gen_random_uuid(), uid, now() - joined, now() - seen);
  end if;
  for i in 1..notes loop
    insert into public.notes (id, user_id, created_at, updated_at)
      values (gen_random_uuid(), uid, now() - joined, now() - case when how = 'note' then seen else joined end);
  end loop;
end $$;

-- Six joined 40 days ago: three kept going (one seen each way), three stopped.
select pg_temp.person(1, '40 days', '2 days',   'session', 6);
select pg_temp.person(2, '40 days', '3 hours',  'note',    1);
select pg_temp.person(3, '40 days', '5 days',   'signin',  0);
select pg_temp.person(4, '40 days', '20 days',  'session', 5);
select pg_temp.person(5, '40 days', '39 days',  'session', 0);
select pg_temp.person(6, '40 days', '30.5 days','session', 1);
-- Two joined 24 days ago: too few for a week of their own.
select pg_temp.person(7, '24 days', '1 day 1 hour', 'session', 0);
select pg_temp.person(8, '24 days', '24 days',      'session', 0);
-- One joined now, and one is waiting to be deleted.
select pg_temp.person(9, '1 hour', '1 hour', 'session', 1);
select pg_temp.person(10, '40 days', '1 hour', 'session', 9);
insert into public.account_deletions (user_id, purge_after) values ('00000000-0000-4000-8000-000000000010', now() + interval '30 days');
insert into public.purged_accounts (user_id) values (gen_random_uuid());

select public.product_totals();
rollback;
SQL
)
json=$(grep '^{' <<<"$result")
get() { node -e 'const t=JSON.parse(process.argv[1]);console.log(JSON.stringify(eval("t."+process.argv[2])))' "$json" "$1"; }

echo "1. The counts"
check "accounts, without the one leaving" "$(get accounts)" 9
check "wrote a synced note"      "$(get with_note)" 5
check "wrote five or more"       "$(get with_5_notes)" 2
check "active in a day"          "$(get active_1)" 2
check "active in 7 days"         "$(get active_7)" 5
check "active in 30 days"        "$(get active_30)" 7
check "quiet for two weeks"      "$(get quiet)" 4
check "joined 28+ days ago"      "$(get older_than_28)" 6
check "of those, still active"   "$(get stayed_28)" 3
check "leaving, and gone"        "$(get leaving),$(get deleted)" "1,1"
check "sign-ups by day add up"   "$(get 'signups && Object.values(t.signups).reduce((a,b)=>a+b,0)')" 10
check "a week of six is shown"   "$(get 'weeks[0].size'),$(get 'weeks[0].active')" "6,3"
check "a week of two is hidden"  "$(get 'weeks[1].size'),$(get 'weeks[1].active')" "null,null"
check "nothing about a person"   "$(grep -cE '@|[0-9a-f]{8}-[0-9a-f]{4}' <<<"$json" || true)" 0

echo "2. Who can read them"
# shellcheck disable=SC1091
url=$(sed -n 's/^EXPO_PUBLIC_SUPABASE_URL=//p' .env | tr -d '"')
anon=$(sed -n 's/^EXPO_PUBLIC_SUPABASE_ANON_KEY=//p' .env | tr -d '"')
secret=$(sed -n 's/^NUMBERS_SECRET=//p' supabase/functions/.env)
[[ "$url" == *127.0.0.1* || "$url" == *localhost* ]] || { echo "not the dev stack: $url"; exit 1; }
code() { curl -s -o /dev/null -w '%{http_code}' -X POST "$@"; }
fn="$url/functions/v1/product-totals"
check "no secret"                "$(code "$fn")" 403
check "wrong secret"             "$(code "$fn" -H 'x-numbers-secret: nope')" 403
check "empty secret"             "$(code "$fn" -H 'x-numbers-secret;')" 403
check "right secret"             "$(code "$fn" -H "x-numbers-secret: $secret")" 200
rpc=$(code "$url/rest/v1/rpc/product_totals" -H "apikey: $anon" -H "Authorization: Bearer $anon")
[[ "$rpc" =~ ^(401|403|404)$ ]] && echo "ok    straight to the database, signed out ($rpc)" || { echo "FAIL  signed out got $rpc"; fail=1; }
token=$(curl -s -X POST "$url/auth/v1/signup" -H "apikey: $anon" -H 'content-type: application/json' -d "{\"email\":\"totals-$RANDOM@example.test\",\"password\":\"$(openssl rand -hex 12)\"}")
jwt=$(node -pe 'JSON.parse(process.argv[1]).access_token' "$token"); uid=$(node -pe 'JSON.parse(process.argv[1]).user.id' "$token")
rpc=$(code "$url/rest/v1/rpc/product_totals" -H "apikey: $anon" -H "Authorization: Bearer $jwt")
[[ "$rpc" =~ ^(401|403|404)$ ]] && echo "ok    straight to the database, signed in ($rpc)" || { echo "FAIL  signed in got $rpc"; fail=1; }
docker exec supabase_db_notes psql -U postgres -qAt -c "delete from auth.users where id = '$uid'"
exit $fail
