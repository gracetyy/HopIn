begin;

create table public.daily_streaks (
  owner_id uuid primary key references auth.users(id) on delete cascade,
  streak_count integer not null default 0 check (streak_count >= 0),
  coupons integer not null default 0 check (coupons >= 0),
  last_closed_date date,
  coupon_week date,
  updated_at timestamptz not null default now(),
  check (coupon_week is null or extract(isodow from coupon_week) = 1)
);

alter table public.daily_streaks enable row level security;
revoke all on public.daily_streaks from public, anon, authenticated;
grant select on public.daily_streaks to authenticated;
grant all on public.daily_streaks to service_role;
create policy owner_read on public.daily_streaks
  for select to authenticated
  using ((select auth.uid()) = owner_id);

create or replace function public.hopin_save_daily_streak(
  streak_count integer,
  coupons integer,
  last_closed_date date,
  coupon_week date
) returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
begin
  if me is null then raise exception 'Sign in required'; end if;
  if streak_count < 0 or coupons < 0 then raise exception 'Invalid streak'; end if;
  if coupon_week is not null and extract(isodow from coupon_week) <> 1 then
    raise exception 'Invalid streak';
  end if;
  insert into public.daily_streaks
    (owner_id, streak_count, coupons, last_closed_date, coupon_week, updated_at)
  values (me, streak_count, coupons, last_closed_date, coupon_week, now())
  on conflict (owner_id) do update set
    streak_count = excluded.streak_count,
    coupons = excluded.coupons,
    last_closed_date = excluded.last_closed_date,
    coupon_week = excluded.coupon_week,
    updated_at = now();
  return jsonb_build_object('saved', true);
end $$;

revoke all on function public.hopin_save_daily_streak(integer, integer, date, date) from public, anon;
grant execute on function public.hopin_save_daily_streak(integer, integer, date, date) to authenticated;

commit;
