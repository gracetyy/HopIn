-- Friend groups, request cancel, friend removal, and shared goal status.
-- Places, photos, and email stay out of published friend data.

begin;

create table public.hopin_friend_groups (
  id uuid primary key default gen_random_uuid(),
  name text not null,
  owner_id uuid not null references auth.users(id) on delete cascade,
  join_code text not null unique,
  created_at timestamptz not null default now(),
  check (char_length(name) between 1 and 40),
  check (join_code ~ '^[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{8}$')
);

create table public.hopin_friend_group_members (
  group_id uuid not null references public.hopin_friend_groups(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  primary key (group_id, user_id)
);

alter table public.hopin_friend_groups enable row level security;
alter table public.hopin_friend_group_members enable row level security;
revoke all on public.hopin_friend_groups, public.hopin_friend_group_members from public, anon, authenticated;

create or replace function public.hopin_create_friend_group(group_name text)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
  cleaned text := trim(group_name);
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
  loop
    attempt := attempt + 1;
    if attempt > 5 then raise exception 'Could not create the group'; end if;
    code := '';
    for index in 1..8 loop
      code := code || substr(alphabet, 1 + floor(random() * char_length(alphabet))::int, 1);
    end loop;
    exit when not exists (select 1 from public.hopin_friend_groups g where g.join_code = code);
  end loop;
  insert into public.hopin_friend_groups(name, owner_id, join_code)
  values (cleaned, me, code)
  returning id into new_id;
  insert into public.hopin_friend_group_members(group_id, user_id) values (new_id, me);
  return jsonb_build_object('id', new_id, 'name', cleaned, 'join_code', code);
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
  select * into chosen from public.hopin_friend_groups g where g.join_code = cleaned;
  if not found then raise exception 'No group uses that code'; end if;
  if exists (select 1 from public.hopin_friend_group_members m where m.group_id = chosen.id and m.user_id = me) then
    raise exception 'You are already in this group';
  end if;
  select count(*) into members from public.hopin_friend_group_members m where m.group_id = chosen.id;
  if members >= 8 then raise exception 'This group is full'; end if;
  if not exists (
    select 1 from public.hopin_friend_requests r
    where r.status = 'accepted'
      and ((r.requester = me and r.recipient = chosen.owner_id) or (r.requester = chosen.owner_id and r.recipient = me))
  ) then
    raise exception 'Join a group from a friend';
  end if;
  insert into public.hopin_friend_group_members(group_id, user_id) values (chosen.id, me);
  return jsonb_build_object('id', chosen.id, 'name', chosen.name, 'join_code', chosen.join_code);
end $$;

create or replace function public.hopin_cancel_friend_request(request_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
begin
  if me is null then raise exception 'Sign in required'; end if;
  delete from public.hopin_friend_requests r
  where r.id = request_id and r.requester = me and r.status = 'pending';
  if not found then raise exception 'Friend request is no longer available'; end if;
  return jsonb_build_object('cancelled', true);
end $$;

create or replace function public.hopin_remove_friend(friend_user_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
begin
  if me is null then raise exception 'Sign in required'; end if;
  delete from public.hopin_friend_requests r
  where r.status = 'accepted'
    and ((r.requester = me and r.recipient = friend_user_id) or (r.requester = friend_user_id and r.recipient = me));
  if not found then raise exception 'This user is no longer in your friends list'; end if;
  delete from public.hopin_friend_group_members m
  using public.hopin_friend_groups g
  where m.group_id = g.id
    and ((g.owner_id = me and m.user_id = friend_user_id) or (g.owner_id = friend_user_id and m.user_id = me));
  return jsonb_build_object('removed', true);
end $$;

create or replace function public.hopin_publish_friend_data(public_data jsonb)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
  goal jsonb;
  i int;
begin
  if me is null then raise exception 'Sign in required'; end if;
  if jsonb_typeof(public_data) <> 'object'
    or jsonb_typeof(public_data -> 'pets') <> 'array'
    or jsonb_typeof(public_data -> 'goals') <> 'array' then
    raise exception 'Invalid friend data';
  end if;
  for i in 0 .. jsonb_array_length(public_data -> 'goals') - 1 loop
    goal := (public_data -> 'goals') -> i;
    if jsonb_typeof(goal) <> 'object'
      or goal ?| array['place', 'photo', 'email', 'latitude', 'longitude', 'lat', 'lon'] then
      raise exception 'Invalid friend data';
    end if;
  end loop;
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
      'user_id', p.id, 'username', p.username,
      'display_name', coalesce(d.public_data ->> 'display_name', 'HopBunny'),
      'public_data', coalesce(d.public_data, '{"pets": [], "goals": []}'::jsonb)
    ) order by p.username), '[]'::jsonb)
    into friends
    from public.hopin_friend_requests r
    join public.profiles p on p.id = case when r.requester = me then r.recipient else r.requester end
    left join public.hopin_friend_public_data d on d.user_id = p.id
    where r.status = 'accepted' and (r.requester = me or r.recipient = me);
  select coalesce(jsonb_agg(jsonb_build_object(
      'id', r.id, 'status', r.status,
      'direction', case when r.recipient = me then 'incoming' else 'outgoing' end,
      'username', p.username
    ) order by r.created_at desc), '[]'::jsonb)
    into requests
    from public.hopin_friend_requests r
    join public.profiles p on p.id = case when r.recipient = me then r.requester else r.recipient end
    where r.status = 'pending' and (r.requester = me or r.recipient = me);
  select coalesce(jsonb_agg(jsonb_build_object(
      'id', g.id,
      'name', g.name,
      'join_code', g.join_code,
      'members', (
        select coalesce(jsonb_agg(p.username order by p.username), '[]'::jsonb)
        from public.hopin_friend_group_members m
        join public.profiles p on p.id = m.user_id
        where m.group_id = g.id
      )
    ) order by g.name), '[]'::jsonb)
    into groups
    from public.hopin_friend_groups g
    join public.hopin_friend_group_members mine on mine.group_id = g.id and mine.user_id = me;
  return jsonb_build_object('friends', friends, 'requests', requests, 'groups', groups);
end $$;

revoke all on function public.hopin_create_friend_group(text) from public, anon;
revoke all on function public.hopin_join_friend_group(text) from public, anon;
revoke all on function public.hopin_cancel_friend_request(uuid) from public, anon;
revoke all on function public.hopin_remove_friend(uuid) from public, anon;
revoke all on function public.hopin_publish_friend_data(jsonb) from public, anon;
revoke all on function public.hopin_friends_data() from public, anon;
grant execute on function public.hopin_create_friend_group(text) to authenticated;
grant execute on function public.hopin_join_friend_group(text) to authenticated;
grant execute on function public.hopin_cancel_friend_request(uuid) to authenticated;
grant execute on function public.hopin_remove_friend(uuid) to authenticated;
grant execute on function public.hopin_publish_friend_data(jsonb) to authenticated;
grant execute on function public.hopin_friends_data() to authenticated;

commit;
