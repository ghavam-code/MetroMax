-- Inside the caller's transaction only. Supply a verified release via
-- SELECT set_config('metromax.verified_version', <verified_name>, true).
-- Default: insert if missing, never overwrite an existing owner decision.
do $$
declare
    candidate text := current_setting('metromax.verified_version', true);
begin
    if candidate is null or candidate !~ '^[0-9]{1,3}[.][0-9]{1,3}[.][0-9]{1,3}$' then
        raise exception 'Missing or invalid verified version';
    end if;
    lock table public.base_setting in share row exclusive mode;
    insert into public.base_setting(setting_id,name,description,text_value)
    select coalesce(max(setting_id),0)+1, 'last_Version_avaible_for_updateing',
        'آخرین نسخه قابل دریافت مسافر از سایت رسمی', candidate from public.base_setting
    on conflict(name) do nothing;
end $$;
