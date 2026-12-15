create or replace function public.login_flow(p_token text,p_national text,p_mobile text,p_purpose text,p_code text default null)
returns jsonb language plpgsql security definer set search_path='' as $$
declare
 me public.app_user; h text:=public.kyc_secret('kyc_hmac_key'); ph bytea; nh bytea;
 c metromax_private.challenge; pin text; answer jsonb; v_code text:=p_national; v_mobile text:=p_mobile;
 owner_row public.app_user; old_phone text; delivery text; known boolean; gate jsonb;
 v_key text; v_response extensions.http_response; v_body jsonb; v_outcome text;
begin
 select * into me from public.app_user where token_hash=public.app_token_hash(p_token) and status='active' for update;
 if not found then raise exception 'session_ended'; end if;
 if (me.kyc_level<>0 and p_purpose is distinct from 'recover') or p_mobile is null or p_mobile !~ '^09[0-9]{9}$' or p_national is null
 or not public.valid_national_code(p_national) then return jsonb_build_object('reason','invalid'); end if;
 if nullif(h,'') is null then return jsonb_build_object('reason','unavailable'); end if;
 ph:=extensions.hmac(p_mobile,h,'sha256'); nh:=extensions.hmac(p_national,h,'sha256');
 perform pg_advisory_xact_lock(hashtextextended(encode(ph,'hex'),1));
 perform pg_advisory_xact_lock(hashtextextended(encode(nh,'hex'),0));
 if p_purpose is null or p_purpose not in ('register','recover','change') then return jsonb_build_object('reason','invalid'); end if;
 if p_code is null and not metromax_private.allowed(extensions.hmac('lookup:'||me.device_id,h,'sha256'),15)
 then return jsonb_build_object('reason','too_many'); end if;
 select * into owner_row from public.app_user where national_code_hash=nh for update;
 known:=found;
 if known and (owner_row.status<>'active' or owner_row.kyc_level<1 or owner_row.app_id not in (me.app_id,'ir.metromax'))
 then return jsonb_build_object('reason','conflict'); end if;
 if me.kyc_level<>0 and me.user_id is distinct from owner_row.user_id then return jsonb_build_object('reason','invalid'); end if;
 if p_code is null then
   gate:=metromax_private.attempt_gate(nh,'lookup','check');
   if gate is not null then return gate; end if;
   if known and p_purpose='register' then
     return metromax_private.attempt_gate(nh,'lookup','touch') || jsonb_build_object('reason','password');
   end if;
   if not known and p_purpose<>'register' then
     return metromax_private.attempt_gate(nh,'lookup','fail') || jsonb_build_object('reason','missing');
   end if;
 elsif known <> (p_purpose<>'register') then return jsonb_build_object('reason','expired');
 end if;
 if known and owner_row.mobile_hash is distinct from ph and p_purpose<>'change' then
   gate:=metromax_private.attempt_gate(nh,'lookup','check');
   if gate is not null then return gate; end if;
   old_phone:=extensions.pgp_sym_decrypt(owner_row.mobile_encrypted,public.kyc_secret('kyc_seal_key'));
   return metromax_private.attempt_gate(nh,'lookup','fail') || jsonb_build_object('reason','different','masked',left(old_phone,4)||'*****'||right(old_phone,2));
 end if;
 if exists(select 1 from public.app_user where mobile_hash=ph and national_code_hash is distinct from nh)
 then return metromax_private.attempt_gate(nh,'lookup','fail') || jsonb_build_object('reason','conflict'); end if;
 if p_purpose='change' and owner_row.mobile_hash=ph then
   return metromax_private.attempt_gate(nh,'lookup','fail') || jsonb_build_object('reason','invalid');
 end if;
 if p_purpose='recover' and exists(select from metromax_private.login_secret where uid=owner_row.user_id
 and reset_day=(now() at time zone 'Asia/Tehran')::date and password_digest is not null)
 then return jsonb_build_object('reason','daily'); end if;
 gate:=metromax_private.attempt_gate(nh,'otp','check');
 if gate is not null then return gate; end if;
 select * into c from metromax_private.challenge where phone=ph for update;
 if p_code is null then
   perform metromax_private.attempt_gate(nh,'lookup','touch');
   delete from metromax_private.login_limit where started < now()-interval '1 day';
   if c.issued>now()-interval '60 seconds'
   or not metromax_private.allowed(ph,5) or not metromax_private.allowed(me.token_hash,5)
   then return jsonb_build_object('reason','too_many'); end if;
   pin:=lpad(((('x'||encode(extensions.gen_random_bytes(4),'hex'))::bit(32)::bigint)%1000000)::text,6,'0');
   delivery:=metromax_private.issue_code(nh,ph,me.device_id,p_mobile,pin,h);
   if delivery<>'sent' then return jsonb_build_object('reason',delivery); end if;
   delete from metromax_private.challenge where phone=ph or identity_hash=nh or issued<=now()-interval '5 minutes';
   insert into metromax_private.challenge values(ph,nh,me.token_hash,extensions.hmac(p_token||pin,h,'sha256'),clock_timestamp(),0,p_purpose,metromax_private.otp_day());
   return jsonb_build_object('ok',true);
 end if;
 if c.purpose is distinct from p_purpose or c.guest_hash is distinct from me.token_hash or c.identity_hash is distinct from nh
 or c.issued<=clock_timestamp()-interval '5 minutes' or c.tries>=5 then return jsonb_build_object('reason','expired'); end if;
 if p_code !~ '^[0-9]{6}$' or c.proof<>extensions.hmac(p_token||p_code,h,'sha256') then
   update metromax_private.challenge set tries=tries+1 where phone=ph;
   return metromax_private.attempt_gate(nh,'otp','fail');
 end if;
 delete from metromax_private.challenge where phone=ph;
 update metromax_private.otp_daily set success_count=success_count+1,failed_count=failed_count-1
 where identity_hash=nh and "lastDayGet"=c.quota_day and failed_count>0;
 if not known or p_purpose='change' then
 v_key:=public.kyc_secret('ehrazino_api_key');
 if nullif(v_key,'') is null then return jsonb_build_object('reason','unavailable'); end if;
     if (select count(*) from public.kyc_attempt a where a.user_id = me.user_id and a.created_at > now() - interval '1 day')
       >= public.setting_int('kyc_attempts_per_day', 3) then return jsonb_build_object('ok', false, 'reason', 'too_many'); end if;
    if (select count(*) from public.kyc_attempt a where a.created_at > now() - interval '1 day')
       >= public.setting_int('kyc_calls_per_day_max', 200) then return jsonb_build_object('ok', false, 'reason', 'busy'); end if;
    perform extensions.http_set_curlopt('CURLOPT_TIMEOUT_MS', '20000');
    begin
        v_response := extensions.http(('POST', 'https://ehrazino.com/api/v1/shahkar/',
            array[extensions.http_header('Authorization', 'Bearer ' || v_key)], 'application/json',
            jsonb_build_object('nationalCode', v_code, 'mobile', v_mobile)::text)::extensions.http_request);
        v_body := v_response.content::jsonb;
    exception when others then
        v_body := null;
    end;
    v_outcome := public.shahkar_outcome(v_response.status, v_body);
    insert into public.kyc_attempt(user_id, outcome, http_status, request_id, charged_rial)
        values (me.user_id, v_outcome, v_response.status, v_body->>'requestId', (v_body->'billing'->>'amountRial')::bigint);
    if v_outcome = 'error' then return jsonb_build_object('ok', false, 'reason', 'service'); end if;

 if v_outcome is distinct from 'matched' then return jsonb_build_object('reason','mismatch'); end if;
 if p_purpose='change' then
   update public.app_user set mobile_hash=ph,mobile_encrypted=extensions.pgp_sym_encrypt(p_mobile,public.kyc_secret('kyc_seal_key'))
   where user_id=owner_row.user_id;
   update metromax_private.login_secret set password_digest=null where uid=owner_row.user_id;
 end if;
 end if;
 perform metromax_private.attempt_gate(nh,'otp','success');
 perform metromax_private.attempt_gate(nh,'lookup','success');
 if me.kyc_level<>0 then
   answer:=jsonb_build_object('ok',true,'token',p_token,'user_id',me.user_id);
 else
   answer:=metromax_private.finish_verified_login(p_token,p_national,p_mobile);
 end if;
 if answer->>'ok'='true' then
   insert into metromax_private.login_secret(uid,otp_verified_at) values((answer->>'user_id')::bigint,clock_timestamp())
   on conflict(uid) do update set otp_verified_at=excluded.otp_verified_at;
 end if;
 return answer;
end $$;
revoke all on function public.login_flow(text,text,text,text,text) from public;
grant execute on function public.login_flow(text,text,text,text,text) to anon,authenticated;
-- Retire the earlier SMS endpoint even on installations upgraded from 1.1.140.
do $$ begin
 if to_regprocedure('public.login_code(text,text,text,text)') is not null then
   revoke all on function public.login_code(text,text,text,text) from public,anon,authenticated;
 end if;
end $$;

