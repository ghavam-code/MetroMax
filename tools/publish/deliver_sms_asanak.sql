-- Asanak OTP adapter. Applied after login_v3 so it replaces the stub that always returns false.
-- Template parameter name is otp (panel template 10040: «code: {{otp}} …»). Secrets live in Vault only.
create or replace function metromax_private.deliver_sms(mobile text, code text) returns boolean
language plpgsql volatile security definer set search_path='' as $$
declare
    u text := public.kyc_secret('asanak_username');
    p text := public.kyc_secret('asanak_password');
    tid text := public.kyc_secret('asanak_template_id');
    dest text := mobile;
    r extensions.http_response;
    body jsonb;
begin
    if nullif(u,'') is null or nullif(p,'') is null or nullif(tid,'') is null then
        return false;
    end if;
    if dest ~ '^9[0-9]{9}$' then dest := '0' || dest; end if;
    if dest !~ '^09[0-9]{9}$' or code is null or code !~ '^[0-9]{4,8}$' then
        return false;
    end if;
    perform extensions.http_set_curlopt('CURLOPT_TIMEOUT_MS', '20000');
    begin
        r := extensions.http((
            'POST',
            'https://api.asanak.ir/webservice/v2rest/template',
            array[extensions.http_header('Accept', 'application/json')],
            'application/json',
            jsonb_build_object(
                'username', u,
                'password', p,
                'template_id', tid::integer,
                'destination', dest,
                'parameters', jsonb_build_object('otp', code),
                'send_to_blacklist', 0
            )::text
        )::extensions.http_request);
        body := r.content::jsonb;
    exception when others then
        return false;
    end;
    return r.status = 200 and (body->'meta'->>'status')::integer = 200;
end $$;
revoke all on function metromax_private.deliver_sms(text, text) from public, anon, authenticated;
