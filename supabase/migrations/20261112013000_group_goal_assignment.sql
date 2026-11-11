-- Replace hopin_set_group_goal so goal columns do not clash with the function arguments.
-- Safe to run after 20261111123000_friend_social.sql, including when that file is already applied.

create or replace function public.hopin_set_group_goal(target_group uuid, goal_kind text, goal_title text, goal_target int, goal_start date, goal_end date)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
  chosen public.hopin_friend_groups%rowtype;
  cleaned text := trim(coalesce(goal_title, ''));
begin
  chosen := public.hopin_require_member(target_group, me);
  if goal_kind not in ('week_tasks', 'check_in', 'streak') or char_length(cleaned) < 1 or char_length(cleaned) > 80 then
    raise exception 'Choose a group goal';
  end if;
  if goal_target is null or goal_target < 1 or goal_target > 100 or goal_end < goal_start then
    raise exception 'Choose a group goal';
  end if;
  update public.hopin_friend_groups as grp
    set goal_kind = hopin_set_group_goal.goal_kind,
        goal_title = cleaned,
        goal_target = hopin_set_group_goal.goal_target,
        goal_start = hopin_set_group_goal.goal_start,
        goal_end = hopin_set_group_goal.goal_end
    where grp.id = chosen.id;
  return jsonb_build_object('kind', goal_kind, 'title', cleaned, 'target', goal_target);
end $$;

revoke all on function public.hopin_set_group_goal(uuid, text, text, int, date, date) from public, anon;
grant execute on function public.hopin_set_group_goal(uuid, text, text, int, date, date) to authenticated;
