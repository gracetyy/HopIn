-- Run after creating public.profiles and profiles_username_unique from the proposal.
-- A profile is reserved atomically with the Auth user, including before email confirmation.
create or replace function public.handle_new_hopin_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  requested_username text;
begin
  requested_username := lower(trim(new.raw_user_meta_data ->> 'username'));
  if requested_username is null or requested_username !~ '^[a-z][a-z0-9_]{2,19}$' then
    raise exception 'Invalid username' using errcode = '23514';
  end if;

  insert into public.profiles (id, username)
  values (new.id, requested_username);
  return new;
end;
$$;

drop trigger if exists on_hopin_auth_user_created on auth.users;
create trigger on_hopin_auth_user_created
after insert on auth.users
for each row execute function public.handle_new_hopin_user();

-- Check existing test accounts before relying on the trigger; it only handles new signups.
