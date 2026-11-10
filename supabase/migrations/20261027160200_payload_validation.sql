begin;
create function hopin_private.valid_place(p jsonb) returns boolean
language sql immutable set search_path='' as $$
 select coalesce(p ?& array['name','lat','lon','radius']
 and length(trim(p->>'name'))>0
 and (p->>'lat')::double precision between -90 and 90
 and (p->>'lon')::double precision between -180 and 180
 and (p->>'radius')::integer>0,false);
$$;
create function hopin_private.valid_goal(g jsonb) returns boolean
language plpgsql stable set search_path='' as $$
declare weekday jsonb; begin
 if not coalesce(g ?& array['id','title','category','place','date','time','zone','weekdays','before','after','photo','ai','paused']
 and length(trim(g->>'id'))>0 and length(trim(g->>'title'))>0
 and length(trim(g->'category'->>'id'))>0 and length(trim(g->'category'->>'name'))>0
 and hopin_private.valid_place(g->'place')
 and (g->>'before')::integer>=0 and (g->>'after')::integer>=0
 and (g->>'before')::integer+(g->>'after')::integer>0
 and jsonb_typeof(g->'photo')='boolean' and jsonb_typeof(g->'ai')='boolean'
 and jsonb_typeof(g->'paused')='boolean' and jsonb_typeof(g->'weekdays')='array'
 and (not (g->>'ai')::boolean or (g->>'photo')::boolean),false) then return false; end if;
 perform (g->>'date')::date;
 perform (g->>'time')::time;
 perform ((g->>'date')::date+(g->>'time')::time) at time zone (g->>'zone');
 for weekday in select value from jsonb_array_elements(g->'weekdays') loop
 if weekday::text not in ('1','2','3','4','5','6','7') then return false; end if;
 end loop;
 return true;
end $$;
alter table public.goals add constraint valid_goal_payload check(hopin_private.valid_goal(data));
alter table public.saved_places add constraint valid_saved_place check(data->>'id'=id and hopin_private.valid_place(data->'place'));
alter table public.goal_categories add constraint valid_category check(coalesce(data->>'id'=id and length(trim(id))>0 and length(trim(data->>'name'))>0,false));

alter table public.photo_assessments add column occurrence_data jsonb;
do $$ declare definition text; begin
 select pg_get_functiondef('public.hopin_complete(text,jsonb)'::regprocedure) into definition;
 definition:=replace(definition,'and photo_path=p)', 'and photo_path=p and occurrence_data=o)');
 execute definition;
end $$;
revoke all on all functions in schema hopin_private from public,anon,authenticated;
commit;
