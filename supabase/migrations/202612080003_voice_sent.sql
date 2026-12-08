begin;

create index habit_voice_nudges_sent_idx on public.habit_voice_nudges (sender_id, sent_at desc);

create function public.hm_voice_sent()
returns jsonb language sql stable security definer set search_path = '' as $$
    select coalesce(jsonb_agg(jsonb_build_object(
        'id', v.id, 'recipient', coalesce(nullif(left(u.raw_user_meta_data ->> 'display_name', 40), ''), 'Group member'),
        'group', g.name, 'duration_ms', v.duration_ms, 'expires_at', v.expires_at,
        'unread', false,
        'remaining_ms', floor(extract(epoch from (v.expires_at - now())) * 1000)::bigint
    ) order by v.sent_at desc), '[]'::jsonb)
    from public.habit_voice_nudges v
    join auth.users u on u.id = v.recipient_id
    join public.habit_groups g on g.id = v.group_id
    join public.habit_members m on m.group_id = v.group_id and m.user_id = v.sender_id
    where v.sender_id = auth.uid() and v.expires_at > now();
$$;

create or replace function public.hm_voice_audio(p_id uuid, p_mark_played boolean)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    actor uuid := auth.uid();
    clip public.habit_voice_nudges%rowtype;
    remaining bigint;
begin
    if actor is null then raise exception 'Sign in first.'; end if;
    select v.* into clip
    from public.habit_voice_nudges v
    join public.habit_members m on m.group_id = v.group_id and m.user_id = actor
    where v.id = p_id and actor in (v.sender_id, v.recipient_id) and v.expires_at > now();

    remaining := floor(extract(epoch from (clip.expires_at - clock_timestamp())) * 1000)::bigint;
    if clip.id is null or remaining <= 0 then raise exception 'This voice nudge is unavailable or expired.'; end if;

    if p_mark_played and actor = clip.recipient_id then
        update public.habit_voice_nudges set played_at = now()
        where id = p_id and recipient_id = actor and played_at is null;
    end if;

    return jsonb_build_object('audio', encode(clip.audio, 'base64'), 'remaining_ms', remaining);
end;
$$;

revoke execute on function public.hm_voice_sent() from public, anon, authenticated;
grant execute on function public.hm_voice_sent() to authenticated;
notify pgrst, 'reload schema';

commit;
