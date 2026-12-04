-- Battery history for signed-in users: at most one sample per minute, kept for 30 days.

create table public.battery_history (
  battery_id uuid not null references public.batteries (id) on delete cascade,
  recorded_at timestamptz not null,
  soc smallint not null check (soc between 0 and 100),
  total_voltage real not null,
  current_amps real not null,
  power_watts real not null,
  cell_avg real not null,
  cell_high real not null,
  cell_low real not null,
  max_temp_c real not null,
  primary key (battery_id, recorded_at)
);

revoke all on public.battery_history from anon, authenticated;
-- No insert grant: samples only enter through save_battery_history, which enforces the limits.
grant select, delete on public.battery_history to authenticated;

alter table public.battery_history enable row level security;

create policy "members read history" on public.battery_history for select to authenticated
  using (private.can_view_battery(battery_id));
create policy "owner deletes history" on public.battery_history for delete to authenticated
  using (private.owns_battery(battery_id));

-- Stores a batch (the app queues samples while offline) and returns how many were new.
create function public.save_battery_history(p_battery uuid, p_samples jsonb) returns integer
language plpgsql security definer set search_path = '' as $$
declare
  inserted integer;
begin
  if not private.owns_battery(p_battery) then
    raise exception 'not_owner';
  end if;
  if jsonb_typeof(p_samples) is distinct from 'array' or jsonb_array_length(p_samples) > 1500 then
    raise exception 'invalid_samples';
  end if;
  insert into public.battery_history
    (battery_id, recorded_at, soc, total_voltage, current_amps, power_watts, cell_avg, cell_high, cell_low, max_temp_c)
  select p_battery, date_trunc('minute', s.recorded_at), s.soc, s.total_voltage, s.current_amps, s.power_watts,
         s.cell_avg, s.cell_high, s.cell_low, s.max_temp_c
  from jsonb_to_recordset(p_samples) as s(
    recorded_at timestamptz, soc smallint, total_voltage real, current_amps real, power_watts real,
    cell_avg real, cell_high real, cell_low real, max_temp_c real)
  where s.recorded_at between now() - interval '30 days' and now() + interval '5 minutes'
  on conflict (battery_id, recorded_at) do nothing; -- the first sample of each minute wins
  get diagnostics inserted = row_count;
  return inserted;
end;
$$;

-- Averages the window into a few hundred points so any range loads quickly. Runs with the caller's
-- rights, so row level security decides who sees what.
create function public.get_battery_history(p_battery uuid, p_hours integer, p_points integer default 480)
returns table (
  recorded_at timestamptz, soc real, total_voltage real, current_amps real, power_watts real,
  cell_avg real, cell_high real, cell_low real, max_temp_c real)
language sql stable security invoker set search_path = '' as $$
  with limits as (
    select least(greatest(p_hours, 1), 720) as hours, least(greatest(p_points, 10), 900) as points
  ), bucket as (
    select hours, greatest(60, ceil(hours * 3600.0 / points))::numeric as seconds from limits
  )
  select to_timestamp(floor(extract(epoch from h.recorded_at) / b.seconds) * b.seconds),
         avg(h.soc)::real, avg(h.total_voltage)::real, avg(h.current_amps)::real, avg(h.power_watts)::real,
         avg(h.cell_avg)::real, max(h.cell_high), min(h.cell_low), max(h.max_temp_c)
  from public.battery_history h
  cross join bucket b
  where h.battery_id = p_battery and h.recorded_at >= now() - make_interval(hours => b.hours)
  group by 1
  order by 1;
$$;

revoke execute on function
  public.save_battery_history(uuid, jsonb),
  public.get_battery_history(uuid, integer, integer)
from public, anon;
grant execute on function
  public.save_battery_history(uuid, jsonb),
  public.get_battery_history(uuid, integer, integer)
to authenticated;

-- The app is public: cap how many batteries one account can create so it cannot fill the database.
create or replace function public.register_battery(p_device_key text, p_name text) returns public.batteries
language plpgsql security definer set search_path = '' as $$
declare
  result public.batteries;
begin
  if auth.uid() is null then
    raise exception 'not_authenticated';
  end if;
  if not exists (select 1 from public.batteries b where b.owner_id = auth.uid() and b.device_key = p_device_key)
     and (select count(*) from public.batteries b where b.owner_id = auth.uid()) >= 10 then
    raise exception 'too_many_batteries';
  end if;
  insert into public.batteries (owner_id, device_key, name)
  values (auth.uid(), p_device_key, left(coalesce(nullif(trim(p_name), ''), 'BMS'), 60))
  on conflict (owner_id, device_key) do update set name = excluded.name
  returning * into result;
  return result;
end;
$$;

-- Retention, also for batteries that stopped reporting.
create extension if not exists pg_cron;
select cron.schedule(
  'purge-battery-history',
  '17 3 * * *',
  $cron$delete from public.battery_history where recorded_at < now() - interval '30 days'$cron$
);
