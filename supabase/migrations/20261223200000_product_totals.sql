-- =============================================================================
-- Product totals -- is Notes working, without watching anyone
--
-- One read-only function that answers with COUNTS. No table, no history, no
-- event log: it looks at what sync already has to hold, adds it up, and forgets.
-- notes.casa asks once a day and keeps the totals.
--
-- WHAT MUST NEVER BE ADDED HERE: an email, an id, a single account's dates, or
-- anything read from a title or body (they are ciphertext anyway). The test for
-- a new number is "if someone forced us to hand this over, would it say
-- anything about one person?"
--
-- That is also why sign-up weeks with fewer than 5 people come back as null: "1
-- of 1 people from the week of 7 December is still active" is about a person.
--
-- WHAT "ACTIVE" MEANS. Opening the app refreshes its sign-in, which moves
-- auth.sessions.updated_at. Signing out deletes the session, so the last
-- sign-in and the last note change are looked at too.
-- =============================================================================

create or replace function public.product_totals()
returns jsonb
language sql
stable
security definer
set search_path = ''
as $$
  with seen as (
    select
      u.id,
      u.created_at,
      greatest(
        u.created_at,
        u.last_sign_in_at,
        (select max(s.updated_at) from auth.sessions s where s.user_id = u.id),
        (select max(n.updated_at) from public.notes n where n.user_id = u.id)
      ) as last_seen,
      (select count(*) from public.notes n where n.user_id = u.id and not n.is_trashed) as notes
    from auth.users u
    -- An account waiting out its 30 days has already left.
    where not exists (select 1 from public.account_deletions d where d.user_id = u.id)
  ),
  weeks as (
    select
      date_trunc('week', created_at at time zone 'UTC')::date as week,
      count(*) as size,
      count(*) filter (where last_seen > now() - interval '7 days') as active
    from seen
    -- The newest sign-ups are all "active" by definition; a week says something
    -- only once everyone in it has had a week to stop.
    where created_at >= date_trunc('week', now() at time zone 'UTC') at time zone 'UTC' - interval '9 weeks'
      and created_at < date_trunc('week', now() at time zone 'UTC') at time zone 'UTC' - interval '1 week'
    group by 1
  ),
  days as (
    select (u.created_at at time zone 'UTC')::date as day, count(*) as joined
    from auth.users u
    where u.created_at > now() - interval '181 days'
    group by 1
  )
  select jsonb_build_object(
    'accounts',       count(*),
    'with_note',      count(*) filter (where notes >= 1),
    'with_5_notes',   count(*) filter (where notes >= 5),
    'active_1',       count(*) filter (where last_seen > now() - interval '1 day'),
    'active_7',       count(*) filter (where last_seen > now() - interval '7 days'),
    'active_30',      count(*) filter (where last_seen > now() - interval '30 days'),
    'quiet',          count(*) filter (where last_seen <= now() - interval '14 days'),
    'older_than_28',  count(*) filter (where created_at <= now() - interval '28 days'),
    'stayed_28',      count(*) filter (where created_at <= now() - interval '28 days'
                                         and last_seen > now() - interval '7 days'),
    'leaving',        (select count(*) from public.account_deletions),
    'deleted',        (select count(*) from public.purged_accounts),
    'signups',        coalesce((select jsonb_object_agg(day, joined) from days), '{}'::jsonb),
    'weeks',          coalesce((
                        select jsonb_agg(jsonb_build_object(
                          'week',   week,
                          'size',   case when size >= 5 then size end,
                          'active', case when size >= 5 then active end
                        ) order by week) from weeks), '[]'::jsonb)
  )
  from seen;
$$;

-- Functions in `public` are executable by everyone unless revoked, and
-- PostgREST exposes them as RPC endpoints. Only the Edge Function may call it.
revoke all on function public.product_totals() from public, anon, authenticated;
grant execute on function public.product_totals() to service_role;
