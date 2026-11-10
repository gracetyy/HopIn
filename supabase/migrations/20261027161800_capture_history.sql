begin;
-- Capture time is a device claim; eligibility uses the occurrence's capture window.
do $$ declare definition text; begin
 select pg_get_functiondef('public.hopin_complete(text,jsonb)'::regprocedure) into definition;
 definition:=replace(definition,' or captured>clock_timestamp()', '');
 execute definition;
end $$;

create or replace function hopin_private.snapshot(u uuid) returns jsonb language sql set search_path='' as $$
 select jsonb_build_object('version',1,'through','{}'::jsonb,
 'displayName',(select display_name from public.account_settings where owner_id=u),
 'goals',coalesce((select jsonb_agg(data order by id) from public.goals where owner_id=u),'[]'),
 'categories',coalesce((select jsonb_agg(data order by id) from public.goal_categories where owner_id=u),'[]'),
 'savedPlaces',coalesce((select jsonb_agg(data order by id) from public.saved_places where owner_id=u),'[]'),
 'occurrences',coalesce((select jsonb_agg(data order by data->>'scheduled') from (
 select o.data from public.goal_occurrences o where o.owner_id=u
 and not exists(select 1 from public.imported_history h where h.owner_id=u and h.occurrence_id=o.id
 and not exists(select 1 from public.goal_completions c where c.owner_id=u and c.occurrence_id=h.occurrence_id))
 union all select h.data->'occurrence' from public.imported_history h where h.owner_id=u
 and not exists(select 1 from public.goal_completions c where c.owner_id=u and c.occurrence_id=h.occurrence_id)
 ) occurrences),'[]'),
 'completions',coalesce((select jsonb_agg(data order by occurrence_id) from (
 select occurrence_id,data from public.goal_completions where owner_id=u
 union all select h.occurrence_id,h.data from public.imported_history h where h.owner_id=u
 and not exists(select 1 from public.goal_completions c where c.owner_id=u and c.occurrence_id=h.occurrence_id)
 ) history),'[]'));
$$;
commit;
