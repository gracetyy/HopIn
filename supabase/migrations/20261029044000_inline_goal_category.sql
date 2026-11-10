-- Commit a category draft in the same transaction as its first goal.
do $migration$
declare definition text; previous text := $old$if not exists(select 1 from public.goal_categories where owner_id=u and id=item->'category'->>'id') then raise exception 'Choose a category'; end if;$old$;
 replacement text := $new$insert into public.goal_categories(owner_id,id,data)
 values(u,item->'category'->>'id',item->'category') on conflict(owner_id,id) do nothing;$new$;
begin
 select pg_get_functiondef('public.hopin_sync(text,jsonb,date)'::regprocedure) into definition;
 if position('insert into public.goal_categories(owner_id,id,data)' in definition)>0 then return; end if;
 if position(previous in definition)=0 then raise exception 'Expected goal category validation was not found'; end if;
 execute replace(definition,previous,replacement);
end $migration$;

