-- Optional separate rollout. Never replace or delete earlier uploads.
begin;
create or replace function public.guard_recording_retry() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
    if new.file_name !~ '^metromax-[a-zA-Z0-9_-]+-[0-9]{8}-[0-9]{6}-[0-9a-f-]{36}[.]json$' then
        return new;
    end if;
    perform pg_advisory_xact_lock(hashtextextended(new.phone_id || ':' || new.file_name, 0));
    if exists (select 1 from public.phone_uploads u
        where u.phone_id = new.phone_id and u.file_name = new.file_name and u.contents = new.contents) then
        return null;
    end if;
    if exists (select 1 from public.phone_uploads u
        where u.phone_id = new.phone_id and u.file_name = new.file_name) then
        raise exception 'recording_conflict';
    end if;
    return new;
end $$;
revoke all on function public.guard_recording_retry() from public, anon, authenticated;
drop trigger if exists guard_recording_retry on public.phone_uploads;
create trigger guard_recording_retry before insert on public.phone_uploads
for each row execute function public.guard_recording_retry();
commit;
