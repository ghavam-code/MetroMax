-- Install with the explicitly authorized app_user inside the same transaction.
set local lock_timeout = '4s';
create table if not exists metromax_private.recording_owner (
    singleton boolean primary key default true check (singleton),
    user_id bigint not null references public.app_user(user_id)
);
alter table metromax_private.recording_owner enable row level security;
revoke all on metromax_private.recording_owner from public, anon, authenticated;

create or replace function public.submit_recording(
    p_token text, p_version text, p_file text, p_contents jsonb
) returns boolean language plpgsql security definer set search_path = '' as $$
declare
    me public.app_user := public.app_caller(p_token);
begin
    if not exists (
        select 1 from metromax_private.recording_owner o
        join public.app_user u on u.user_id = o.user_id
        where u.user_id = me.user_id and u.kyc_level >= 1 and u.status = 'active'
          and u.token_hash = me.token_hash for share of u
    ) then
        raise insufficient_privilege using message = 'Recording owner required';
    end if;
    if p_version is null or p_version !~ '^[0-9]{1,5}[.][0-9]{1,5}[.][0-9]{1,6}$'
       or p_file is null or p_file !~ '^[a-zA-Z0-9_-]{1,150}[.]json$'
       or p_contents is null or jsonb_typeof(p_contents) <> 'object'
       or pg_column_size(p_contents) >= 5000000
       or length(me.device_id) not between 8 and 80 then
        return false;
    end if;
    -- A retry after a lost response must acknowledge the same file only once.
    perform pg_advisory_xact_lock(hashtextextended(p_file, 0));
    if exists (select from public.phone_uploads where file_name = p_file) then
        return exists (select from public.phone_uploads where file_name = p_file
                       and phone_id = me.device_id and contents = p_contents);
    end if;
    insert into public.phone_uploads(phone_id, app_version, file_name, contents)
    values (me.device_id, p_version, p_file, p_contents);
    return true;
end $$;
revoke all on function public.submit_recording(text,text,text,jsonb) from public;
grant execute on function public.submit_recording(text,text,text,jsonb) to anon, authenticated;
revoke insert on public.phone_uploads from public, anon, authenticated;
drop policy if exists "the app may only add" on public.phone_uploads;
