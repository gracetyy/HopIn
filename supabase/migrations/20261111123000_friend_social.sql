-- Friends directory, public groups, shared check-ins, and group goals.
-- A check-in photo is stored only when the member included it in published activity.

begin;

alter table public.hopin_friend_groups
  add column if not exists description text not null default '',
  add column if not exists is_public boolean not null default false,
  add column if not exists goal_kind text,
  add column if not exists goal_title text,
  add column if not exists goal_target int,
  add column if not exists goal_start date,
  add column if not exists goal_end date;

alter table public.hopin_friend_groups drop constraint if exists hopin_friend_groups_description_length;
alter table public.hopin_friend_groups
  add constraint hopin_friend_groups_description_length check (char_length(description) <= 160);

create table if not exists public.hopin_group_messages (
  id uuid primary key default gen_random_uuid(),
  group_id uuid not null references public.hopin_friend_groups(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  body text not null,
  created_at timestamptz not null default now(),
  check (char_length(trim(body)) between 1 and 280)
);

create index if not exists hopin_group_messages_group_idx
  on public.hopin_group_messages(group_id, created_at desc);

create table if not exists public.hopin_shared_photos (
  owner_id uuid not null references auth.users(id) on delete cascade,
  object_path text not null,
  primary key (owner_id, object_path),
  check (object_path ~ '^[0-9a-f-]{36}/[0-9a-f-]{36}\.jpg$'),
  check (split_part(object_path, '/', 1) = owner_id::text)
);

alter table public.hopin_group_messages enable row level security;
alter table public.hopin_shared_photos enable row level security;
revoke all on public.hopin_group_messages, public.hopin_shared_photos from public, anon, authenticated;

create or replace function public.hopin_safe_int(value text)
returns int
language sql
immutable
as $$
  select case when value ~ '^[0-9]+$' then value::int else 0 end
$$;

create or replace function public.hopin_mutual_friend_count(me uuid, other uuid)
returns int
language sql
stable
security definer
set search_path = ''
as $$
  select count(*)::int
  from public.profiles person
  where person.id <> me and person.id <> other
    and exists (
      select 1 from public.hopin_friend_requests mine
      where mine.status = 'accepted'
        and ((mine.requester = me and mine.recipient = person.id) or (mine.requester = person.id and mine.recipient = me))
    )
    and exists (
      select 1 from public.hopin_friend_requests theirs
      where theirs.status = 'accepted'
        and ((theirs.requester = other and theirs.recipient = person.id) or (theirs.requester = person.id and theirs.recipient = other))
    );
$$;

create or replace function public.hopin_pet_preview(data jsonb)
returns jsonb
language sql
immutable
as $$
  select case
    when jsonb_typeof(data -> 'pet_details') = 'array' and jsonb_array_length(data -> 'pet_details') > 0 then data -> 'pet_details' -> 0
    when jsonb_typeof(data -> 'pets') = 'array' and jsonb_array_length(data -> 'pets') > 0 then jsonb_build_object('name', data -> 'pets' ->> 0)
    else null
  end
$$;

create or replace function public.hopin_today_status(data jsonb)
returns jsonb
language plpgsql
stable
as $$
declare
  goal jsonb;
  index int;
  chosen jsonb;
  rank int := 99;
  status text;
  this_rank int;
begin
  if data is null or jsonb_typeof(data -> 'goals') <> 'array' then
    return jsonb_build_object('status', 'unscheduled', 'title', '', 'time', '');
  end if;
  for index in 0 .. jsonb_array_length(data -> 'goals') - 1 loop
    goal := (data -> 'goals') -> index;
    status := coalesce(goal ->> 'status', '');
    this_rank := case status when 'missed' then 1 when 'available' then 2 when 'upcoming' then 3 when 'completed' then 4 else 99 end;
    if this_rank < rank then
      rank := this_rank;
      chosen := goal;
    end if;
  end loop;
  if chosen is null or rank = 99 then
    return jsonb_build_object('status', 'unscheduled', 'title', '', 'time', '');
  end if;
  return jsonb_build_object('status', coalesce(chosen ->> 'status', 'unscheduled'), 'title', coalesce(chosen ->> 'title', ''), 'time', coalesce(chosen ->> 'time', ''));
end $$;

create or replace function public.hopin_can_view_shared_photo(owner uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select auth.uid() is not null and (
    auth.uid() = owner
    or exists (
      select 1 from public.hopin_friend_requests request
      where request.status = 'accepted'
        and ((request.requester = auth.uid() and request.recipient = owner) or (request.requester = owner and request.recipient = auth.uid()))
    )
    or exists (
      select 1
      from public.hopin_friend_group_members mine
      join public.hopin_friend_group_members theirs on theirs.group_id = mine.group_id
      where mine.user_id = auth.uid() and theirs.user_id = owner
    )
  );
$$;

-- The storage policy runs as the signed-in user. That user has no privilege on
-- hopin_shared_photos, so a direct select from the policy aborts the download.
create or replace function public.hopin_shared_photo_visible(object_name text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1
    from public.hopin_shared_photos shared
    where shared.object_path = object_name
      and public.hopin_can_view_shared_photo(shared.owner_id)
  );
$$;

create or replace function public.hopin_publish_friend_data(public_data jsonb)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
  goal jsonb;
  activity jsonb;
  index int;
  photo text;
begin
  if me is null then raise exception 'Sign in required'; end if;
  if jsonb_typeof(public_data) <> 'object'
    or jsonb_typeof(public_data -> 'pets') <> 'array'
    or jsonb_typeof(public_data -> 'goals') <> 'array' then
    raise exception 'Invalid friend data';
  end if;
  for index in 0 .. jsonb_array_length(public_data -> 'goals') - 1 loop
    goal := (public_data -> 'goals') -> index;
    if jsonb_typeof(goal) <> 'object'
      or goal ?| array['place', 'photo', 'email', 'latitude', 'longitude', 'lat', 'lon'] then
      raise exception 'Invalid friend data';
    end if;
  end loop;
  if public_data ? 'activities' then
    if jsonb_typeof(public_data -> 'activities') <> 'array'
      or jsonb_array_length(public_data -> 'activities') > 20 then
      raise exception 'Invalid friend data';
    end if;
    for index in 0 .. jsonb_array_length(public_data -> 'activities') - 1 loop
      activity := (public_data -> 'activities') -> index;
      photo := coalesce(activity ->> 'photo', '');
      if jsonb_typeof(activity) <> 'object'
        or activity ?| array['place', 'email', 'latitude', 'longitude', 'lat', 'lon']
        or (photo <> '' and photo !~ ('^' || me::text || '/[0-9a-f-]{36}\.jpg$')) then
        raise exception 'Invalid friend data';
      end if;
    end loop;
    delete from public.hopin_shared_photos where owner_id = me;
    insert into public.hopin_shared_photos(owner_id, object_path)
    select distinct me, item ->> 'photo'
    from jsonb_array_elements(public_data -> 'activities') item
    where coalesce(item ->> 'photo', '') <> ''
    on conflict do nothing;
  end if;
  insert into public.hopin_friend_public_data(user_id, public_data, updated_at)
    values (me, public_data, now())
    on conflict (user_id) do update set public_data = excluded.public_data, updated_at = now();
  return jsonb_build_object('published', true);
end $$;

create or replace function public.hopin_friends_data()
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
  friends jsonb;
  requests jsonb;
  groups jsonb;
begin
  if me is null then raise exception 'Sign in required'; end if;
  select coalesce(jsonb_agg(jsonb_build_object(
      'user_id', person.id,
      'username', person.username,
      'display_name', coalesce(data.public_data ->> 'display_name', 'HopBunny'),
      'mutual', public.hopin_mutual_friend_count(me, person.id),
      'active_at', case when data.updated_at is null then '' else to_char(data.updated_at at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"') end,
      'public_data', coalesce(data.public_data, '{"pets": [], "goals": []}'::jsonb)
    ) order by person.username), '[]'::jsonb)
    into friends
    from public.hopin_friend_requests request
    join public.profiles person on person.id = case when request.requester = me then request.recipient else request.requester end
    left join public.hopin_friend_public_data data on data.user_id = person.id
    where request.status = 'accepted' and (request.requester = me or request.recipient = me);
  select coalesce(jsonb_agg(jsonb_build_object(
      'id', request.id,
      'status', request.status,
      'direction', case when request.recipient = me then 'incoming' else 'outgoing' end,
      'username', person.username,
      'display_name', coalesce(data.public_data ->> 'display_name', person.username),
      'mutual', public.hopin_mutual_friend_count(me, person.id),
      'pet', public.hopin_pet_preview(data.public_data)
    ) order by request.created_at desc), '[]'::jsonb)
    into requests
    from public.hopin_friend_requests request
    join public.profiles person on person.id = case when request.recipient = me then request.requester else request.recipient end
    left join public.hopin_friend_public_data data on data.user_id = person.id
    where request.status = 'pending' and (request.requester = me or request.recipient = me);
  select coalesce(jsonb_agg(jsonb_build_object(
      'id', grp.id,
      'name', grp.name,
      'join_code', grp.join_code,
      'description', grp.description,
      'is_public', grp.is_public,
      'owner_id', grp.owner_id,
      'member_count', (select count(*) from public.hopin_friend_group_members counted where counted.group_id = grp.id),
      'goal', case when grp.goal_kind is null then null else jsonb_build_object(
        'kind', grp.goal_kind,
        'title', coalesce(grp.goal_title, ''),
        'target', coalesce(grp.goal_target, 1),
        'start', coalesce(grp.goal_start::text, ''),
        'end', coalesce(grp.goal_end::text, '')
      ) end,
      'previews', (
        select coalesce(jsonb_agg(preview order by preview ->> 'username'), '[]'::jsonb)
        from (
          select jsonb_build_object(
            'user_id', person.id,
            'username', person.username,
            'display_name', coalesce(data.public_data ->> 'display_name', person.username),
            'pet', public.hopin_pet_preview(data.public_data)
          ) as preview
          from public.hopin_friend_group_members member
          join public.profiles person on person.id = member.user_id
          left join public.hopin_friend_public_data data on data.user_id = person.id
          where member.group_id = grp.id
          order by person.username
          limit 6
        ) listed
      )
    ) order by grp.name), '[]'::jsonb)
    into groups
    from public.hopin_friend_groups grp
    join public.hopin_friend_group_members mine on mine.group_id = grp.id and mine.user_id = me;
  return jsonb_build_object('friends', friends, 'requests', requests, 'groups', groups);
end $$;

drop function if exists public.hopin_create_friend_group(text);

create or replace function public.hopin_create_friend_group(group_name text, group_description text, make_public boolean)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
  cleaned text := trim(group_name);
  about text := trim(coalesce(group_description, ''));
  alphabet text := 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  code text := '';
  new_id uuid;
  attempt int := 0;
  index int;
begin
  if me is null then raise exception 'Sign in required'; end if;
  if cleaned is null or char_length(cleaned) < 1 or char_length(cleaned) > 40 then
    raise exception 'Enter a group name';
  end if;
  if char_length(about) > 160 then raise exception 'Group description is too long'; end if;
  loop
    attempt := attempt + 1;
    if attempt > 5 then raise exception 'Could not create the group'; end if;
    code := '';
    for index in 1..8 loop
      code := code || substr(alphabet, 1 + floor(random() * char_length(alphabet))::int, 1);
    end loop;
    exit when not exists (select 1 from public.hopin_friend_groups grp where grp.join_code = code);
  end loop;
  insert into public.hopin_friend_groups(name, owner_id, join_code, description, is_public)
  values (cleaned, me, code, about, coalesce(make_public, false))
  returning id into new_id;
  insert into public.hopin_friend_group_members(group_id, user_id) values (new_id, me);
  return jsonb_build_object('id', new_id, 'name', cleaned, 'join_code', code, 'description', about, 'is_public', coalesce(make_public, false));
end $$;

create or replace function public.hopin_join_friend_group(join_code text)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
  cleaned text := upper(trim(join_code));
  chosen public.hopin_friend_groups%rowtype;
  members int;
begin
  if me is null then raise exception 'Sign in required'; end if;
  select * into chosen from public.hopin_friend_groups grp where grp.join_code = cleaned;
  if not found then raise exception 'No group uses that code'; end if;
  if exists (select 1 from public.hopin_friend_group_members member where member.group_id = chosen.id and member.user_id = me) then
    raise exception 'You are already in this group';
  end if;
  select count(*) into members from public.hopin_friend_group_members member where member.group_id = chosen.id;
  if members >= (case when chosen.is_public then 150 else 8 end) then raise exception 'This group is full'; end if;
  if not chosen.is_public and not exists (
    select 1 from public.hopin_friend_requests request
    where request.status = 'accepted'
      and ((request.requester = me and request.recipient = chosen.owner_id) or (request.requester = chosen.owner_id and request.recipient = me))
  ) then
    raise exception 'Join a group from a friend';
  end if;
  insert into public.hopin_friend_group_members(group_id, user_id) values (chosen.id, me);
  return jsonb_build_object('id', chosen.id, 'name', chosen.name, 'join_code', chosen.join_code);
end $$;

create or replace function public.hopin_join_public_group(target_group uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
  chosen public.hopin_friend_groups%rowtype;
  members int;
begin
  if me is null then raise exception 'Sign in required'; end if;
  select * into chosen from public.hopin_friend_groups grp where grp.id = target_group;
  if not found or not chosen.is_public then raise exception 'No group uses that code'; end if;
  if exists (select 1 from public.hopin_friend_group_members member where member.group_id = chosen.id and member.user_id = me) then
    return jsonb_build_object('id', chosen.id, 'name', chosen.name, 'joined', true);
  end if;
  select count(*) into members from public.hopin_friend_group_members member where member.group_id = chosen.id;
  if members >= (case when chosen.is_public then 150 else 8 end) then raise exception 'This group is full'; end if;
  insert into public.hopin_friend_group_members(group_id, user_id) values (chosen.id, me);
  return jsonb_build_object('id', chosen.id, 'name', chosen.name, 'joined', true);
end $$;

create or replace function public.hopin_require_member(target_group uuid, me uuid)
returns public.hopin_friend_groups
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  chosen public.hopin_friend_groups%rowtype;
begin
  if me is null then raise exception 'Sign in required'; end if;
  select * into chosen from public.hopin_friend_groups grp where grp.id = target_group;
  if not found or not exists (
    select 1 from public.hopin_friend_group_members member where member.group_id = target_group and member.user_id = me
  ) then
    raise exception 'You are not in this group';
  end if;
  return chosen;
end $$;

create or replace function public.hopin_group_detail(target_group uuid)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
  chosen public.hopin_friend_groups%rowtype;
  members jsonb;
  messages jsonb;
begin
  chosen := public.hopin_require_member(target_group, me);
  select coalesce(jsonb_agg(jsonb_build_object(
      'user_id', person.id,
      'username', person.username,
      'display_name', coalesce(data.public_data ->> 'display_name', person.username),
      'owner', person.id = chosen.owner_id,
      'pet', public.hopin_pet_preview(data.public_data),
      'stats', jsonb_build_object(
        'check_ins', public.hopin_safe_int(data.public_data -> 'stats' ->> 'check_ins'),
        'streak', public.hopin_safe_int(data.public_data -> 'stats' ->> 'streak'),
        'coins', public.hopin_safe_int(data.public_data -> 'stats' ->> 'coins')
      ),
      'today', public.hopin_today_status(data.public_data),
      'activities', coalesce(data.public_data -> 'activities', '[]'::jsonb)
    ) order by person.username), '[]'::jsonb)
    into members
    from public.hopin_friend_group_members member
    join public.profiles person on person.id = member.user_id
    left join public.hopin_friend_public_data data on data.user_id = person.id
    where member.group_id = chosen.id;
  select coalesce(jsonb_agg(jsonb_build_object(
      'id', message.id,
      'user_id', message.user_id,
      'username', person.username,
      'display_name', coalesce(data.public_data ->> 'display_name', person.username),
      'body', message.body,
      'created_at', to_char(message.created_at at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"')
    ) order by message.created_at desc), '[]'::jsonb)
    into messages
    from (
      select * from public.hopin_group_messages message
      where message.group_id = chosen.id
      order by message.created_at desc
      limit 40
    ) message
    join public.profiles person on person.id = message.user_id
    left join public.hopin_friend_public_data data on data.user_id = person.id;
  return jsonb_build_object(
    'id', chosen.id,
    'name', chosen.name,
    'join_code', chosen.join_code,
    'description', chosen.description,
    'is_public', chosen.is_public,
    'owner_id', chosen.owner_id,
    'member_count', jsonb_array_length(members),
    'goal', case when chosen.goal_kind is null then null else jsonb_build_object(
      'kind', chosen.goal_kind,
      'title', coalesce(chosen.goal_title, ''),
      'target', coalesce(chosen.goal_target, 1),
      'start', coalesce(chosen.goal_start::text, ''),
      'end', coalesce(chosen.goal_end::text, '')
    ) end,
    'members', members,
    'messages', messages
  );
end $$;

create or replace function public.hopin_update_friend_group(target_group uuid, group_name text, group_description text, make_public boolean)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
  chosen public.hopin_friend_groups%rowtype;
  cleaned text := trim(group_name);
  about text := trim(coalesce(group_description, ''));
begin
  chosen := public.hopin_require_member(target_group, me);
  if chosen.owner_id <> me then raise exception 'Only the group owner can change this group'; end if;
  if cleaned is null or char_length(cleaned) < 1 or char_length(cleaned) > 40 then raise exception 'Enter a group name'; end if;
  if char_length(about) > 160 then raise exception 'Group description is too long'; end if;
  update public.hopin_friend_groups
    set name = cleaned, description = about, is_public = coalesce(make_public, false)
    where id = chosen.id;
  return jsonb_build_object('id', chosen.id, 'name', cleaned);
end $$;

create or replace function public.hopin_leave_friend_group(target_group uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
  chosen public.hopin_friend_groups%rowtype;
  successor uuid;
begin
  chosen := public.hopin_require_member(target_group, me);
  if chosen.owner_id = me then
    select member.user_id into successor
    from public.hopin_friend_group_members member
    where member.group_id = chosen.id and member.user_id <> me
    order by member.user_id
    limit 1;
    if successor is null then
      delete from public.hopin_friend_groups where id = chosen.id;
    else
      update public.hopin_friend_groups set owner_id = successor where id = chosen.id;
      delete from public.hopin_friend_group_members where group_id = chosen.id and user_id = me;
    end if;
  else
    delete from public.hopin_friend_group_members where group_id = chosen.id and user_id = me;
  end if;
  return jsonb_build_object('left', true);
end $$;

create or replace function public.hopin_disband_friend_group(target_group uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
  chosen public.hopin_friend_groups%rowtype;
begin
  chosen := public.hopin_require_member(target_group, me);
  if chosen.owner_id <> me then raise exception 'Only the group owner can disband this group'; end if;
  delete from public.hopin_friend_groups where id = chosen.id;
  return jsonb_build_object('disbanded', true);
end $$;

create or replace function public.hopin_remove_group_member(target_group uuid, member_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
  chosen public.hopin_friend_groups%rowtype;
begin
  chosen := public.hopin_require_member(target_group, me);
  if chosen.owner_id <> me then raise exception 'Only the group owner can remove a member'; end if;
  if member_id = me then raise exception 'You are not in this group'; end if;
  delete from public.hopin_friend_group_members member
  where member.group_id = chosen.id and member.user_id = member_id;
  if not found then raise exception 'You are not in this group'; end if;
  return jsonb_build_object('removed', true);
end $$;

create or replace function public.hopin_invite_to_group(target_group uuid, target_username text)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
  chosen public.hopin_friend_groups%rowtype;
  target uuid;
  members int;
begin
  chosen := public.hopin_require_member(target_group, me);
  select id into target from public.profiles where lower(username) = lower(trim(target_username));
  if target is null then raise exception 'No HopIn user has that username'; end if;
  if target = me then raise exception 'You cannot add yourself'; end if;
  if exists (select 1 from public.hopin_friend_group_members member where member.group_id = chosen.id and member.user_id = target) then
    raise exception 'That friend is already in the group';
  end if;
  if not exists (
    select 1 from public.hopin_friend_requests request
    where request.status = 'accepted'
      and ((request.requester = me and request.recipient = target) or (request.requester = target and request.recipient = me))
  ) then
    raise exception 'Invite a friend';
  end if;
  select count(*) into members from public.hopin_friend_group_members member where member.group_id = chosen.id;
  if members >= (case when chosen.is_public then 150 else 8 end) then raise exception 'This group is full'; end if;
  insert into public.hopin_friend_group_members(group_id, user_id) values (chosen.id, target);
  return jsonb_build_object('invited', true);
end $$;

create or replace function public.hopin_set_group_goal(target_group uuid, goal_kind text, goal_title text, goal_target int, goal_start date, goal_end date)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
  chosen public.hopin_friend_groups%rowtype;
  cleaned text := trim(coalesce(goal_title, ''));
begin
  chosen := public.hopin_require_member(target_group, me);
  if goal_kind not in ('week_tasks', 'check_in', 'streak') or char_length(cleaned) < 1 or char_length(cleaned) > 80 then
    raise exception 'Choose a group goal';
  end if;
  if goal_target is null or goal_target < 1 or goal_target > 100 or goal_end < goal_start then
    raise exception 'Choose a group goal';
  end if;
  update public.hopin_friend_groups as grp
    set goal_kind = hopin_set_group_goal.goal_kind,
        goal_title = cleaned,
        goal_target = hopin_set_group_goal.goal_target,
        goal_start = hopin_set_group_goal.goal_start,
        goal_end = hopin_set_group_goal.goal_end
    where grp.id = chosen.id;
  return jsonb_build_object('kind', goal_kind, 'title', cleaned, 'target', goal_target);
end $$;

create or replace function public.hopin_post_group_message(target_group uuid, message_body text)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
  chosen public.hopin_friend_groups%rowtype;
  cleaned text := trim(coalesce(message_body, ''));
  new_id uuid;
begin
  chosen := public.hopin_require_member(target_group, me);
  if char_length(cleaned) < 1 or char_length(cleaned) > 280 then raise exception 'Enter a message'; end if;
  insert into public.hopin_group_messages(group_id, user_id, body) values (chosen.id, me, cleaned) returning id into new_id;
  return jsonb_build_object('id', new_id);
end $$;

create or replace function public.hopin_search_people(query text)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
  cleaned text := replace(replace(lower(trim(coalesce(query, ''))), '%', ''), '_', '');
  people jsonb;
begin
  if me is null then raise exception 'Sign in required'; end if;
  select coalesce(jsonb_agg(matched.entry order by matched.entry ->> 'username'), '[]'::jsonb)
    into people
    from (
      select jsonb_build_object(
        'user_id', profile.id,
        'username', profile.username,
        'display_name', coalesce(data.public_data ->> 'display_name', profile.username),
        'mutual', public.hopin_mutual_friend_count(me, profile.id),
        'active_at', case when data.updated_at is null then '' else to_char(data.updated_at at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"') end,
        'streak', public.hopin_safe_int(data.public_data -> 'stats' ->> 'streak'),
        'pet', public.hopin_pet_preview(data.public_data),
        'relationship', case
          when exists (
            select 1 from public.hopin_friend_requests request
            where request.status = 'accepted'
              and ((request.requester = me and request.recipient = profile.id) or (request.requester = profile.id and request.recipient = me))
          ) then 'friends'
          when exists (
            select 1 from public.hopin_friend_requests request
            where request.status = 'pending' and request.requester = me and request.recipient = profile.id
          ) then 'outgoing'
          when exists (
            select 1 from public.hopin_friend_requests request
            where request.status = 'pending' and request.requester = profile.id and request.recipient = me
          ) then 'incoming'
          else 'none'
        end,
        'request_id', coalesce((
          select request.id::text from public.hopin_friend_requests request
          where request.status = 'pending'
            and ((request.requester = me and request.recipient = profile.id) or (request.requester = profile.id and request.recipient = me))
          limit 1
        ), '')
      ) as entry
      from public.profiles profile
      left join public.hopin_friend_public_data data on data.user_id = profile.id
      where profile.id <> me
        and (cleaned = '' or profile.username ilike '%' || cleaned || '%')
        and (
          cleaned <> ''
          or not exists (
            select 1 from public.hopin_friend_requests request
            where (request.requester = me and request.recipient = profile.id) or (request.requester = profile.id and request.recipient = me)
          )
        )
      order by profile.username
      limit case when cleaned = '' then 8 else 20 end
    ) matched;
  return jsonb_build_object('people', people);
end $$;

create or replace function public.hopin_search_groups(query text)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
  cleaned text := replace(replace(lower(trim(coalesce(query, ''))), '%', ''), '_', '');
  groups jsonb;
begin
  if me is null then raise exception 'Sign in required'; end if;
  select coalesce(jsonb_agg(matched.entry order by (matched.entry ->> 'member_count')::int desc, matched.entry ->> 'name'), '[]'::jsonb)
    into groups
    from (
      select jsonb_build_object(
        'id', grp.id,
        'name', grp.name,
        'description', grp.description,
        'is_public', true,
        'member_count', (select count(*) from public.hopin_friend_group_members member where member.group_id = grp.id),
        'joined', exists (select 1 from public.hopin_friend_group_members member where member.group_id = grp.id and member.user_id = me)
      ) as entry
      from public.hopin_friend_groups grp
      where grp.is_public
        and (cleaned = '' or lower(grp.name) ilike '%' || cleaned || '%')
      order by (select count(*) from public.hopin_friend_group_members member where member.group_id = grp.id) desc, grp.name
      limit 20
    ) matched;
  return jsonb_build_object('groups', groups);
end $$;

drop policy if exists hopin_shared_photo_read on storage.objects;
create policy hopin_shared_photo_read on storage.objects
for select to authenticated
using (
  bucket_id = 'checkin-photos'
  and public.hopin_shared_photo_visible(name)
);

revoke all on function public.hopin_safe_int(text) from public, anon, authenticated;
revoke all on function public.hopin_mutual_friend_count(uuid, uuid) from public, anon, authenticated;
revoke all on function public.hopin_pet_preview(jsonb) from public, anon, authenticated;
revoke all on function public.hopin_today_status(jsonb) from public, anon, authenticated;
revoke all on function public.hopin_require_member(uuid, uuid) from public, anon, authenticated;
revoke all on function public.hopin_can_view_shared_photo(uuid) from public, anon;
grant execute on function public.hopin_can_view_shared_photo(uuid) to authenticated;
revoke all on function public.hopin_shared_photo_visible(text) from public, anon;
grant execute on function public.hopin_shared_photo_visible(text) to authenticated;

revoke all on function public.hopin_create_friend_group(text, text, boolean) from public, anon;
revoke all on function public.hopin_join_public_group(uuid) from public, anon;
revoke all on function public.hopin_group_detail(uuid) from public, anon;
revoke all on function public.hopin_update_friend_group(uuid, text, text, boolean) from public, anon;
revoke all on function public.hopin_leave_friend_group(uuid) from public, anon;
revoke all on function public.hopin_disband_friend_group(uuid) from public, anon;
revoke all on function public.hopin_remove_group_member(uuid, uuid) from public, anon;
revoke all on function public.hopin_invite_to_group(uuid, text) from public, anon;
revoke all on function public.hopin_set_group_goal(uuid, text, text, int, date, date) from public, anon;
revoke all on function public.hopin_post_group_message(uuid, text) from public, anon;
revoke all on function public.hopin_search_people(text) from public, anon;
revoke all on function public.hopin_search_groups(text) from public, anon;

grant execute on function public.hopin_create_friend_group(text, text, boolean) to authenticated;
grant execute on function public.hopin_join_public_group(uuid) to authenticated;
grant execute on function public.hopin_group_detail(uuid) to authenticated;
grant execute on function public.hopin_update_friend_group(uuid, text, text, boolean) to authenticated;
grant execute on function public.hopin_leave_friend_group(uuid) to authenticated;
grant execute on function public.hopin_disband_friend_group(uuid) to authenticated;
grant execute on function public.hopin_remove_group_member(uuid, uuid) to authenticated;
grant execute on function public.hopin_invite_to_group(uuid, text) to authenticated;
grant execute on function public.hopin_set_group_goal(uuid, text, text, int, date, date) to authenticated;
grant execute on function public.hopin_post_group_message(uuid, text) to authenticated;
grant execute on function public.hopin_search_people(text) to authenticated;
grant execute on function public.hopin_search_groups(text) to authenticated;

commit;
