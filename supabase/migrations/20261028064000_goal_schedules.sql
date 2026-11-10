begin;
create or replace function hopin_private.goal_occurs(g jsonb, d date) returns boolean
language plpgsql immutable set search_path='' as $$
declare start_day date := (g->>'date')::date; freq text := coalesce(g->>'recurrence',case when jsonb_array_length(g->'weekdays')=0 then 'ONCE' else 'WEEKLY' end);
 step integer := coalesce((g->>'interval')::integer,1); begin
 if d<start_day or (g->>'endDate' is not null and d>(g->>'endDate')::date) then return false; end if;
 return case freq
 when 'ONCE' then d=start_day
 when 'DAILY' then (d-start_day)%step=0
 when 'WEEKLY' then g->'weekdays' @> to_jsonb(extract(isodow from d)::integer)
 and (((d-extract(isodow from d)::integer+1)-(start_day-extract(isodow from start_day)::integer+1))/7)%step=0
 when 'MONTHLY' then extract(day from d)=extract(day from start_day)
 and ((extract(year from d)::integer-extract(year from start_day)::integer)*12+extract(month from d)::integer-extract(month from start_day)::integer)%step=0
 when 'YEARLY' then extract(month from d)=extract(month from start_day) and extract(day from d)=extract(day from start_day)
 and (extract(year from d)::integer-extract(year from start_day)::integer)%step=0
 else false end;
end $$;
create or replace function hopin_private.valid_goal(g jsonb) returns boolean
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
 if g ? 'recurrence' then
 if not (g ?& array['interval','reminderBefore','reminderEnabled']) then return false; end if;
 if g->>'recurrence' not in ('ONCE','DAILY','WEEKLY','MONTHLY','YEARLY')
 or coalesce((g->>'interval')::integer,0)<=0
 or (g->>'recurrence'='WEEKLY' and jsonb_array_length(g->'weekdays')=0)
 or coalesce((g->>'reminderBefore')::integer,-1)<0
 or jsonb_typeof(g->'reminderEnabled')<>'boolean'
 or (g->>'endDate' is not null and (g->>'endDate')::date < (g->>'date')::date) then return false; end if;
 end if;
 return true;
end $$;
create or replace function hopin_private.materialize(u uuid, through_date date) returns void
language plpgsql set search_path='' as $$
declare g record; d date; s timestamptz; o jsonb; begin
 for g in select id,data from public.goals where owner_id=u and not (data->>'paused')::boolean loop
 for d in select x::date from generate_series((g.data->>'date')::date,through_date,interval '1 day') x loop
 if hopin_private.goal_occurs(g.data,d) then
 s := (d+(g.data->>'time')::time) at time zone (g.data->>'zone');
 o := jsonb_build_object('id',g.id||':'||d,'goal',g.data,'date',d,'scheduled',s,
 'opens',s-make_interval(mins=>(g.data->>'before')::integer),
 'closes',s+make_interval(mins=>(g.data->>'after')::integer));
 insert into public.goal_occurrences values(u,g.id||':'||d,g.id,o) on conflict do nothing;
 end if;
 end loop;
 end loop;
end $$;

revoke all on all functions in schema hopin_private from public,anon,authenticated;
commit;
