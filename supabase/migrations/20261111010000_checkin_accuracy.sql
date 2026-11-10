-- Accept a check-in when accuracy is from 0 m through 200 m and distance is less than or equal to the goal radius plus that accuracy.
do $migration$
declare
  definition text;
  accuracy_check text := $old$if (loc->>'accuracy')::double precision>(g->'place'->>'radius')::double precision then issues:=issues||'"LOCATION_INACCURATE"'::jsonb; end if;$old$;
  distance_check text := $old$if distance>(g->'place'->>'radius')::double precision then issues:=issues||'"OUTSIDE_RADIUS"'::jsonb; end if;$old$;
  accuracy_rule text := $new$if (loc->>'accuracy')::double precision>200 then issues:=issues||'"LOCATION_INACCURATE"'::jsonb; end if;$new$;
  distance_rule text := $new$if (loc->>'accuracy')::double precision<=200 and distance>(g->'place'->>'radius')::double precision+(loc->>'accuracy')::double precision then issues:=issues||'"OUTSIDE_RADIUS"'::jsonb; end if;$new$;
begin
  select pg_get_functiondef('public.hopin_complete(text,jsonb)'::regprocedure) into definition;
  if position(accuracy_rule in definition)>0 and position(distance_rule in definition)>0 then return; end if;
  if position(accuracy_check in definition)=0 or position(distance_check in definition)=0 then
    raise exception 'Expected hopin_complete location checks were not found';
  end if;
  definition := replace(definition, accuracy_check, accuracy_rule);
  definition := replace(definition, distance_check, distance_rule);
  execute definition;
end $migration$;
