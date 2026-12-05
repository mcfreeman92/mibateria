-- Remote readings by polling: the repeater writes only the parameters that changed, and each viewer
-- asks for what changed since the version it already has.
--
-- A reading is a list of slots (the app defines what each one means) and bit i of a mask stands for
-- slot i. Only 63 bits are used so that a mask always fits a positive bigint.

create table public.battery_live (
  battery_id uuid primary key references public.batteries (id) on delete cascade,
  version bigint not null,
  slots jsonb not null check (pg_column_size(slots) <= 8192),
  slot_versions bigint[] not null, -- version in which each slot last changed
  interval_seconds smallint not null,
  written_at timestamptz not null default now()
);

-- Reachable only through the two functions below.
alter table public.battery_live enable row level security;
revoke all on public.battery_live from anon, authenticated;

-- Lets the repeater know whether somebody is watching.
alter table public.battery_access add column last_seen_at timestamptz;

-- Called by the repeater. p_base is the version its changes apply to, or null to send a whole reading.
-- If the stored version is another one, nothing is written and the answer asks for a whole reading.
-- An empty mask is the "still alive" signal.
create function public.push_battery_delta(
  p_battery uuid, p_base bigint, p_mask bigint, p_values jsonb, p_interval integer
) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  live public.battery_live;
  new_slots jsonb;
  new_versions bigint[];
  next_version bigint;
  taken integer := 0;
  watching integer;
begin
  if not private.owns_battery(p_battery) then
    raise exception 'not_owner';
  end if;
  if p_mask is null or p_mask < 0 or jsonb_typeof(p_values) is distinct from 'array' then
    raise exception 'bad_delta';
  end if;
  if jsonb_array_length(p_values) <>
     (select count(*) from generate_series(0, 62) i where p_mask & (1::bigint << i) <> 0) then
    raise exception 'bad_delta';
  end if;

  select count(*) into watching from public.battery_access a
  where a.battery_id = p_battery and a.last_seen_at > now() - interval '45 seconds';

  select * into live from public.battery_live l where l.battery_id = p_battery for update;

  if p_base is not null and live.version is distinct from p_base then
    return jsonb_build_object('version', coalesce(live.version, 0), 'resync', true, 'viewers', watching);
  end if;

  if p_base is null then
    next_version := coalesce(live.version, 0) + 1;
    new_slots := (select jsonb_agg('null'::jsonb) from generate_series(0, 62));
    new_versions := array_fill(next_version, array[63]);
  else
    next_version := live.version + (case when p_mask = 0 then 0 else 1 end);
    new_slots := live.slots;
    new_versions := live.slot_versions;
  end if;

  for i in 0..62 loop
    if p_mask & (1::bigint << i) <> 0 then
      new_slots := jsonb_set(new_slots, array[i::text], p_values -> taken);
      new_versions[i + 1] := next_version;
      taken := taken + 1;
    end if;
  end loop;

  insert into public.battery_live (battery_id, version, slots, slot_versions, interval_seconds, written_at)
  values (p_battery, next_version, new_slots, new_versions, least(greatest(p_interval, 10), 3600), now())
  on conflict (battery_id) do update set
    version = excluded.version,
    slots = excluded.slots,
    slot_versions = excluded.slot_versions,
    interval_seconds = excluded.interval_seconds,
    written_at = excluded.written_at;

  return jsonb_build_object('version', next_version, 'resync', false, 'viewers', watching);
end;
$$;

-- Called by a viewer (or the owner): the slots that changed after version p_since. With p_since = 0, or
-- a version the server does not know, it answers with the whole reading and "full": true.
create function public.pull_battery_delta(p_battery uuid, p_since bigint default 0) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  live public.battery_live;
  since bigint;
  changed_mask bigint := 0;
  changed_values jsonb := '[]'::jsonb;
begin
  if not private.can_view_battery(p_battery) then
    raise exception 'no_access';
  end if;

  -- Marks the viewer as present, writing at most every 20 seconds.
  update public.battery_access a set last_seen_at = now()
  where a.battery_id = p_battery and a.viewer_id = auth.uid()
    and (a.last_seen_at is null or a.last_seen_at < now() - interval '20 seconds');

  select * into live from public.battery_live l where l.battery_id = p_battery;
  if not found then
    return jsonb_build_object('version', 0);
  end if;

  since := case when p_since between 1 and live.version then p_since else 0 end;
  for i in 0..62 loop
    if live.slot_versions[i + 1] > since and (since > 0 or live.slots -> i <> 'null'::jsonb) then
      changed_mask := changed_mask | (1::bigint << i);
      changed_values := changed_values || jsonb_build_array(live.slots -> i);
    end if;
  end loop;

  return jsonb_build_object(
    'version', live.version,
    'full', since = 0,
    'mask', changed_mask,
    'values', changed_values,
    'age_ms', floor(extract(epoch from now() - live.written_at) * 1000)::bigint,
    'interval_seconds', live.interval_seconds
  );
end;
$$;

-- Same columns as before. For repeaters that use the new path, the last reading is {"slots": [...]}.
create or replace function public.list_shared_batteries()
returns table (battery_id uuid, name text, channel_key uuid, owner_name text, last_payload jsonb, last_seen timestamptz)
language sql stable security definer set search_path = '' as $$
  select b.id, b.name, b.channel_key, coalesce(p.display_name, ''),
    case when l.battery_id is null then s.payload else jsonb_build_object('slots', l.slots) end,
    coalesce(l.written_at, s.recorded_at)
  from public.battery_access a
  join public.batteries b on b.id = a.battery_id
  left join public.profiles p on p.id = b.owner_id
  left join public.battery_state s on s.battery_id = b.id
  left join public.battery_live l on l.battery_id = b.id
  where a.viewer_id = (select auth.uid())
  order by b.name;
$$;

revoke execute on function
  public.push_battery_delta(uuid, bigint, bigint, jsonb, integer),
  public.pull_battery_delta(uuid, bigint)
from public, anon;

grant execute on function
  public.push_battery_delta(uuid, bigint, bigint, jsonb, integer),
  public.pull_battery_delta(uuid, bigint)
to authenticated;
