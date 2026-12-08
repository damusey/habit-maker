begin;

create function public.hm_voice_delete(p_id uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare actor uuid := auth.uid();
begin
    if actor is null then raise exception 'Sign in first.'; end if;

    -- Non-owners cannot delete or discover a clip. Retrying a successful delete is safe.
    delete from public.habit_voice_nudges where id = p_id and sender_id = actor;
end;
$$;

revoke execute on function public.hm_voice_delete(uuid) from public, anon, authenticated;
grant execute on function public.hm_voice_delete(uuid) to authenticated;
notify pgrst, 'reload schema';

commit;
