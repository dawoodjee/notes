-- =============================================================================
-- Stage 4b -- images.
--
-- One small row per image, synced like a note. The picture is NOT here: it is an
-- encrypted file that goes from device to device through a store that deletes it
-- after 7 days (supabase/functions/images).
--
-- WHAT THE SERVER LEARNS: how many images an account has, their sizes and times.
-- Never the picture, its type, or which note shows it.
-- =============================================================================

create table public.images (
  id uuid primary key,
  user_id uuid not null references auth.users (id) on delete cascade,
  -- The image's own key, encrypted with the account's: an enc:v1 envelope, like
  -- folders.name. Without this check a bug could store the bare key.
  key text not null check (key like 'enc:v1:%' and length(key) <= 400),
  bytes integer not null check (bytes between 1 and 5242880),
  created_at timestamptz not null default now(),
  -- When the file last reached the store. Only the function writes it, after
  -- asking the store, because every other device acts on it.
  sent_at timestamptz,
  -- A device needs the file and the 7 days are over. Cleared when it is sent.
  wanted_at timestamptz,
  -- When a phone or tablet first held the file. Until then only browsers do, and
  -- a browser may clear its storage, so the app says so beside the image.
  saved_at timestamptz
);

alter table public.images enable row level security;

create policy "owners read their images"
  on public.images for select using (auth.uid() = user_id);
create policy "owners insert their images"
  on public.images for insert with check (auth.uid() = user_id);
create policy "owners update their images"
  on public.images for update using (auth.uid() = user_id) with check (auth.uid() = user_id);

-- Column by column, which is what keeps sent_at the function's. No delete: a
-- device that was away for months may still hold a note that shows the image, and
-- the row has the only copy of its key. "Start over" and account deletion remove
-- rows below and by the cascade above.
grant select on public.images to authenticated;
grant insert (id, user_id, key, bytes, created_at, wanted_at, saved_at) on public.images to authenticated;
grant update (key, wanted_at, saved_at) on public.images to authenticated;
grant select, update on public.images to service_role;

alter publication powersync add table public.images;
grant select on public.images to powersync_role;

-- -----------------------------------------------------------------------------
-- Room in the store. Server-only, never synced.
--
-- One row per image sent in the last 8 days: the store's 7, and one more because
-- it deletes within a day of the date. No foreign key, on purpose: after an
-- account or image is deleted its file still takes room until the store removes it.
-- -----------------------------------------------------------------------------
create table public.image_uploads (
  image_id uuid primary key,
  user_id uuid not null,
  bytes integer not null check (bytes between 1 and 5242880),
  reserved_at timestamptz not null default now()
);
create index image_uploads_user on public.image_uploads (user_id);

alter table public.image_uploads enable row level security;
grant select on public.image_uploads to service_role;

-- 200 MB waiting for one account, 8 GB in all: the free store holds 10 GB and
-- has no spending cap. The lock makes requests take turns, or two at once could
-- each see room for one.
create function public.reserve_image_upload(p_user uuid, p_image uuid, p_bytes integer)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  mine bigint;
  everyone bigint;
begin
  perform pg_advisory_xact_lock(hashtext('image_uploads'));
  delete from public.image_uploads where reserved_at < now() - interval '8 days';

  -- Sending the same image again replaces its file, so its old size doesn't count.
  select coalesce(sum(bytes) filter (where user_id = p_user), 0), coalesce(sum(bytes), 0)
    into mine, everyone
    from public.image_uploads where image_id <> p_image;

  if mine + p_bytes > 200 * 1024 * 1024 then return 'account full'; end if;
  if everyone + p_bytes > 8::bigint * 1024 * 1024 * 1024 then return 'store full'; end if;

  insert into public.image_uploads (image_id, user_id, bytes) values (p_image, p_user, p_bytes)
  on conflict (image_id) do update
    set user_id = excluded.user_id, bytes = excluded.bytes, reserved_at = now();
  return 'ok';
end;
$$;

revoke all on function public.reserve_image_upload(uuid, uuid, integer) from public, anon, authenticated;
grant execute on function public.reserve_image_upload(uuid, uuid, integer) to service_role;

-- -----------------------------------------------------------------------------
-- "Start over" also removes images: their keys are under the key being deleted.
-- Otherwise unchanged from 20261208120000_recovery_options.sql.
-- -----------------------------------------------------------------------------
create or replace function public.reset_account_encryption()
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
  if auth.uid() is null then
    raise exception 'not signed in' using errcode = '42501';
  end if;

  delete from public.notes where user_id = auth.uid();
  delete from public.folders where user_id = auth.uid();
  delete from public.images where user_id = auth.uid();
  delete from public.device_links where user_id = auth.uid();
  delete from public.user_keys where user_id = auth.uid();
end;
$$;

revoke all on function public.reset_account_encryption() from public, anon;
grant execute on function public.reset_account_encryption() to authenticated;
