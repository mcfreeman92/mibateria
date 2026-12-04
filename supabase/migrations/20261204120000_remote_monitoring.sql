-- Remote battery monitoring: accounts, per-user settings, shared batteries, QR invites and
-- Realtime authorization. All writes that need rules go through functions; tables only grant what is
-- safe to do directly, and row level security backs every grant.

create schema if not exists private;
revoke all on schema private from public;
grant usage on schema private to authenticated;

-- ---------------------------------------------------------------------------------------------
-- Tables
-- ---------------------------------------------------------------------------------------------

create table public.profiles (
  id uuid primary key references auth.users (id) on delete cascade,
  display_name text not null default '' check (char_length(display_name) <= 60),
  created_at timestamptz not null default now()
);

-- Per-user preferences (theme, units, refresh) and alert limits, synced between devices.
create table public.user_settings (
  user_id uuid primary key default auth.uid() references auth.users (id) on delete cascade,
  preferences jsonb not null default '{}'::jsonb,
  alerts jsonb not null default '{}'::jsonb,
  updated_at timestamptz not null default now(),
  check (pg_column_size(preferences) + pg_column_size(alerts) <= 16384)
);

create table public.batteries (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  device_key text not null check (char_length(device_key) between 1 and 64),
  name text not null check (char_length(name) between 1 and 60),
  -- Names the Realtime topic. Rotated on revocation so a removed viewer stops receiving at once.
  channel_key uuid not null default gen_random_uuid() unique,
  created_at timestamptz not null default now(),
  unique (owner_id, device_key)
);

-- Only the latest reading, so a viewer sees something while the repeater is offline.
create table public.battery_state (
  battery_id uuid primary key references public.batteries (id) on delete cascade,
  payload jsonb not null check (pg_column_size(payload) <= 8192),
  recorded_at timestamptz not null default now()
);

create table public.battery_access (
  battery_id uuid not null references public.batteries (id) on delete cascade,
  viewer_id uuid not null references auth.users (id) on delete cascade,
  granted_at timestamptz not null default now(),
  primary key (battery_id, viewer_id)
);
create index battery_access_viewer_idx on public.battery_access (viewer_id);

-- The QR carries a random token; only its hash is stored. Single use, short lived.
create table public.battery_invites (
  id uuid primary key default gen_random_uuid(),
  battery_id uuid not null references public.batteries (id) on delete cascade,
  token_hash bytea not null unique,
  expires_at timestamptz not null,
  redeemed_at timestamptz,
  redeemed_by uuid references auth.users (id) on delete set null,
  created_at timestamptz not null default now()
);
create index battery_invites_battery_idx on public.battery_invites (battery_id);

-- ---------------------------------------------------------------------------------------------
-- Membership helpers. SECURITY DEFINER so policies can consult other tables without recursion.
-- ---------------------------------------------------------------------------------------------

create function private.owns_battery(p_battery uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (
    select 1 from public.batteries b
    where b.id = p_battery and b.owner_id = (select auth.uid())
  );
$$;

create function private.can_view_battery(p_battery uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select private.owns_battery(p_battery) or exists (
    select 1 from public.battery_access a
    where a.battery_id = p_battery and a.viewer_id = (select auth.uid())
  );
$$;

create function private.owns_channel(p_topic text) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (
    select 1 from public.batteries b
    where 'battery:' || b.channel_key::text = p_topic and b.owner_id = (select auth.uid())
  );
$$;

create function private.can_join_channel(p_topic text) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (
    select 1 from public.batteries b
    where 'battery:' || b.channel_key::text = p_topic and private.can_view_battery(b.id)
  );
$$;

create function private.handle_new_user() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  insert into public.profiles (id, display_name)
  values (
    new.id,
    left(coalesce(nullif(trim(new.raw_user_meta_data ->> 'display_name'), ''), split_part(coalesce(new.email, ''), '@', 1)), 60)
  )
  on conflict (id) do nothing;
  return new;
end;
$$;

create trigger on_auth_user_created
  after insert on auth.users
  for each row execute function private.handle_new_user();

create function private.touch_updated_at() returns trigger
language plpgsql set search_path = '' as $$
begin
  new.updated_at := now();
  return new;
end;
$$;

create trigger user_settings_touch
  before insert or update on public.user_settings
  for each row execute function private.touch_updated_at();

revoke execute on all functions in schema private from public;
grant execute on function
  private.owns_battery(uuid),
  private.can_view_battery(uuid),
  private.owns_channel(text),
  private.can_join_channel(text)
to authenticated;

-- ---------------------------------------------------------------------------------------------
-- Grants and row level security
-- ---------------------------------------------------------------------------------------------

revoke all on public.profiles, public.user_settings, public.batteries, public.battery_state,
  public.battery_access, public.battery_invites from anon, authenticated;

grant select, update (display_name) on public.profiles to authenticated;
grant select, insert, update on public.user_settings to authenticated;
grant select, delete, update (name) on public.batteries to authenticated;
grant select on public.battery_state to authenticated;
grant select on public.battery_access to authenticated;
-- battery_invites: no direct access at all.

alter table public.profiles enable row level security;
alter table public.user_settings enable row level security;
alter table public.batteries enable row level security;
alter table public.battery_state enable row level security;
alter table public.battery_access enable row level security;
alter table public.battery_invites enable row level security;

create policy "own profile read" on public.profiles for select to authenticated
  using (id = (select auth.uid()));
create policy "own profile update" on public.profiles for update to authenticated
  using (id = (select auth.uid())) with check (id = (select auth.uid()));

create policy "own settings read" on public.user_settings for select to authenticated
  using (user_id = (select auth.uid()));
create policy "own settings insert" on public.user_settings for insert to authenticated
  with check (user_id = (select auth.uid()));
create policy "own settings update" on public.user_settings for update to authenticated
  using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));

create policy "members read battery" on public.batteries for select to authenticated
  using (owner_id = (select auth.uid()) or private.can_view_battery(id));
create policy "owner renames battery" on public.batteries for update to authenticated
  using (owner_id = (select auth.uid())) with check (owner_id = (select auth.uid()));
create policy "owner deletes battery" on public.batteries for delete to authenticated
  using (owner_id = (select auth.uid()));

create policy "members read state" on public.battery_state for select to authenticated
  using (private.can_view_battery(battery_id));

create policy "viewer or owner read access" on public.battery_access for select to authenticated
  using (viewer_id = (select auth.uid()) or private.owns_battery(battery_id));

-- ---------------------------------------------------------------------------------------------
-- Business logic
-- ---------------------------------------------------------------------------------------------

-- Called by the repeater: creates the battery for this user, or returns the existing one.
create function public.register_battery(p_device_key text, p_name text) returns public.batteries
language plpgsql security definer set search_path = '' as $$
declare
  result public.batteries;
begin
  if auth.uid() is null then
    raise exception 'not_authenticated';
  end if;
  insert into public.batteries (owner_id, device_key, name)
  values (auth.uid(), p_device_key, left(coalesce(nullif(trim(p_name), ''), 'BMS'), 60))
  on conflict (owner_id, device_key) do update set name = excluded.name
  returning * into result;
  return result;
end;
$$;

-- Stores the latest reading and returns the current channel key, so the repeater notices rotations.
create function public.save_battery_state(p_battery uuid, p_payload jsonb) returns uuid
language plpgsql security definer set search_path = '' as $$
declare
  key uuid;
begin
  select b.channel_key into key from public.batteries b
  where b.id = p_battery and b.owner_id = auth.uid();
  if key is null then
    raise exception 'not_owner';
  end if;
  insert into public.battery_state (battery_id, payload, recorded_at)
  values (p_battery, p_payload, now())
  on conflict (battery_id) do update set payload = excluded.payload, recorded_at = excluded.recorded_at;
  return key;
end;
$$;

create function public.create_battery_invite(p_battery uuid, p_ttl_minutes integer default 10) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  new_token text := replace(gen_random_uuid()::text || gen_random_uuid()::text, '-', '');
  expiry timestamptz := now() + make_interval(mins => least(greatest(p_ttl_minutes, 1), 60));
begin
  if not private.owns_battery(p_battery) then
    raise exception 'not_owner';
  end if;
  -- One live QR per battery; showing a new one invalidates the previous.
  delete from public.battery_invites i
  where i.battery_id = p_battery and (i.redeemed_at is null or i.expires_at < now());
  insert into public.battery_invites (battery_id, token_hash, expires_at)
  values (p_battery, sha256(convert_to(new_token, 'UTF8')), expiry);
  return jsonb_build_object('token', new_token, 'expires_at', expiry);
end;
$$;

create function public.redeem_battery_invite(p_token text) returns uuid
language plpgsql security definer set search_path = '' as $$
declare
  target uuid;
begin
  if auth.uid() is null then
    raise exception 'not_authenticated';
  end if;
  -- The UPDATE locks the row, so two people scanning the same QR cannot both succeed.
  update public.battery_invites i
  set redeemed_at = now(), redeemed_by = auth.uid()
  where i.token_hash = sha256(convert_to(p_token, 'UTF8'))
    and i.redeemed_at is null
    and i.expires_at > now()
  returning i.battery_id into target;
  if target is null then
    raise exception 'invite_invalid';
  end if;
  if private.owns_battery(target) then
    raise exception 'own_battery'; -- rolls the redemption back
  end if;
  insert into public.battery_access (battery_id, viewer_id)
  values (target, auth.uid())
  on conflict do nothing;
  return target;
end;
$$;

-- The owner removes a viewer (and the channel key rotates), or a viewer leaves on their own.
create function public.revoke_battery_access(p_battery uuid, p_viewer uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare
  is_owner boolean := private.owns_battery(p_battery);
begin
  if not is_owner and p_viewer is distinct from auth.uid() then
    raise exception 'not_allowed';
  end if;
  delete from public.battery_access a where a.battery_id = p_battery and a.viewer_id = p_viewer;
  if found and is_owner then
    update public.batteries b set channel_key = gen_random_uuid() where b.id = p_battery;
  end if;
end;
$$;

create function public.list_battery_viewers(p_battery uuid)
returns table (viewer_id uuid, display_name text, granted_at timestamptz)
language sql stable security definer set search_path = '' as $$
  select a.viewer_id, coalesce(p.display_name, ''), a.granted_at
  from public.battery_access a
  left join public.profiles p on p.id = a.viewer_id
  where a.battery_id = p_battery and private.owns_battery(p_battery)
  order by a.granted_at;
$$;

create function public.list_shared_batteries()
returns table (battery_id uuid, name text, channel_key uuid, owner_name text, last_payload jsonb, last_seen timestamptz)
language sql stable security definer set search_path = '' as $$
  select b.id, b.name, b.channel_key, coalesce(p.display_name, ''), s.payload, s.recorded_at
  from public.battery_access a
  join public.batteries b on b.id = a.battery_id
  left join public.profiles p on p.id = b.owner_id
  left join public.battery_state s on s.battery_id = b.id
  where a.viewer_id = (select auth.uid())
  order by b.name;
$$;

revoke execute on function
  public.register_battery(text, text),
  public.save_battery_state(uuid, jsonb),
  public.create_battery_invite(uuid, integer),
  public.redeem_battery_invite(text),
  public.revoke_battery_access(uuid, uuid),
  public.list_battery_viewers(uuid),
  public.list_shared_batteries()
from public, anon;

grant execute on function
  public.register_battery(text, text),
  public.save_battery_state(uuid, jsonb),
  public.create_battery_invite(uuid, integer),
  public.redeem_battery_invite(text),
  public.revoke_battery_access(uuid, uuid),
  public.list_battery_viewers(uuid),
  public.list_shared_batteries()
to authenticated;

-- ---------------------------------------------------------------------------------------------
-- Realtime authorization for private channels "battery:<channel_key>"
-- ---------------------------------------------------------------------------------------------

create policy "battery members receive" on realtime.messages for select to authenticated
  using (
    realtime.messages.extension in ('broadcast', 'presence')
    and private.can_join_channel((select realtime.topic()))
  );

-- Only the owner may publish readings: a viewer cannot inject fake data.
create policy "battery owner publishes" on realtime.messages for insert to authenticated
  with check (
    realtime.messages.extension = 'broadcast'
    and private.owns_channel((select realtime.topic()))
  );

create policy "battery members announce presence" on realtime.messages for insert to authenticated
  with check (
    realtime.messages.extension = 'presence'
    and private.can_join_channel((select realtime.topic()))
  );
