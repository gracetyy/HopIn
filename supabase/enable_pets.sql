-- Apply after the existing hopin_sync RPC. Pet purchases are server-authoritative:
-- the client cannot edit coins, inventory, XP, hunger, or ownership directly.
-- Daily hunger uses UTC dates consistently on every device.
create table if not exists public.hopin_pet_accounts (
  user_id uuid primary key references auth.users(id) on delete cascade,
  pets jsonb not null default '[]'::jsonb check (jsonb_typeof(pets) = 'array'),
  meals integer not null default 0 check (meals >= 0),
  feasts integer not null default 0 check (feasts >= 0),
  potions integer not null default 0 check (potions >= 0),
  spent_coins integer not null default 0 check (spent_coins >= 0),
  starter_claimed boolean not null default false
);

-- Safe if an earlier version of this migration created the table already.
alter table public.hopin_pet_accounts add column if not exists starter_claimed boolean not null default false;
alter table public.hopin_pet_accounts add column if not exists potions integer not null default 0 check (potions >= 0);
update public.hopin_pet_accounts set starter_claimed = true
  where jsonb_array_length(pets) > 0 and not starter_claimed;

alter table public.hopin_pet_accounts enable row level security;
revoke all on public.hopin_pet_accounts from public, anon, authenticated;

create or replace function public.hopin_pet_action(action text, item text)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
  me uuid := auth.uid();
  account public.hopin_pet_accounts%rowtype;
  today date := (now() at time zone 'UTC')::date;
  goals jsonb;
  earned integer;
  price integer;
  hunger_gain integer;
  xp_gain integer;
  pet jsonb;
  updated_pets jsonb := '[]'::jsonb;
  days_passed integer;
  hunger integer;
  alive boolean;
  pet_found boolean := false;
  pet_level integer;
  pet_xp integer;
  rename_data jsonb;
  pet_name text;
  target_id text;
  batch jsonb;
  batch_key text;
  batch_count integer;
  selected_count integer;
  meal_count integer := 0;
  feast_count integer := 0;
  potion_count integer := 0;
  purchase_index integer;
begin
  if me is null then raise exception 'Sign in required'; end if;
  if action not in ('refresh', 'claim_starter', 'buy_pet', 'buy_food', 'buy_batch',
                    'feed_meal', 'feed_feast', 'use_potion', 'feed_batch', 'rename_pet') then
    raise exception 'Unknown pet action';
  end if;

  insert into public.hopin_pet_accounts(user_id) values (me) on conflict (user_id) do nothing;
  select * into account from public.hopin_pet_accounts where user_id = me for update;

  -- Age each living pet once per UTC calendar day. No client clock is trusted.
  for pet in select value from jsonb_array_elements(account.pets) loop
    alive := (pet ->> 'alive')::boolean;
    if alive then
      days_passed := greatest(0, today - (pet ->> 'lastDecayDate')::date);
      hunger := greatest(0, (pet ->> 'hunger')::integer - 20 * days_passed);
      pet := jsonb_set(jsonb_set(pet, '{hunger}', to_jsonb(hunger)), '{alive}', to_jsonb(hunger > 0));
      pet := jsonb_set(pet, '{lastDecayDate}', to_jsonb(today::text));
    end if;
    updated_pets := updated_pets || jsonb_build_array(pet);
  end loop;
  account.pets := updated_pets;

  if action = 'claim_starter' then
    if account.starter_claimed or jsonb_array_length(account.pets) > 0 then
      raise exception 'Starter pet already chosen';
    end if;
    if item not in ('CAT', 'DOG', 'RABBIT') then raise exception 'Unknown pet'; end if;
    account.pets := account.pets || jsonb_build_array(jsonb_build_object(
      'id', gen_random_uuid()::text, 'species', item, 'name', initcap(lower(item)), 'hunger', 100,
      'experience', 0, 'level', 1, 'lastDecayDate', today::text, 'alive', true));
    account.starter_claimed := true;
  elsif action in ('buy_pet', 'buy_food', 'buy_batch') then
    -- Reuse the goal backend's authenticated account view. Historical imported
    -- completions carry zero coins, and duplicate check-ins earn nothing extra.
    goals := public.hopin_sync(operation => 'refresh', item => '{}'::jsonb, through_date => today)::jsonb;
    select coalesce(sum((entry.value ->> 'coins')::integer), 0)::integer into earned
      from jsonb_array_elements(goals -> 'completions') as entry(value);
    if action = 'buy_batch' then
      batch := item::jsonb;
      if jsonb_typeof(batch) is distinct from 'object' then raise exception 'Invalid quantity'; end if;
      select count(*) into selected_count from jsonb_object_keys(batch);
      if selected_count <> 6 then raise exception 'Invalid quantity'; end if;
      selected_count := 0;
      price := 0;
      for batch_key in select key from jsonb_object_keys(batch) as keys(key) loop
        if batch_key not in ('CAT', 'DOG', 'RABBIT', 'MEAL', 'FEAST', 'POTION')
           or jsonb_typeof(batch -> batch_key) is distinct from 'number'
           or (batch ->> batch_key) !~ '^(0|[1-9][0-9]?)$' then
          raise exception 'Invalid quantity';
        end if;
        batch_count := (batch ->> batch_key)::integer;
        selected_count := selected_count + batch_count;
        price := price + batch_count * case batch_key
          when 'CAT' then 5 when 'DOG' then 5 when 'RABBIT' then 5
          when 'MEAL' then 1 when 'FEAST' then 2 else 1 end;
      end loop;
      if selected_count = 0 then raise exception 'Select at least one item'; end if;
      if earned - account.spent_coins < price then raise exception 'Not enough coins'; end if;
      account.spent_coins := account.spent_coins + price;
      for batch_key in select key from jsonb_object_keys(batch) as keys(key) loop
        batch_count := (batch ->> batch_key)::integer;
        if batch_key in ('CAT', 'DOG', 'RABBIT') then
          for purchase_index in 1..batch_count loop
            account.pets := account.pets || jsonb_build_array(jsonb_build_object(
              'id', gen_random_uuid()::text, 'species', batch_key,
              'name', initcap(lower(batch_key)), 'hunger', 100,
              'experience', 0, 'level', 1, 'lastDecayDate', today::text, 'alive', true));
          end loop;
          if batch_count > 0 then account.starter_claimed := true; end if;
        elsif batch_key = 'MEAL' then account.meals := account.meals + batch_count;
        elsif batch_key = 'FEAST' then account.feasts := account.feasts + batch_count;
        else account.potions := account.potions + batch_count;
        end if;
      end loop;
    else
      if action = 'buy_pet' then
        price := case item when 'CAT' then 5 when 'DOG' then 5 when 'RABBIT' then 5 else null end;
      else
        price := case item when 'MEAL' then 1 when 'FEAST' then 2 when 'POTION' then 1 else null end;
      end if;
      if price is null then raise exception 'Unknown shop item'; end if;
      if earned - account.spent_coins < price then raise exception 'Not enough coins'; end if;
      account.spent_coins := account.spent_coins + price;
      if action = 'buy_pet' then
        account.pets := account.pets || jsonb_build_array(jsonb_build_object(
          'id', gen_random_uuid()::text, 'species', item, 'name', initcap(lower(item)), 'hunger', 100,
          'experience', 0, 'level', 1, 'lastDecayDate', today::text, 'alive', true));
        account.starter_claimed := true;
      elsif item = 'MEAL' then
        account.meals := account.meals + 1;
      elsif item = 'FEAST' then
        account.feasts := account.feasts + 1;
      else
        account.potions := account.potions + 1;
      end if;
    end if;
  elsif action = 'rename_pet' then
    rename_data := item::jsonb;
    target_id := rename_data ->> 'id';
    pet_name := btrim(rename_data ->> 'name');
    if target_id is null or pet_name is null or char_length(pet_name) not between 1 and 24
       or pet_name ~ '[[:cntrl:]]' then
      raise exception 'Pet name must be 1–24 characters without line breaks';
    end if;
    updated_pets := '[]'::jsonb;
    for pet in select value from jsonb_array_elements(account.pets) loop
      if pet ->> 'id' = target_id then
        if not (pet ->> 'alive')::boolean then raise exception 'This pet has died'; end if;
        pet := jsonb_set(pet, '{name}', to_jsonb(pet_name));
        pet_found := true;
      end if;
      updated_pets := updated_pets || jsonb_build_array(pet);
    end loop;
    if not pet_found then raise exception 'Pet is unavailable'; end if;
    account.pets := updated_pets;
  elsif action in ('feed_meal', 'feed_feast', 'use_potion', 'feed_batch') then
    if action = 'feed_batch' then
      batch := item::jsonb;
      if jsonb_typeof(batch) is distinct from 'object' then raise exception 'Invalid quantity'; end if;
      select count(*) into selected_count from jsonb_object_keys(batch);
      if selected_count <> 4 or not (batch ?& array['id', 'MEAL', 'FEAST', 'POTION'])
         or jsonb_typeof(batch -> 'id') is distinct from 'string' then
        raise exception 'Invalid quantity';
      end if;
      for batch_key in select key from jsonb_object_keys(batch) as keys(key) where key <> 'id' loop
        if jsonb_typeof(batch -> batch_key) is distinct from 'number'
           or (batch ->> batch_key) !~ '^(0|[1-9][0-9]?)$' then
          raise exception 'Invalid quantity';
        end if;
      end loop;
      target_id := batch ->> 'id';
      meal_count := (batch ->> 'MEAL')::integer;
      feast_count := (batch ->> 'FEAST')::integer;
      potion_count := (batch ->> 'POTION')::integer;
      if meal_count + feast_count + potion_count = 0 then raise exception 'Select at least one item'; end if;
    else
      target_id := item;
      meal_count := case when action = 'feed_meal' then 1 else 0 end;
      feast_count := case when action = 'feed_feast' then 1 else 0 end;
      potion_count := case when action = 'use_potion' then 1 else 0 end;
    end if;
    if meal_count > account.meals or feast_count > account.feasts or potion_count > account.potions then
      raise exception 'Buy these items first';
    end if;
    hunger_gain := 25 * meal_count + 50 * feast_count;
    xp_gain := 4 * meal_count + 10 * feast_count + 10 * potion_count;
    updated_pets := '[]'::jsonb;
    for pet in select value from jsonb_array_elements(account.pets) loop
      if pet ->> 'id' = target_id then
        if not (pet ->> 'alive')::boolean then raise exception 'This pet has died'; end if;
        pet_found := true;
        pet_level := (pet ->> 'level')::integer;
        pet_xp := (pet ->> 'experience')::integer + xp_gain;
        while pet_xp >= 8 + 4 * (pet_level - 1) loop
          pet_xp := pet_xp - (8 + 4 * (pet_level - 1));
          pet_level := pet_level + 1;
        end loop;
        pet := jsonb_set(pet, '{hunger}', to_jsonb(least(100, (pet ->> 'hunger')::integer + hunger_gain)));
        pet := jsonb_set(jsonb_set(pet, '{experience}', to_jsonb(pet_xp)), '{level}', to_jsonb(pet_level));
      end if;
      updated_pets := updated_pets || jsonb_build_array(pet);
    end loop;
    if not pet_found then raise exception 'Pet is unavailable'; end if;
    account.pets := updated_pets;
    account.meals := account.meals - meal_count;
    account.feasts := account.feasts - feast_count;
    account.potions := account.potions - potion_count;
  end if;

  update public.hopin_pet_accounts set pets = account.pets, meals = account.meals,
    feasts = account.feasts, potions = account.potions, spent_coins = account.spent_coins,
    starter_claimed = account.starter_claimed where user_id = me;
  return jsonb_build_object('pets', account.pets, 'meals', account.meals,
    'feasts', account.feasts, 'potions', account.potions, 'spentCoins', account.spent_coins,
    'starterClaimed', account.starter_claimed);
end $$;

revoke all on function public.hopin_pet_action(text, text) from public, anon;
grant execute on function public.hopin_pet_action(text, text) to authenticated;
