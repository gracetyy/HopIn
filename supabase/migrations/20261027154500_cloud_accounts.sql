begin;
create schema if not exists hopin_private;
revoke all on schema hopin_private from public, anon, authenticated;

create table public.account_settings (
 owner_id uuid primary key references auth.users(id) on delete cascade,
 display_name text not null default 'HopBunny', legacy_imported boolean not null default false
);
create table public.goal_categories (
 owner_id uuid not null references auth.users(id) on delete cascade,
 id text not null, data jsonb not null, primary key(owner_id,id)
);
create table public.saved_places (
 owner_id uuid not null references auth.users(id) on delete cascade,
 id text not null, data jsonb not null, primary key(owner_id,id)
);
create table public.goals (
 owner_id uuid not null references auth.users(id) on delete cascade,
 id text not null, data jsonb not null, primary key(owner_id,id),
 check (data->>'id'=id), check (length(trim(data->>'title'))>0),
 check ((data->'place'->>'lat')::double precision between -90 and 90),
 check ((data->'place'->>'lon')::double precision between -180 and 180),
 check ((data->'place'->>'radius')::integer>0),
 check ((data->>'before')::integer>=0 and (data->>'after')::integer>=0),
 check ((data->>'before')::integer+(data->>'after')::integer>0),
 check (not (data->>'ai')::boolean or (data->>'photo')::boolean)
);
create table public.goal_occurrences (
 owner_id uuid not null references auth.users(id) on delete cascade,
 id text not null, goal_id text not null, data jsonb not null,
 primary key(owner_id,id), foreign key(owner_id,goal_id) references public.goals(owner_id,id) on delete cascade
);
create table public.goal_completions (
 owner_id uuid not null references auth.users(id) on delete cascade,
 occurrence_id text not null, data jsonb not null,
 primary key(owner_id,occurrence_id),
 foreign key(owner_id,occurrence_id) references public.goal_occurrences(owner_id,id) on delete cascade
);
create table public.reward_ledger (
 owner_id uuid not null references auth.users(id) on delete cascade,
 occurrence_id text not null, coins integer not null check(coins=1),
 created_at timestamptz not null default now(), primary key(owner_id,occurrence_id),
 foreign key(owner_id,occurrence_id) references public.goal_completions(owner_id,occurrence_id) on delete cascade
);
create index goal_occurrences_goal on public.goal_occurrences(owner_id,goal_id);
do $$ declare t text; begin
 foreach t in array array['account_settings','goal_categories','saved_places','goals','goal_occurrences','goal_completions','reward_ledger'] loop
 execute format('alter table public.%I enable row level security',t);
 execute format('revoke all on public.%I from anon,authenticated',t);
 execute format('grant select on public.%I to authenticated',t);
 execute format('grant all on public.%I to service_role',t);
 execute format('create policy owner_read on public.%I for select to authenticated using ((select auth.uid())=owner_id)',t);
 end loop;
end $$;

-- Caller identity and the account lock are established by the public RPCs.
create function hopin_private.materialize(u uuid, through_date date) returns void
language plpgsql set search_path='' as $$
declare g record; d date; s timestamptz; o jsonb; begin
 for g in select id,data from public.goals where owner_id=u and not (data->>'paused')::boolean loop
 for d in select x::date from generate_series((g.data->>'date')::date,through_date,interval '1 day') x loop
 if (jsonb_array_length(g.data->'weekdays')=0 and d=(g.data->>'date')::date)
 or g.data->'weekdays' @> to_jsonb(extract(isodow from d)::integer) then
 s := (d+(g.data->>'time')::time) at time zone (g.data->>'zone');
 o := jsonb_build_object('id',g.id||':'||d,'goal',g.data,'date',d,'scheduled',s,
 'opens',s-make_interval(mins=>(g.data->>'before')::integer),
 'closes',s+make_interval(mins=>(g.data->>'after')::integer));
 insert into public.goal_occurrences values(u,g.id||':'||d,g.id,o) on conflict do nothing;
 end if;
 end loop;
 end loop;
end $$;

create function hopin_private.snapshot(u uuid) returns jsonb language sql set search_path='' as $$
 select jsonb_build_object('version',1,'through','{}'::jsonb,
 'displayName',(select display_name from public.account_settings where owner_id=u),
 'goals',coalesce((select jsonb_agg(data order by id) from public.goals where owner_id=u),'[]'),
 'categories',coalesce((select jsonb_agg(data order by id) from public.goal_categories where owner_id=u),'[]'),
 'savedPlaces',coalesce((select jsonb_agg(data order by id) from public.saved_places where owner_id=u),'[]'),
 'occurrences',coalesce((select jsonb_agg(data order by data->>'scheduled') from public.goal_occurrences where owner_id=u),'[]'),
 'completions',coalesce((select jsonb_agg(data order by occurrence_id) from public.goal_completions where owner_id=u),'[]'));
$$;

create function public.hopin_sync(operation text default 'refresh', item jsonb default '{}', through_date date default current_date)
returns jsonb language plpgsql security definer set search_path='' as $$
declare u uuid := auth.uid(); g record; old jsonb; replacement jsonb; today date; begin
 if u is null then raise exception 'Sign in required' using errcode='42501'; end if;
 perform pg_advisory_xact_lock(hashtextextended(u::text,0));
 insert into public.account_settings(owner_id) values(u) on conflict do nothing;
 if not exists(select 1 from public.goal_categories where owner_id=u) then
 insert into public.goal_categories values
 (u,'STUDY','{"id":"STUDY","name":"Study","icon":"study"}'),
 (u,'FITNESS','{"id":"FITNESS","name":"Fitness","icon":"fitness"}'),
 (u,'WORK','{"id":"WORK","name":"Work","icon":"work"}'),
 (u,'PERSONAL','{"id":"PERSONAL","name":"Personal","icon":"star"}');
 end if;
 -- Freeze existing closed/completed occurrences before changing schedules.
 perform hopin_private.materialize(u,current_date);
 case operation
 when 'refresh' then null;
 when 'save_goal' then
 if not exists(select 1 from public.goal_categories where owner_id=u and id=item->'category'->>'id') then raise exception 'Choose a category'; end if;
 today := (now() at time zone (item->>'zone'))::date;
 perform hopin_private.materialize(u,today);
 insert into public.goals values(u,item->>'id',item) on conflict(owner_id,id) do update set data=excluded.data;
 delete from public.goal_occurrences o where o.owner_id=u and goal_id=item->>'id'
 and (o.data->>'closes')::timestamptz>now()
 and not exists(select 1 from public.goal_completions c where c.owner_id=u and c.occurrence_id=o.id);
 when 'pause' then
 update public.goals set data=jsonb_set(data,'{paused}',item->'paused') where owner_id=u and id=item->>'id';
 delete from public.goal_occurrences o where o.owner_id=u and goal_id=item->>'id'
 and (o.data->>'closes')::timestamptz>now()
 and not exists(select 1 from public.goal_completions c where c.owner_id=u and c.occurrence_id=o.id);
 when 'save_category' then
 if length(trim(item->>'name'))=0 then raise exception 'Category name required'; end if;
 insert into public.goal_categories values(u,item->>'id',item) on conflict(owner_id,id) do update set data=excluded.data;
 update public.goals set data=jsonb_set(data,'{category}',item) where owner_id=u and data->'category'->>'id'=item->>'id';
 update public.goal_occurrences o set data=jsonb_set(data,'{goal,category}',item) where owner_id=u and data->'goal'->'category'->>'id'=item->>'id'
 and (data->>'closes')::timestamptz>now() and not exists(select 1 from public.goal_completions c where c.owner_id=u and c.occurrence_id=o.id);
 when 'delete_category' then
 if (select count(*) from public.goal_categories where owner_id=u)<=1 then raise exception 'Keep at least one category'; end if;
 select data into replacement from public.goal_categories where owner_id=u and id=item->>'replacement' and id<>item->>'id';
 if replacement is null and exists(select 1 from public.goals where owner_id=u and data->'category'->>'id'=item->>'id') then raise exception 'Choose a replacement category'; end if;
 update public.goals set data=jsonb_set(data,'{category}',replacement) where owner_id=u and data->'category'->>'id'=item->>'id';
 update public.goal_occurrences o set data=jsonb_set(data,'{goal,category}',replacement) where owner_id=u and data->'goal'->'category'->>'id'=item->>'id'
 and (data->>'closes')::timestamptz>now() and not exists(select 1 from public.goal_completions c where c.owner_id=u and c.occurrence_id=o.id);
 delete from public.goal_categories where owner_id=u and id=item->>'id';
 when 'save_place' then
 insert into public.saved_places values(u,item->>'id',item) on conflict(owner_id,id) do update set data=excluded.data;
 when 'delete_place' then delete from public.saved_places where owner_id=u and id=item->>'id';
 when 'display_name' then
 if length(trim(item->>'name'))=0 then raise exception 'Name required'; end if;
 update public.account_settings set display_name=trim(item->>'name') where owner_id=u;
 else raise exception 'Unknown operation';
 end case;
 perform hopin_private.materialize(u,through_date);
 return hopin_private.snapshot(u);
end $$;

create function public.hopin_complete(occurrence_id text, evidence jsonb) returns jsonb
language plpgsql security definer set search_path='' as $$
declare u uuid:=auth.uid(); o jsonb; g jsonb; e jsonb:=evidence; loc jsonb; p text;
 captured timestamptz; distance double precision; a double precision; issues jsonb:='[]'; c jsonb;
begin
 if u is null then raise exception 'Sign in required' using errcode='42501'; end if;
 perform pg_advisory_xact_lock(hashtextextended(u::text,0));
 select data into c from public.goal_completions where owner_id=u and goal_completions.occurrence_id=hopin_complete.occurrence_id;
 if c is not null then return jsonb_build_object('completion',c,'alreadyCompleted',true); end if;
 select data into o from public.goal_occurrences where owner_id=u and id=occurrence_id for update;
 if o is null then return jsonb_build_object('missing',true); end if;
 g:=o->'goal'; loc:=e->'location'; p:=nullif(e->>'photo',''); captured:=(e->>'captured')::timestamptz;
 if captured is null then raise exception 'Capture time required'; end if;
 if captured<(o->>'opens')::timestamptz then issues:=issues||'"TOO_EARLY"'::jsonb; end if;
 if captured>=(o->>'closes')::timestamptz or captured>clock_timestamp() then issues:=issues||'"WINDOW_CLOSED"'::jsonb; end if;
 if loc is null or loc='null' then issues:=issues||'"LOCATION_REQUIRED"'::jsonb;
 elsif coalesce((loc->>'lat')::double precision between -90 and 90,false)=false
 or coalesce((loc->>'lon')::double precision between -180 and 180,false)=false
 or coalesce((loc->>'accuracy')::double precision>=0,false)=false then issues:=issues||'"LOCATION_INACCURATE"'::jsonb;
 else
 if (loc->>'measured') is null or (loc->>'measured')::timestamptz>captured then issues:=issues||'"LOCATION_STALE"'::jsonb; end if;
 if (loc->>'accuracy')::double precision>(g->'place'->>'radius')::double precision then issues:=issues||'"LOCATION_INACCURATE"'::jsonb; end if;
 a:=power(sin(radians((loc->>'lat')::double precision-(g->'place'->>'lat')::double precision)/2),2)
 + cos(radians((g->'place'->>'lat')::double precision))*cos(radians((loc->>'lat')::double precision))
 *power(sin(radians((loc->>'lon')::double precision-(g->'place'->>'lon')::double precision)/2),2);
 distance:=6371000*2*atan2(sqrt(least(1,greatest(0,a))),sqrt(least(1,greatest(0,1-a))));
 if distance>(g->'place'->>'radius')::double precision then issues:=issues||'"OUTSIDE_RADIUS"'::jsonb; end if;
 end if;
 if (g->>'photo')::boolean and (p is null or not exists(select 1 from storage.objects where bucket_id='checkin-photos' and name=p and split_part(name,'/',1)=u::text)) then issues:=issues||'"PHOTO_REQUIRED"'::jsonb; end if;
 -- AI acceptance comes only from a server verification service. Client verdicts cannot authorize rewards.
 if (g->>'ai')::boolean then issues:=issues||'"AI_UNAVAILABLE"'::jsonb; end if;
 if jsonb_array_length(issues)>0 then return jsonb_build_object('issues',issues,'distance',distance); end if;
 e:=jsonb_set(e,'{verdict}',to_jsonb('NOT_REQUIRED'::text));
 if p is not null then e:=jsonb_set(e,'{photo}',to_jsonb('cloud:'||p)); end if;
 c:=jsonb_build_object('occurrence',o,'evidence',e,'coins',1);
 insert into public.goal_completions values(u,occurrence_id,c);
 insert into public.reward_ledger(owner_id,occurrence_id,coins) values(u,occurrence_id,1);
 return jsonb_build_object('completion',c,'alreadyCompleted',false);
end $$;

revoke all on all functions in schema hopin_private from public,anon,authenticated;
revoke all on function public.hopin_sync(text,jsonb,date), public.hopin_complete(text,jsonb) from public,anon;
grant execute on function public.hopin_sync(text,jsonb,date), public.hopin_complete(text,jsonb) to authenticated;
insert into storage.buckets(id,name,public) values('checkin-photos','checkin-photos',false) on conflict(id) do nothing;
create policy hopin_photo_read on storage.objects for select to authenticated
using(bucket_id='checkin-photos' and (storage.foldername(name))[1]=(select auth.uid())::text);
create policy hopin_photo_insert on storage.objects for insert to authenticated
with check(bucket_id='checkin-photos' and (storage.foldername(name))[1]=(select auth.uid())::text);
commit;
