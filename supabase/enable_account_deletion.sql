-- Run in the Supabase SQL Editor before deploying delete-account.
-- Deleting an Auth user must also delete that user's public profile.
do $$
declare
  profile_id_column smallint;
  existing_fk text;
begin
  select attnum into profile_id_column
  from pg_attribute
  where attrelid = 'public.profiles'::regclass
    and attname = 'id'
    and not attisdropped;

  if profile_id_column is null then
    raise exception 'public.profiles.id does not exist';
  end if;

  for existing_fk in
    select conname from pg_constraint
    where conrelid = 'public.profiles'::regclass
      and confrelid = 'auth.users'::regclass
      and contype = 'f'
      and conkey = array[profile_id_column]
  loop
    execute format('alter table public.profiles drop constraint %I', existing_fk);
  end loop;

  alter table public.profiles
    add constraint hopin_profiles_auth_user_fk
    foreign key (id) references auth.users(id) on delete cascade;
end;
$$;
