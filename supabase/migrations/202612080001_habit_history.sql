create or replace function public.hm_habit_history(p_timezone text)
returns jsonb language plpgsql stable security definer set search_path = '' as $$
declare
    actor uuid := auth.uid();
    local_today date := (now() at time zone p_timezone)::date;
begin
    if actor is null then raise exception 'Sign in first.'; end if;

    return coalesce((
        select jsonb_agg(jsonb_build_object(
            'id', h.id,
            'streak', history.streak,
            'days', history.days
        ))
        from public.habits h
        cross join lateral (
            with daily as (
                select (c.logged_at at time zone p_timezone)::date as day, sum(c.amount) as total
                from public.habit_checkins c
                where c.habit_id = h.id and c.logged_at <= now()
                group by 1
            ),
            completed as (
                select day, row_number() over (order by day desc) as sequence
                from daily where total >= h.target
            ),
            recent as (
                select d.day, coalesce(daily.total, 0) as total
                from (
                    select local_today - age as day
                    from generate_series(0, 41) as days(age)
                ) d
                left join daily using (day)
                where d.day >= (h.created_at at time zone p_timezone)::date
            )
            select (
                select count(*)
                from completed
                where day = local_today - sequence::integer
                    + case when exists (select 1 from daily where day = local_today and total >= h.target)
                        then 1 else 0 end
            ) as streak, coalesce((
                select jsonb_agg(jsonb_build_object('date', day, 'total', total) order by day)
                from recent
            ), '[]'::jsonb) as days
        ) history
        where h.user_id = actor
    ), '[]'::jsonb);
end;
$$;

revoke execute on function public.hm_habit_history(text) from public, anon, authenticated;
grant execute on function public.hm_habit_history(text) to authenticated;
notify pgrst, 'reload schema';
