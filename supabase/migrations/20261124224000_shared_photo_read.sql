-- Let the owner and group members download a shared check-in photo.
-- Safe to run after 20261111123000_friend_social.sql, including when that file is already applied.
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

revoke all on function public.hopin_shared_photo_visible(text) from public, anon;
grant execute on function public.hopin_shared_photo_visible(text) to authenticated;

drop policy if exists hopin_shared_photo_read on storage.objects;
create policy hopin_shared_photo_read on storage.objects
for select to authenticated
using (
  bucket_id = 'checkin-photos'
  and public.hopin_shared_photo_visible(name)
);
