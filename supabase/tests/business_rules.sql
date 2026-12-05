-- End-to-end check of the sharing rules against a real database.
-- It ALWAYS ends with an exception, so nothing it creates is ever committed.
-- Success looks like:  ERROR ... ALL_CHECKS_PASSED
--   supabase db query --linked -f supabase/tests/business_rules.sql
do $$
declare
  owner_id uuid := gen_random_uuid();
  viewer_id uuid := gen_random_uuid();
  stranger_id uuid := gen_random_uuid();
  bat public.batteries;
  invite jsonb;
  delta jsonb;
  old_topic text;
  rows_seen integer;
  failed boolean;
  sample jsonb := '{"soc":50,"total_voltage":26.4,"current_amps":-3,"power_watts":-79,"cell_avg":3.3,"cell_high":3.31,"cell_low":3.29,"max_temp_c":30}';
begin
  insert into auth.users (id, email) values
    (owner_id, owner_id || '@test.invalid'),
    (viewer_id, viewer_id || '@test.invalid'),
    (stranger_id, stranger_id || '@test.invalid');
  assert (select count(*) from public.profiles where id in (owner_id, viewer_id, stranger_id)) = 3, 'profile trigger';

  perform set_config('role', 'authenticated', true);

  -- Owner registers, stores a reading and shows a QR.
  perform set_config('request.jwt.claims', json_build_object('sub', owner_id, 'role', 'authenticated')::text, true);
  bat := public.register_battery('AA:BB:CC:DD:EE:FF', 'Test pack');
  assert public.save_battery_state(bat.id, '{"soc": 50}'::jsonb) = bat.channel_key, 'save state returns channel';
  invite := public.create_battery_invite(bat.id);
  old_topic := 'battery:' || bat.channel_key;
  assert private.owns_channel(old_topic), 'owner publishes on own channel';

  failed := false;
  begin perform public.redeem_battery_invite(invite ->> 'token'); exception when others then failed := sqlerrm = 'own_battery'; end;
  assert failed, 'owner cannot redeem own invite';

  -- History: one sample per minute, nothing older than 30 days.
  assert public.save_battery_history(bat.id, jsonb_build_array(
      sample || jsonb_build_object('recorded_at', date_trunc('minute', now()) - interval '2 minutes'),
      sample || jsonb_build_object('recorded_at', date_trunc('minute', now()) - interval '2 minutes' + interval '20 seconds'),
      sample || jsonb_build_object('recorded_at', now() - interval '31 days'))) = 1, 'history limits';
  select count(*) into rows_seen from public.get_battery_history(bat.id, 24);
  assert rows_seen = 1, 'owner reads history';
  failed := false;
  begin insert into public.battery_history select * from public.battery_history; exception when insufficient_privilege then failed := true; end;
  assert failed, 'history only enters through the function';
  for i in 2..10 loop perform public.register_battery('device-' || i, 'x'); end loop;
  failed := false;
  begin perform public.register_battery('device-11', 'x'); exception when others then failed := sqlerrm = 'too_many_batteries'; end;
  assert failed, 'battery cap';
  perform public.register_battery('AA:BB:CC:DD:EE:FF', 'Test pack'); -- an existing one still works

  -- A stranger sees nothing and can do nothing.
  perform set_config('request.jwt.claims', json_build_object('sub', stranger_id, 'role', 'authenticated')::text, true);
  select count(*) into rows_seen from public.batteries;
  assert rows_seen = 0, 'stranger sees no batteries';
  select count(*) into rows_seen from public.battery_state;
  assert rows_seen = 0, 'stranger sees no readings';
  select count(*) into rows_seen from public.get_battery_history(bat.id, 24);
  assert rows_seen = 0, 'stranger sees no history';
  failed := false;
  begin perform public.save_battery_history(bat.id, '[]'::jsonb); exception when others then failed := sqlerrm = 'not_owner'; end;
  assert failed, 'stranger cannot write history';
  assert not private.can_join_channel(old_topic), 'stranger cannot join';
  failed := false;
  begin perform public.save_battery_state(bat.id, '{}'::jsonb); exception when others then failed := sqlerrm = 'not_owner'; end;
  assert failed, 'stranger cannot write state';
  failed := false;
  begin perform public.create_battery_invite(bat.id); exception when others then failed := sqlerrm = 'not_owner'; end;
  assert failed, 'stranger cannot invite';
  failed := false;
  begin select count(*) into rows_seen from public.battery_invites; exception when insufficient_privilege then failed := true; end;
  assert failed, 'invites are not readable';

  -- Viewer scans the QR.
  perform set_config('request.jwt.claims', json_build_object('sub', viewer_id, 'role', 'authenticated')::text, true);
  assert public.redeem_battery_invite(invite ->> 'token') = bat.id, 'redeem';
  select count(*) into rows_seen from public.list_shared_batteries();
  assert rows_seen = 1, 'viewer lists the shared battery';
  assert private.can_join_channel(old_topic), 'viewer joins';
  assert not private.owns_channel(old_topic), 'viewer cannot publish';
  select count(*) into rows_seen from public.get_battery_history(bat.id, 24);
  assert rows_seen = 1, 'viewer reads history';
  delete from public.battery_history where battery_id = bat.id;
  select count(*) into rows_seen from public.battery_history where battery_id = bat.id;
  assert rows_seen = 1, 'viewer cannot delete history';
  failed := false;
  begin perform public.save_battery_state(bat.id, '{}'::jsonb); exception when others then failed := sqlerrm = 'not_owner'; end;
  assert failed, 'viewer cannot write state';

  -- The same QR is dead for everybody else.
  perform set_config('request.jwt.claims', json_build_object('sub', stranger_id, 'role', 'authenticated')::text, true);
  failed := false;
  begin perform public.redeem_battery_invite(invite ->> 'token'); exception when others then failed := sqlerrm = 'invite_invalid'; end;
  assert failed, 'invite is single use';
  failed := false;
  begin perform public.revoke_battery_access(bat.id, viewer_id); exception when others then failed := sqlerrm = 'not_allowed'; end;
  assert failed, 'stranger cannot revoke';

  -- Delta readings. Slots 0, 1 and 62: mask = 1 + 2 + 2^62.
  perform set_config('request.jwt.claims', json_build_object('sub', owner_id, 'role', 'authenticated')::text, true);
  delta := public.push_battery_delta(bat.id, null, 4611686018427387907, '[26.4, -3.5, 7]'::jsonb, 10);
  assert (delta ->> 'version')::bigint = 1 and not (delta ->> 'resync')::boolean, 'first push';
  delta := public.push_battery_delta(bat.id, 1, 2, '[-4.0]'::jsonb, 10);
  assert (delta ->> 'version')::bigint = 2, 'delta push';
  delta := public.push_battery_delta(bat.id, 2, 0, '[]'::jsonb, 10);
  assert (delta ->> 'version')::bigint = 2, 'heartbeat keeps the version';
  delta := public.push_battery_delta(bat.id, 1, 2, '[-9.9]'::jsonb, 10);
  assert (delta ->> 'resync')::boolean, 'stale base asks for a whole reading';
  failed := false;
  begin perform public.push_battery_delta(bat.id, 2, 3, '[1]'::jsonb, 10); exception when others then failed := sqlerrm = 'bad_delta'; end;
  assert failed, 'values must match the mask';

  perform set_config('request.jwt.claims', json_build_object('sub', viewer_id, 'role', 'authenticated')::text, true);
  delta := public.pull_battery_delta(bat.id, 0);
  assert (delta ->> 'full')::boolean and (delta ->> 'mask')::bigint = 4611686018427387907
    and delta -> 'values' = '[26.4, -4.0, 7]'::jsonb, 'whole reading';
  delta := public.pull_battery_delta(bat.id, 1);
  assert (delta ->> 'mask')::bigint = 2 and delta -> 'values' = '[-4.0]'::jsonb, 'only what changed';
  delta := public.pull_battery_delta(bat.id, 2);
  assert (delta ->> 'mask')::bigint = 0, 'nothing new';
  delta := public.pull_battery_delta(bat.id, 99);
  assert (delta ->> 'full')::boolean, 'unknown version gets the whole reading';
  failed := false;
  begin perform public.push_battery_delta(bat.id, 2, 0, '[]'::jsonb, 10); exception when others then failed := sqlerrm = 'not_owner'; end;
  assert failed, 'viewer cannot push';
  failed := false;
  begin select count(*) into rows_seen from public.battery_live; exception when insufficient_privilege then failed := true; end;
  assert failed, 'live readings are only reachable through functions';

  perform set_config('request.jwt.claims', json_build_object('sub', stranger_id, 'role', 'authenticated')::text, true);
  failed := false;
  begin perform public.pull_battery_delta(bat.id, 0); exception when others then failed := sqlerrm = 'no_access'; end;
  assert failed, 'stranger cannot pull';

  perform set_config('request.jwt.claims', json_build_object('sub', owner_id, 'role', 'authenticated')::text, true);
  delta := public.push_battery_delta(bat.id, 2, 0, '[]'::jsonb, 10);
  assert (delta ->> 'viewers')::integer = 1, 'repeater sees who is watching';

  -- Owner revokes: access disappears and the channel rotates.
  perform set_config('request.jwt.claims', json_build_object('sub', owner_id, 'role', 'authenticated')::text, true);
  select count(*) into rows_seen from public.list_battery_viewers(bat.id);
  assert rows_seen = 1, 'owner lists viewers';
  perform public.revoke_battery_access(bat.id, viewer_id);
  assert (select channel_key from public.batteries where id = bat.id) <> bat.channel_key, 'channel rotated';
  assert not private.can_join_channel(old_topic), 'old topic is dead';

  perform set_config('request.jwt.claims', json_build_object('sub', viewer_id, 'role', 'authenticated')::text, true);
  select count(*) into rows_seen from public.batteries;
  assert rows_seen = 0, 'revoked viewer sees nothing';
  select count(*) into rows_seen from public.battery_history;
  assert rows_seen = 0, 'revoked viewer sees no history';
  failed := false;
  begin perform public.pull_battery_delta(bat.id, 0); exception when others then failed := sqlerrm = 'no_access'; end;
  assert failed, 'revoked viewer cannot pull';

  perform set_config('request.jwt.claims', json_build_object('sub', owner_id, 'role', 'authenticated')::text, true);
  delete from public.battery_history where battery_id = bat.id;
  select count(*) into rows_seen from public.battery_history where battery_id = bat.id;
  assert rows_seen = 0, 'owner deletes history';

  raise exception 'ALL_CHECKS_PASSED';
end;
$$;
