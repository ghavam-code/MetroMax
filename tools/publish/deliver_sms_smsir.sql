-- Synchronous acceptance is required before issue_code can keep a challenge.
create or replace function metromax_private.deliver_sms(mobile text, code text) returns boolean
language plpgsql volatile security definer set search_path='' as $$
declare
    dest text := mobile;
    api_key text;
    tid text;
    r extensions.http_response;
    body jsonb;
begin
    if dest ~ '^9[0-9]{9}$' then dest := '0' || dest; end if;
    if dest is null or dest !~ '^09[0-9]{9}$' or code is null or code !~ '^[0-9]{4,8}$' then
        return false;
    end if;
    api_key := btrim(public.kyc_secret('smsir_api_key'));
    tid := btrim(public.kyc_secret('smsir_template_id'));
    if nullif(api_key, '') is null or api_key ~ '[[:space:][:cntrl:]]'
       or api_key = 'PASTE_FULL_KEY_HERE' or tid is null or tid !~ '^[1-9][0-9]*$' then
        return false;
    end if;
    perform extensions.http_set_curlopt('CURLOPT_TIMEOUT_MS', '20000');
    begin
        r := extensions.http((
            'POST', 'https://api.sms.ir/v1/send/verify',
            array[extensions.http_header('Accept', 'application/json'),
                  extensions.http_header('x-api-key', api_key)],
            'application/json',
            jsonb_build_object(
                'mobile', dest, 'templateId', tid::integer,
                'parameters', jsonb_build_array(jsonb_build_object('name', 'CODE', 'value', code))
            )::text
        )::extensions.http_request);
    exception when others then
        -- The request was issued. A timeout or a dropped connection has no trustworthy cost.
        if to_regprocedure('metromax_private.note_sms_contact(jsonb)') is not null then
            perform metromax_private.note_sms_contact(null);
        end if;
        return false;
    end;
    begin
        body := r.content::jsonb;
    exception when others then
        body := null;
    end;
    if to_regprocedure('metromax_private.note_sms_contact(jsonb)') is not null then
        perform metromax_private.note_sms_contact(case when r.status = 200 then body end);
    end if;
    if r.status = 200 and body is not null and jsonb_typeof(body->'status') = 'number'
       and (body->>'status')::integer = 1 then
        return true;
    end if;
    return false;
end $$;
revoke all on function metromax_private.deliver_sms(text, text) from public, anon, authenticated;
