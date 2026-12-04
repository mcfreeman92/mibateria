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
  old_topic text;
  rows_seen integer;
  failed boolean;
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

  -- A stranger sees nothing and can do nothing.
  perform set_config('request.jwt.claims', json_build_object('sub', stranger_id, 'role', 'authenticated')::text, true);
  select count(*) into rows_seen from public.batteries;
  assert rows_seen = 0, 'stranger sees no batteries';
  select count(*) into rows_seen from public.battery_state;
  assert rows_seen = 0, 'stranger sees no readings';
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

  raise exception 'ALL_CHECKS_PASSED';
end;
$$;
