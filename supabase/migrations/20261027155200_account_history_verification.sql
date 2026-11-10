begin;
create table public.imported_history (
 owner_id uuid not null references auth.users(id) on delete cascade,
 occurrence_id text not null, data jsonb not null,
 primary key(owner_id,occurrence_id), check ((data->>'coins')::integer=0)
);
alter table public.imported_history enable row level security;
revoke all on public.imported_history from anon,authenticated;
grant select on public.imported_history to authenticated;
grant all on public.imported_history to service_role;
create policy owner_read on public.imported_history for select to authenticated using ((select auth.uid())=owner_id);
create table public.photo_assessments (
 owner_id uuid not null references auth.users(id) on delete cascade,
 occurrence_id text not null, photo_path text not null,
 verdict text not null check(verdict in ('ACCEPTED','REJECTED')),
 primary key(owner_id,occurrence_id,photo_path)
);
alter table public.photo_assessments enable row level security;
revoke all on public.photo_assessments from anon,authenticated;
grant select on public.photo_assessments to authenticated;
grant all on public.photo_assessments to service_role;
create policy owner_read on public.photo_assessments for select to authenticated using ((select auth.uid())=owner_id);

create or replace function hopin_private.snapshot(u uuid) returns jsonb language sql set search_path='' as $$
 select jsonb_build_object('version',1,'through','{}'::jsonb,
 'displayName',(select display_name from public.account_settings where owner_id=u),
 'goals',coalesce((select jsonb_agg(data order by id) from public.goals where owner_id=u),'[]'),
 'categories',coalesce((select jsonb_agg(data order by id) from public.goal_categories where owner_id=u),'[]'),
 'savedPlaces',coalesce((select jsonb_agg(data order by id) from public.saved_places where owner_id=u),'[]'),
 'occurrences',coalesce((select jsonb_agg(data order by data->>'scheduled') from public.goal_occurrences where owner_id=u),'[]'),
 'completions',coalesce((select jsonb_agg(data order by occurrence_id) from (
 select occurrence_id,data from public.goal_completions where owner_id=u
 union all select h.occurrence_id,h.data from public.imported_history h where h.owner_id=u
 and not exists(select 1 from public.goal_completions c where c.owner_id=u and c.occurrence_id=h.occurrence_id)
 ) history),'[]'));
$$;

create function public.hopin_import_legacy(snapshot jsonb) returns jsonb
language plpgsql security definer set search_path='' as $$
declare u uuid:=auth.uid(); x jsonb; p text; begin
 if u is null then raise exception 'Sign in required' using errcode='42501'; end if;
 perform pg_advisory_xact_lock(hashtextextended(u::text,0));
 perform public.hopin_sync();
 for x in select value from jsonb_array_elements(snapshot->'categories') loop
 insert into public.goal_categories values(u,x->>'id',x) on conflict do nothing;
 end loop;
 for x in select value from jsonb_array_elements(snapshot->'savedPlaces') loop
 insert into public.saved_places values(u,x->>'id',x) on conflict do nothing;
 end loop;
 for x in select value from jsonb_array_elements(snapshot->'goals') loop
 insert into public.goals values(u,x->>'id',x) on conflict do nothing;
 end loop;
 for x in select value from jsonb_array_elements(snapshot->'completions') loop
 p:=nullif(x->'evidence'->>'photo','');
 if p is not null and (p not like 'cloud:'||u::text||'/%' or not exists(select 1 from storage.objects where bucket_id='checkin-photos' and name=substring(p from 7))) then
 raise exception 'Private photo required'; end if;
 insert into public.imported_history values(u,x->'occurrence'->>'id',jsonb_set(x,'{coins}','0')) on conflict do nothing;
 end loop;
 update public.account_settings set legacy_imported=true where owner_id=u;
 perform hopin_private.materialize(u,current_date);
 return hopin_private.snapshot(u);
end $$;
revoke all on function public.hopin_import_legacy(jsonb) from public,anon;
grant execute on function public.hopin_import_legacy(jsonb) to authenticated;

-- Keep the deployed completion logic and extend its trusted AI lookup.
do $$ declare definition text; begin
 select pg_get_functiondef('public.hopin_complete(text,jsonb)'::regprocedure) into definition;
 definition:=replace(definition,
 'if (g->>''ai'')::boolean then issues:=issues||''"AI_UNAVAILABLE"''::jsonb; end if;',
 'if (g->>''ai'')::boolean then
   case (select verdict from public.photo_assessments where owner_id=u and photo_assessments.occurrence_id=hopin_complete.occurrence_id and photo_path=p)
   when ''ACCEPTED'' then null;
   when ''REJECTED'' then issues:=issues||''"AI_REJECTED"''::jsonb;
   else issues:=issues||''"AI_UNAVAILABLE"''::jsonb;
   end case;
 end if;');
 definition:=replace(definition,
 'e:=jsonb_set(e,''{verdict}'',to_jsonb(''NOT_REQUIRED''::text));',
 'e:=jsonb_set(e,''{verdict}'',to_jsonb(case when (g->>''ai'')::boolean then ''ACCEPTED'' else ''NOT_REQUIRED'' end));');
 execute definition;
end $$;
commit;
