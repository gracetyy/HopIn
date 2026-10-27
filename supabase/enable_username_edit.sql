-- Run once in the Supabase SQL Editor after supabase/setup_auth.sql.
-- The profile username is the account's canonical name and login identifier.
alter table public.profiles enable row level security;

create unique index if not exists hopin_profiles_username_lower_unique
  on public.profiles (lower(username));

do $$
begin
  if not exists (
    select 1 from pg_constraint
    where conrelid = 'public.profiles'::regclass
      and conname = 'hopin_profiles_username_format'
  ) then
    alter table public.profiles add constraint hopin_profiles_username_format
      check (username is not null and username ~ '^[a-z][a-z0-9_]{2,19}$');
  end if;
end;
$$;

revoke update on public.profiles from public, anon, authenticated;
grant select (id, username) on public.profiles to authenticated;
grant update (username) on public.profiles to authenticated;

drop policy if exists hopin_select_own_profile on public.profiles;
create policy hopin_select_own_profile on public.profiles
  for select to authenticated
  using ((select auth.uid()) = id);

drop policy if exists hopin_update_own_username on public.profiles;
create policy hopin_update_own_username on public.profiles
  for update to authenticated
  using ((select auth.uid()) = id)
  with check ((select auth.uid()) = id);

-- A restrictive policy also limits any older permissive UPDATE policies.
drop policy if exists hopin_update_own_username_guard on public.profiles;
create policy hopin_update_own_username_guard on public.profiles
  as restrictive for update to authenticated
  using ((select auth.uid()) = id)
  with check ((select auth.uid()) = id);
