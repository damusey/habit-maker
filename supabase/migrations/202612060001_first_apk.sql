create table public.habit_groups (
    id uuid primary key,
    name text not null check (char_length(btrim(name)) between 1 and 60),
    timezone text not null,
    invite_code text not null unique default upper(replace(gen_random_uuid()::text, '-', '')),
    owner_id uuid not null references auth.users on delete cascade
);

create table public.habit_members (
    group_id uuid references public.habit_groups on delete cascade,
    user_id uuid references auth.users on delete cascade,
    primary key (group_id, user_id)
);
create index habit_members_user_idx on public.habit_members(user_id);

create table public.habits (
    id uuid primary key,
    user_id uuid not null references auth.users on delete cascade,
    group_id uuid references public.habit_groups on delete set null,
    name text not null check (char_length(btrim(name)) between 1 and 60),
    unit text not null check (unit in ('done', 'pages', 'minutes', 'reps', 'times')),
    target integer not null check (target between 1 and 10000),
    created_at timestamptz not null default now(),
    check (unit <> 'done' or target = 1)
);
create index habits_user_idx on public.habits(user_id);
create index habits_group_idx on public.habits(group_id);

create table public.habit_checkins (
    id uuid primary key,
    habit_id uuid not null references public.habits on delete cascade,
    amount integer not null check (amount between 1 and 10000),
    logged_at timestamptz not null default now()
);
create index habit_checkins_habit_time_idx on public.habit_checkins(habit_id, logged_at);

-- Clients use the functions below. All table access stays behind explicit checks.
alter table public.habit_groups enable row level security;
alter table public.habit_members enable row level security;
alter table public.habits enable row level security;
alter table public.habit_checkins enable row level security;
revoke all on public.habit_groups, public.habit_members, public.habits,
    public.habit_checkins from public, anon, authenticated;

create function public.hm_create_group(p_id uuid, p_name text, p_timezone text)
returns void language plpgsql security definer set search_path = '' as $$
declare actor uuid := auth.uid();
begin
    if actor is null then raise exception 'Sign in first.'; end if;
    if not exists (select 1 from pg_catalog.pg_timezone_names where name = p_timezone) then
        raise exception 'Unsupported group time zone.';
    end if;
    insert into public.habit_groups(id, name, timezone, owner_id)
    values (p_id, btrim(p_name), p_timezone, actor)
    on conflict (id) do nothing;
    if not exists (select 1 from public.habit_groups where id = p_id and owner_id = actor) then
        raise exception 'Could not create group.';
    end if;
    insert into public.habit_members values (p_id, actor) on conflict do nothing;
end;
$$;

create function public.hm_join_group(p_code text)
returns uuid language plpgsql security definer set search_path = '' as $$
declare
    actor uuid := auth.uid();
    joined_id uuid;
begin
    if actor is null then raise exception 'Sign in first.'; end if;
    select id into joined_id from public.habit_groups
    where invite_code = upper(regexp_replace(p_code, '[[:space:]-]', '', 'g'));
    if joined_id is null then raise exception 'Invite code not found.'; end if;
    insert into public.habit_members values (joined_id, actor) on conflict do nothing;
    return joined_id;
end;
$$;

create function public.hm_create_habit(
    p_id uuid, p_name text, p_unit text, p_target integer, p_group_id uuid
)
returns void language plpgsql security definer set search_path = '' as $$
declare actor uuid := auth.uid();
begin
    if actor is null then raise exception 'Sign in first.'; end if;
    if p_group_id is not null and not exists (
        select 1 from public.habit_members where group_id = p_group_id and user_id = actor
    ) then raise exception 'Join the group first.'; end if;

    insert into public.habits(id, user_id, group_id, name, unit, target)
    values (p_id, actor, p_group_id, btrim(p_name), p_unit, p_target)
    on conflict (id) do nothing;
    if not exists (select 1 from public.habits where id = p_id and user_id = actor) then
        raise exception 'Could not create habit.';
    end if;
end;
$$;

create function public.hm_log(p_id uuid, p_habit_id uuid, p_amount integer, p_timezone text)
returns void language plpgsql security definer set search_path = '' as $$
declare
    actor uuid := auth.uid();
    habit_unit text;
    today_start timestamptz;
    tomorrow_start timestamptz;
begin
    if actor is null then raise exception 'Sign in first.'; end if;
    select unit into habit_unit from public.habits
    where id = p_habit_id and user_id = actor for update;
    if not found then raise exception 'Habit not found.'; end if;
    if habit_unit = 'done' then
        today_start := date_trunc('day', now() at time zone p_timezone) at time zone p_timezone;
        tomorrow_start := (date_trunc('day', now() at time zone p_timezone) + interval '1 day') at time zone p_timezone;
        if exists (
            select 1 from public.habit_checkins where habit_id = p_habit_id
                and logged_at >= today_start and logged_at < tomorrow_start
        ) then return; end if;
        p_amount := 1;
    end if;
    insert into public.habit_checkins(id, habit_id, amount)
    values (p_id, p_habit_id, p_amount)
    on conflict (id) do nothing;
    if not exists (
        select 1 from public.habit_checkins where id = p_id and habit_id = p_habit_id
    ) then raise exception 'Could not save check-in.'; end if;
end;
$$;

create function public.hm_today(p_timezone text)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    actor uuid := auth.uid();
    today_start timestamptz;
    tomorrow_start timestamptz;
begin
    if actor is null then raise exception 'Sign in first.'; end if;
    today_start := date_trunc('day', now() at time zone p_timezone) at time zone p_timezone;
    tomorrow_start := (date_trunc('day', now() at time zone p_timezone) + interval '1 day') at time zone p_timezone;

    return jsonb_build_object(
        'habits', coalesce((
            select jsonb_agg(jsonb_build_object(
                'id', h.id, 'name', h.name, 'unit', h.unit, 'target', h.target,
                'group_id', h.group_id, 'total', coalesce((
                    select sum(c.amount) from public.habit_checkins c
                    where c.habit_id = h.id and c.logged_at >= today_start and c.logged_at < tomorrow_start
                ), 0)
            ) order by h.created_at)
            from public.habits h where h.user_id = actor
        ), '[]'::jsonb),
        'groups', coalesce((
            select jsonb_agg(jsonb_build_object(
                'id', g.id, 'name', g.name, 'timezone', g.timezone,
                'invite_code', case when g.owner_id = actor then g.invite_code end,
                'members', coalesce((
                    select jsonb_agg(jsonb_build_object(
                        'id', m.user_id,
                        'name', case when m.user_id = actor then 'You' else
                            coalesce(nullif(left(u.raw_user_meta_data ->> 'display_name', 40), ''), 'Member') end,
                        'activity', coalesce((
                            select jsonb_agg(jsonb_build_object(
                                'name', a.name, 'unit', a.unit, 'total', a.total
                            ) order by a.name, a.id)
                            from (
                                select h.id, h.name, h.unit, sum(c.amount) as total
                                from public.habits h join public.habit_checkins c on c.habit_id = h.id
                                where h.group_id = g.id and h.user_id = m.user_id
                                    and c.logged_at >= date_trunc('day', now() at time zone g.timezone) at time zone g.timezone
                                    and c.logged_at < (date_trunc('day', now() at time zone g.timezone) + interval '1 day') at time zone g.timezone
                                group by h.id
                            ) a
                        ), '[]'::jsonb)
                    ) order by (m.user_id = actor) desc, m.user_id)
                    from public.habit_members m join auth.users u on u.id = m.user_id
                    where m.group_id = g.id
                ), '[]'::jsonb)
            ) order by g.name, g.id)
            from public.habit_groups g join public.habit_members own on own.group_id = g.id
            where own.user_id = actor
        ), '[]'::jsonb)
    );
end;
$$;

revoke execute on function public.hm_create_group(uuid, text, text),
    public.hm_join_group(text), public.hm_create_habit(uuid, text, text, integer, uuid),
    public.hm_log(uuid, uuid, integer, text), public.hm_today(text)
    from public, anon, authenticated;
grant execute on function public.hm_create_group(uuid, text, text),
    public.hm_join_group(text), public.hm_create_habit(uuid, text, text, integer, uuid),
    public.hm_log(uuid, uuid, integer, text), public.hm_today(text)
    to authenticated;
