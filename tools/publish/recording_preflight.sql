create or replace function public.recording_allowed(p_token text)
returns boolean language sql stable security definer set search_path = '' as $$
    select exists (
        select from metromax_private.recording_owner o
        join public.app_user u using(user_id)
        where u.token_hash = public.app_token_hash(p_token)
          and u.status = 'active' and u.kyc_level >= 1
    )
$$;
revoke all on function public.recording_allowed(text) from public;
grant execute on function public.recording_allowed(text) to anon, authenticated;
