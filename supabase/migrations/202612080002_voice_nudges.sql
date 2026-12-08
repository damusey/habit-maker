begin;

create extension if not exists pg_cron with schema pg_catalog;

create table public.habit_voice_nudges (
    id uuid primary key,
    group_id uuid not null references public.habit_groups on delete cascade,
    sender_id uuid not null references auth.users on delete cascade,
    recipient_id uuid not null references auth.users on delete cascade,
    duration_ms integer not null check (duration_ms between 300 and 15000),
    audio bytea not null check (octet_length(audio) between 1 and 131072),
    sent_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '48 hours'),
    played_at timestamptz,
    check (sender_id <> recipient_id)
);
create index habit_voice_nudges_inbox_idx on public.habit_voice_nudges (recipient_id, sent_at desc);
create index habit_voice_nudges_expiry_idx on public.habit_voice_nudges (expires_at);
alter table public.habit_voice_nudges enable row level security;
revoke all on public.habit_voice_nudges from public, anon, authenticated;

create function public.hm_voice_send(
    p_id uuid, p_group_id uuid, p_recipient_id uuid, p_duration_ms integer, p_audio text
)
returns void language plpgsql security definer set search_path = '' as $$
declare actor uuid := auth.uid();
begin
    if actor is null then raise exception 'Sign in first.'; end if;
    if p_recipient_id = actor or not exists (
        select 1 from public.habit_members where group_id = p_group_id and user_id = actor
    ) or not exists (
        select 1 from public.habit_members where group_id = p_group_id and user_id = p_recipient_id
    ) then raise exception 'Voice nudges are available between members of the same group.'; end if;
    if p_audio is null or length(p_audio) > 174764 then raise exception 'Voice clip is too large.'; end if;

    insert into public.habit_voice_nudges (id, group_id, sender_id, recipient_id, duration_ms, audio)
    values (p_id, p_group_id, actor, p_recipient_id, p_duration_ms, decode(p_audio, 'base64'))
    on conflict (id) do nothing;
    if not exists (
        select 1 from public.habit_voice_nudges
        where id = p_id and sender_id = actor and group_id = p_group_id and recipient_id = p_recipient_id
    ) then raise exception 'Could not send voice nudge.'; end if;
end;
$$;

create function public.hm_voice_inbox()
returns jsonb language sql stable security definer set search_path = '' as $$
    select coalesce(jsonb_agg(jsonb_build_object(
        'id', v.id, 'sender', coalesce(nullif(left(u.raw_user_meta_data ->> 'display_name', 40), ''), 'Group member'),
        'group', g.name, 'duration_ms', v.duration_ms, 'expires_at', v.expires_at,
        'unread', v.played_at is null,
        'remaining_ms', floor(extract(epoch from (v.expires_at - now())) * 1000)::bigint
    ) order by v.sent_at desc), '[]'::jsonb)
    from public.habit_voice_nudges v
    join auth.users u on u.id = v.sender_id
    join public.habit_groups g on g.id = v.group_id
    join public.habit_members m on m.group_id = v.group_id and m.user_id = v.recipient_id
    where v.recipient_id = auth.uid() and v.expires_at > now();
$$;

create function public.hm_voice_audio(p_id uuid, p_mark_played boolean)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    actor uuid := auth.uid();
    clip public.habit_voice_nudges%rowtype;
    remaining bigint;
begin
    if actor is null then raise exception 'Sign in first.'; end if;
    select v.* into clip
    from public.habit_voice_nudges v
    join public.habit_members m on m.group_id = v.group_id and m.user_id = v.recipient_id
    where v.id = p_id and v.recipient_id = actor and v.expires_at > now();

    remaining := floor(extract(epoch from (clip.expires_at - clock_timestamp())) * 1000)::bigint;
    if clip.id is null or remaining <= 0 then raise exception 'This voice nudge is unavailable or expired.'; end if;

    if p_mark_played then
        update public.habit_voice_nudges set played_at = now()
        where id = p_id and recipient_id = actor and played_at is null;
    end if;

    return jsonb_build_object('audio', encode(clip.audio, 'base64'), 'remaining_ms', remaining);
end;
$$;

revoke execute on function public.hm_voice_send(uuid, uuid, uuid, integer, text),
    public.hm_voice_inbox(), public.hm_voice_audio(uuid, boolean) from public, anon, authenticated;
grant execute on function public.hm_voice_send(uuid, uuid, uuid, integer, text),
    public.hm_voice_inbox(), public.hm_voice_audio(uuid, boolean) to authenticated;

select cron.schedule('habit-maker-purge-expired-voice', '* * * * *',
    'delete from public.habit_voice_nudges where expires_at <= now()');
notify pgrst, 'reload schema';

commit;
