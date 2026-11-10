begin;
insert into storage.buckets(id,name,public,allowed_mime_types)
values('avatars','avatars',false,array['image/jpeg'])
on conflict(id) do update set public=false,allowed_mime_types=excluded.allowed_mime_types;

create policy hopin_avatar_read on storage.objects for select to authenticated
using(bucket_id='avatars' and (storage.foldername(name))[1]=(select auth.uid())::text);
create policy hopin_avatar_insert on storage.objects for insert to authenticated
with check(bucket_id='avatars' and (storage.foldername(name))[1]=(select auth.uid())::text);
create policy hopin_avatar_delete on storage.objects for delete to authenticated
using(bucket_id='avatars' and (storage.foldername(name))[1]=(select auth.uid())::text);
commit;
