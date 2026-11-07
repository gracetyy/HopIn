-- Run in the Supabase SQL Editor after setup_auth.sql and the profiles table exist.
-- Friend snapshots deliberately contain only a display name, pet names, and goal
-- titles/categories/schedules. Exact places, check-in evidence, photos and email
-- addresses are never published through this feature.

create table if not exists public.hopin_friend_requests (
  id uuid primary key default gen_random_uuid(),
  requester uuid not null references auth.users(id) on delete cascade,
  recipient uuid not null references auth.users(id) on delete cascade,
  status text not null default 'pending' check (status in ('pending', 'accepted', 'rejected')),
  created_at timestamptz not null default now(),
  unique (requester, recipient),
  check (requester <> recipient)
);

create table if not exists public.hopin_friend_public_data (
  user_id uuid primary key references auth.users(id) on delete cascade,
  public_data jsonb not null default '{"pets": [], "goals": []}'::jsonb,
  updated_at timestamptz not null default now()
);

alter table public.hopin_friend_requests enable row level security;
alter table public.hopin_friend_public_data enable row level security;
revoke all on public.hopin_friend_requests, public.hopin_friend_public_data from public, anon, authenticated;

create or replace function public.hopin_send_friend_request(target_username text)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
  me uuid := auth.uid();
  target uuid;
  existing public.hopin_friend_requests%rowtype;
begin
  if me is null then raise exception 'Sign in required'; end if;
  select id into target from public.profiles where lower(username) = lower(trim(target_username));
  if target is null then raise exception 'No HopIn user has that username'; end if;
  if target = me then raise exception 'You cannot add yourself'; end if;
  if exists (select 1 from public.hopin_friend_requests r where
      ((r.requester = me and r.recipient = target) or (r.requester = target and r.recipient = me)) and r.status = 'accepted') then
    raise exception 'You are already friends';
  end if;
  select * into existing from public.hopin_friend_requests r
    where r.requester = target and r.recipient = me and r.status = 'pending';
  if found then raise exception 'This user already sent you a request'; end if;
  insert into public.hopin_friend_requests as current_request(requester, recipient) values (me, target)
    on conflict (requester, recipient) do update set status = 'pending', created_at = now()
    where current_request.status = 'rejected';
  if not found then raise exception 'A request is already pending'; end if;
  return jsonb_build_object('sent', true);
end $$;

create or replace function public.hopin_respond_friend_request(request_id uuid, accept_request boolean)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
  me uuid := auth.uid();
begin
  update public.hopin_friend_requests set status = case when accept_request then 'accepted' else 'rejected' end
    where id = request_id and recipient = me and status = 'pending';
  if not found then raise exception 'Friend request is no longer available'; end if;
  return jsonb_build_object('updated', true);
end $$;

create or replace function public.hopin_publish_friend_data(public_data jsonb)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare me uuid := auth.uid();
begin
  if me is null then raise exception 'Sign in required'; end if;
  if jsonb_typeof(public_data) <> 'object'
    or jsonb_typeof(public_data -> 'pets') <> 'array'
    or jsonb_typeof(public_data -> 'goals') <> 'array' then raise exception 'Invalid friend data'; end if;
  insert into public.hopin_friend_public_data(user_id, public_data, updated_at)
    values (me, public_data, now())
    on conflict (user_id) do update set public_data = excluded.public_data, updated_at = now();
  return jsonb_build_object('published', true);
end $$;

create or replace function public.hopin_friends_data()
returns jsonb language plpgsql stable security definer set search_path = '' as $$
declare
  me uuid := auth.uid();
  friends jsonb;
  requests jsonb;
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
  return jsonb_build_object('friends', friends, 'requests', requests);
end $$;

revoke all on function public.hopin_send_friend_request(text) from public, anon;
revoke all on function public.hopin_respond_friend_request(uuid, boolean) from public, anon;
revoke all on function public.hopin_publish_friend_data(jsonb) from public, anon;
revoke all on function public.hopin_friends_data() from public, anon;
grant execute on function public.hopin_send_friend_request(text) to authenticated;
grant execute on function public.hopin_respond_friend_request(uuid, boolean) to authenticated;
grant execute on function public.hopin_publish_friend_data(jsonb) to authenticated;
grant execute on function public.hopin_friends_data() to authenticated;
