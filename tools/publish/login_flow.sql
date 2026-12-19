-- Retire unscoped grants, including outstanding legacy challenges on first migration.
create table if not exists metromax_private.login_grant(
 identity_hash bytea primary key, phone bytea not null, session_hash bytea not null,
 subject bigint not null, purpose text not null, proof bytea not null, expires timestamptz not null);
revoke all on metromax_private.login_grant from public,anon,authenticated;
update metromax_private.login_secret set otp_verified_at=null where otp_verified_at is not null;
delete from metromax_private.challenge where to_regprocedure('public.login_flow_v4(text,text,text,text,text,text,text,uuid,boolean)') is null;

create or replace function public.login_flow(p_token text,p_national text,p_mobile text,p_purpose text,p_code text default null)
returns jsonb language sql as $$ select jsonb_build_object('reason','upgrade') $$;

create or replace function public.login_flow_v4(p_token text,p_national text,p_mobile text,p_purpose text,
 p_code text default null,p_grant text default null,p_password text default null,p_request uuid default gen_random_uuid(),p_resend boolean default false)
returns jsonb language plpgsql security definer set search_path='' as $$
declare
 me public.app_user; h text:=public.kyc_secret('kyc_hmac_key'); ph bytea; nh bytea;
 c metromax_private.challenge; pin text; answer jsonb;
 owner_row public.app_user; permit metromax_private.login_grant; nonce text; delivery text; known boolean; gate jsonb;
begin
 if p_request is null or octet_length(p_grant)>128 or octet_length(p_code)>32 then return jsonb_build_object('reason','invalid'); end if;
 perform pg_advisory_xact_lock(hashtextextended(p_request::text,2));
 if exists(select from metromax_private.reset_receipt where operation=p_request)
 then return public.account_status(p_token,p_request); end if;
 if exists(select from metromax_private.account_job where id=p_request) then
   if not exists(select from metromax_private.account_job j where j.id=p_request and j.purpose=p_purpose
     and session_hash=public.app_token_hash(p_token) and j.nh=extensions.hmac(p_national,h,'sha256')
     and j.ph=extensions.hmac(p_mobile,h,'sha256') and kind=case when p_code is null and p_purpose<>'match' then 'sms' else 'kyc' end)
   then return jsonb_build_object('reason','expired'); end if;
   return public.account_status(p_token,p_request);
 end if;
 select * into me from public.app_user where token_hash=public.app_token_hash(p_token) and status='active' for update;
 if not found then raise exception 'session_ended'; end if;
 if p_purpose in ('match','change') then
   if me.kyc_level<1 then return jsonb_build_object('reason','invalid'); end if;
   if not metromax_private.mobile_due(me.mobile_registered_at) then return jsonb_build_object('reason','month'); end if;
   -- The sealed national code is the account's. A typed value cannot replace it or choose another person.
   begin
     p_national:=extensions.pgp_sym_decrypt(me.national_code_encrypted,public.kyc_secret('kyc_seal_key'));
   exception when others then return jsonb_build_object('reason','unavailable'); end;
   if p_national is null or not public.valid_national_code(p_national) then return jsonb_build_object('reason','unavailable'); end if;
 end if;
 if (me.kyc_level<>0 and p_purpose='register') or p_mobile is null or p_mobile !~ '^09[0-9]{9}$' or p_national is null
 or not public.valid_national_code(p_national) then return jsonb_build_object('reason','invalid'); end if;
 if nullif(h,'') is null then return jsonb_build_object('reason','unavailable'); end if;
 ph:=extensions.hmac(p_mobile,h,'sha256'); nh:=extensions.hmac(p_national,h,'sha256');
 perform pg_advisory_xact_lock(hashtextextended(encode(ph,'hex'),1));
 perform pg_advisory_xact_lock(hashtextextended(encode(nh,'hex'),0));
 if p_purpose is null or p_purpose not in ('register','recover','match','change') then return jsonb_build_object('reason','invalid'); end if;
 if p_code is null and (p_grant is null or p_purpose='change') and not metromax_private.allowed(extensions.hmac('lookup:'||me.device_id,h,'sha256'),15)
 then return jsonb_build_object('reason','too_many'); end if;
 select * into owner_row from public.app_user where national_code_hash=nh for update;
 known:=found;
 if known and (owner_row.status<>'active' or owner_row.kyc_level<1 or owner_row.app_id not in (me.app_id,'ir.metromax'))
 then return jsonb_build_object('reason','conflict'); end if;
 if me.kyc_level<>0 and me.user_id is distinct from owner_row.user_id then return jsonb_build_object('reason','invalid'); end if;
 if p_grant is not null then
   select * into permit from metromax_private.login_grant where identity_hash=nh for update;
   if not found or permit.session_hash<>me.token_hash or permit.expires<=clock_timestamp()
      or permit.proof<>extensions.hmac(p_grant,h,'sha256')
      or permit.subject<>coalesce(owner_row.user_id,me.user_id)
   then return jsonb_build_object('reason','expired'); end if;
   if p_purpose='change' then
     if permit.purpose<>'match' or permit.phone<>ph then return jsonb_build_object('reason','reauth'); end if;
   else
     if permit.purpose<>p_purpose or permit.phone<>ph or p_purpose not in ('register','recover')
        or (p_purpose='register' and known) or (p_purpose='recover' and (not known or owner_row.mobile_hash is distinct from ph))
        or exists(select from public.app_user where mobile_hash=ph and national_code_hash is distinct from nh)
     then return jsonb_build_object('reason','expired'); end if;
     if p_password is null or length(p_password)<6 or btrim(p_password)='' or octet_length(p_password)>72
     then return jsonb_build_object('reason','weak'); end if;
     if p_purpose='register' then
       answer:=metromax_private.finish_verified_login(p_token,p_national,p_mobile);
       if answer->>'registered' is distinct from 'true' then raise exception 'registration_conflict'; end if;
     else
       if exists(select from metromax_private.login_secret where uid=permit.subject and reset_day=(now() at time zone 'Asia/Tehran')::date)
       then return jsonb_build_object('reason','daily'); end if;
       update public.app_user set token_hash=extensions.gen_random_bytes(32),session_version=session_version+1 where user_id=permit.subject;
       insert into metromax_private.reset_receipt values(p_request,me.token_hash,clock_timestamp()+interval '10 minutes');
       answer:=jsonb_build_object('ok',true,'saved',true);
     end if;
     insert into metromax_private.login_secret(uid,password_digest,reset_day)
       values(permit.subject,extensions.crypt(p_password,extensions.gen_salt('bf',12)),
        case when known then (now() at time zone 'Asia/Tehran')::date end)
       on conflict(uid) do update set password_digest=excluded.password_digest,reset_day=excluded.reset_day,otp_verified_at=null;
     perform metromax_private.attempt_gate(nh,'password','success');
     delete from metromax_private.login_grant where identity_hash=nh;
     delete from metromax_private.challenge where identity_hash=nh;
     return answer;
   end if;
 elsif p_purpose='change' then return jsonb_build_object('reason','reauth');
 end if;
 if p_purpose='match' then
   if p_code is not null then return jsonb_build_object('reason','invalid'); end if;
   gate:=metromax_private.attempt_gate(nh,'password','check');
   if gate is not null then return gate; end if;
   if p_password is null or octet_length(p_password)>72 or not exists(
      select from metromax_private.login_secret where uid=me.user_id and password_digest is not null
      and extensions.crypt(p_password,password_digest)=password_digest)
   then return metromax_private.attempt_gate(nh,'password','fail'); end if;
   perform metromax_private.attempt_gate(nh,'password','success');
 end if;
 if p_code is null then
   gate:=metromax_private.attempt_gate(nh,'lookup','check');
   if gate is not null then return gate; end if;
   if known and p_purpose='register' and owner_row.mobile_hash=ph then
     return metromax_private.attempt_gate(nh,'lookup','touch') || jsonb_build_object('reason','password');
   end if;
   if not known and p_purpose<>'register' then
     return metromax_private.attempt_gate(nh,'lookup','fail') || jsonb_build_object('reason','conflict');
   end if;
 elsif known <> (p_purpose<>'register') then return jsonb_build_object('reason','expired');
 end if;
 -- A mismatched pair spaces retries but must not escalate the victim's lock. Password and OTP failures still do.
 if known and owner_row.mobile_hash is distinct from ph and p_purpose not in ('match','change') then
   return metromax_private.attempt_gate(nh,'lookup','touch') || jsonb_build_object('reason','conflict');
 end if;
 if exists(select 1 from public.app_user where mobile_hash=ph and national_code_hash is distinct from nh)
 then return metromax_private.attempt_gate(nh,'lookup','touch') || jsonb_build_object('reason','conflict'); end if;
 if p_purpose in ('match','change') and owner_row.mobile_hash=ph then
   return metromax_private.attempt_gate(nh,'lookup','touch') || jsonb_build_object('reason','invalid');
 end if;
 if p_purpose='recover' and exists(select from metromax_private.login_secret where uid=owner_row.user_id
 and reset_day=(now() at time zone 'Asia/Tehran')::date and password_digest is not null)
 then return jsonb_build_object('reason','daily'); end if;
 gate:=metromax_private.attempt_gate(nh,'otp','check');
 if gate is not null then return gate; end if;
 select * into c from metromax_private.challenge where phone=ph for update;
 if p_code is null then
   if p_purpose='match' then
     -- A pending change may be resumed only after rechecking the account password.
     select j.id::text into nonce from metromax_private.account_job j
       join metromax_private.login_grant g on g.identity_hash=j.nh and g.phone=j.ph and g.session_hash=j.session_hash
       where j.purpose='match' and j.state='done' and j.nh=me.national_code_hash and j.ph=extensions.hmac(p_mobile,h,'sha256') and j.session_hash=me.token_hash
       and g.purpose='match' and g.expires>clock_timestamp() and j.finished>clock_timestamp()-interval '10 minutes'
       order by j.finished desc limit 1;
     if found then return public.account_status(p_token,nonce::uuid); end if;
     -- Check the same SMS limits before Shahkar without spending a delivery on mismatch.
     if c.issued>clock_timestamp()-interval '60 seconds'
     or not metromax_private.allowed(ph,5) or not metromax_private.allowed(me.token_hash,5)
     then return jsonb_build_object('reason','too_many'); end if;
     delivery:=metromax_private.reserve_otp(nh,ph,me.device_id,h,true);
     if delivery is distinct from 'allowed' then return jsonb_build_object('reason',delivery); end if;
     return metromax_private.reserve_account('kyc','match',me,nh,ph,p_request,
       jsonb_build_object('national',p_national,'mobile',p_mobile));
   end if;
   -- Reopening the same verified destination resumes without sending another message.
   if not coalesce(p_resend,false) and c.identity_hash=nh and c.guest_hash=me.token_hash
      and c.purpose=p_purpose and c.tries<5 and c.issued>clock_timestamp()-interval '5 minutes' then
      return jsonb_build_object('ok',true,
        'ttl',greatest(0,ceil(extract(epoch from c.issued+interval '5 minutes'-clock_timestamp()))::integer),
        'resend',greatest(0,ceil(extract(epoch from c.issued+interval '60 seconds'-clock_timestamp()))::integer));
   end if;
   perform metromax_private.attempt_gate(nh,'lookup','touch');
   delete from metromax_private.login_limit where started < now()-interval '1 day';
   if c.issued>clock_timestamp()-interval '60 seconds'
   or not metromax_private.allowed(ph,5) or not metromax_private.allowed(me.token_hash,5)
   then return jsonb_build_object('reason','too_many'); end if;
   pin:=lpad(((('x'||encode(extensions.gen_random_bytes(4),'hex'))::bit(32)::bigint)%1000000)::text,6,'0');
   begin
     delivery:=metromax_private.reserve_otp(nh,ph,me.device_id,h,false);
     if delivery<>'reserved' then return jsonb_build_object('reason',delivery); end if;
     answer:=metromax_private.reserve_account('sms',p_purpose,me,nh,ph,p_request,jsonb_build_object(
      'mobile',p_mobile,'pin',pin,'proof',encode(extensions.hmac(p_token||pin,h,'sha256'),'hex')));
     if answer->>'reason'='unavailable' then raise exception 'unavailable' using errcode='P0142'; end if;
     if not (answer ? 'job') then raise exception 'limit' using errcode='P0141'; end if;
     delete from metromax_private.challenge where phone=ph or identity_hash=nh or issued<=now()-interval '5 minutes';
     if p_purpose<>'change' then delete from metromax_private.login_grant where identity_hash=nh; end if;
     return answer;
   exception when sqlstate 'P0142' then return jsonb_build_object('reason','unavailable');
             when sqlstate 'P0141' then return jsonb_build_object('reason','busy'); end;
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
 if p_purpose='change' then
   update public.app_user set mobile_hash=ph,mobile_encrypted=extensions.pgp_sym_encrypt(p_mobile,public.kyc_secret('kyc_seal_key'))
     where user_id=me.user_id and national_code_hash=nh;
   delete from metromax_private.login_grant where identity_hash=nh;
   perform metromax_private.attempt_gate(nh,'otp','success');
   perform metromax_private.attempt_gate(nh,'lookup','success');
   insert into metromax_private.grant_receipt(operation,session_hash,sealed,expires)
    values(p_request,me.token_hash,null,clock_timestamp()+interval '10 minutes')
   on conflict(operation) do nothing;
   return jsonb_build_object('ok',true);
 end if;
 if not known then
 return metromax_private.reserve_account('kyc',p_purpose,me,nh,ph,p_request,jsonb_build_object('national',p_national,'mobile',p_mobile));
 end if;
 perform metromax_private.attempt_gate(nh,'otp','success');
 perform metromax_private.attempt_gate(nh,'lookup','success');
 nonce:=encode(extensions.gen_random_bytes(32),'hex');
 delete from metromax_private.login_grant where identity_hash=nh or expires<=clock_timestamp();
 insert into metromax_private.login_grant values(nh,ph,me.token_hash,coalesce(owner_row.user_id,me.user_id),
   p_purpose,extensions.hmac(nonce,h,'sha256'),clock_timestamp()+interval '10 minutes');
 begin
   insert into metromax_private.grant_receipt(operation,session_hash,sealed,expires)
    values(p_request,me.token_hash,extensions.pgp_sym_encrypt(nonce,public.kyc_secret('kyc_seal_key')),
     clock_timestamp()+interval '10 minutes')
   on conflict(operation) do nothing;
 exception when others then null;
 end;
 return jsonb_build_object('ok',true,'grant',nonce);
end $$;
revoke all on function public.login_flow_v4(text,text,text,text,text,text,text,uuid,boolean) from public;
grant execute on function public.login_flow_v4(text,text,text,text,text,text,text,uuid,boolean) to anon,authenticated;
revoke all on function public.login_flow(text,text,text,text,text) from public;
grant execute on function public.login_flow(text,text,text,text,text) to anon,authenticated;
-- Retire the earlier SMS endpoint even on installations upgraded from 1.1.140.
do $$ begin
 if to_regprocedure('public.login_code(text,text,text,text)') is not null then
   revoke all on function public.login_code(text,text,text,text) from public,anon,authenticated;
 end if;
end $$;


-- Only a private worker may run this function, after a durable dispatch claim.
create or replace function metromax_private.dispatch_account(j metromax_private.account_job)
returns text language plpgsql set search_path='' as $$
declare
 seal text:=public.kyc_secret('kyc_seal_key'); body jsonb:=extensions.pgp_sym_decrypt(j.payload,seal)::jsonb;
 v_key text:=public.kyc_secret('ehrazino_api_key'); v_code text:=body->>'national'; v_mobile text:=body->>'mobile';
 v_response extensions.http_response; v_body jsonb; v_outcome text; nonce text;
begin
 if not exists(select from public.app_user where user_id=j.uid and token_hash=j.session_hash and status='active')
 then return 'expired'; end if;
 if exists(select 1 from metromax_private.account_budget
    where halted or (j.kind='sms' and halt_sms) or (j.kind='kyc' and halt_shahkar))
 then return 'expired'; end if;
 if j.purpose in ('match','change') and (not exists(select from public.app_user where user_id=j.uid
    and national_code_hash=j.nh and metromax_private.mobile_due(mobile_registered_at))
    or exists(select from public.app_user where mobile_hash=j.ph)) then return 'expired'; end if;
 if j.purpose='change' and not exists(select from metromax_private.login_grant where identity_hash=j.nh
   and purpose='match' and phone=j.ph and session_hash=j.session_hash and expires>clock_timestamp())
 then return 'expired'; end if;
 if j.kind='sms' then
   if metromax_private.deliver_sms(v_mobile,body->>'pin') is not true then return 'unknown'; end if;
   insert into metromax_private.challenge values(j.ph,j.nh,j.session_hash,decode(body->>'proof','hex'),
      clock_timestamp(),0,j.purpose,j.day_id);
   return 'done';
 end if;
    perform extensions.http_set_curlopt('CURLOPT_TIMEOUT_MS', '20000');
    begin
        v_response := extensions.http(('POST', 'https://ehrazino.com/api/v1/shahkar/',
            array[extensions.http_header('Authorization', 'Bearer ' || v_key)], 'application/json',
            jsonb_build_object('nationalCode', v_code, 'mobile', v_mobile)::text)::extensions.http_request);
    exception when others then
        v_response := null;
    end;
    if v_response is null then
        begin
            insert into public.kyc_attempt(user_id, outcome, http_status, request_id, charged_rial)
                values (j.uid, 'error', null, null, null);
        exception when others then null;
        end;
        if to_regprocedure('metromax_private.note_shahkar_billing(jsonb,integer)') is not null then
            begin
                perform metromax_private.note_shahkar_billing(null, null);
            exception when others then null;
            end;
        end if;
        return 'unknown';
    end if;
    begin
        v_body := v_response.content::jsonb;
    exception when others then
        v_body := null;
    end;
    v_outcome := public.shahkar_outcome(v_response.status, v_body);
    begin
        insert into public.kyc_attempt(user_id, outcome, http_status, request_id, charged_rial)
            values (j.uid, v_outcome, v_response.status, v_body->>'requestId',
                case when jsonb_typeof(v_body->'billing'->'amountRial') = 'number'
                     then (v_body->'billing'->>'amountRial')::bigint end);
    exception when others then null;
    end;
    if to_regprocedure('metromax_private.note_shahkar_billing(jsonb,integer)') is not null then
      begin
        perform metromax_private.note_shahkar_billing(v_body, v_response.status);
      exception when others then null;
      end;
    end if;

 if v_outcome='error' then return 'unknown'; end if;
 if v_outcome is distinct from 'matched' then return 'mismatch'; end if;
 perform 1 from public.app_user where user_id=j.uid and token_hash=j.session_hash and status='active' for update;
 if not found then return 'expired'; end if;
 perform pg_advisory_xact_lock(hashtextextended(encode(j.ph,'hex'),1));
 perform pg_advisory_xact_lock(hashtextextended(encode(j.nh,'hex'),0));
 if exists(select from public.app_user where mobile_hash=j.ph) then return 'conflict'; end if;
 if j.purpose='match' then
   if not exists(select from public.app_user where user_id=j.uid and national_code_hash=j.nh
      and metromax_private.mobile_due(mobile_registered_at)) then return 'expired'; end if;
   delete from metromax_private.challenge where identity_hash=j.nh;
   delete from metromax_private.login_grant where identity_hash=j.nh;
 elsif exists(select from public.app_user where national_code_hash=j.nh) then return 'conflict';
 end if;
 nonce:=encode(extensions.gen_random_bytes(32),'hex');
 insert into metromax_private.login_grant values(j.nh,j.ph,j.session_hash,j.uid,j.purpose,
    extensions.hmac(nonce,public.kyc_secret('kyc_hmac_key'),'sha256'),clock_timestamp()+interval '10 minutes');
 update metromax_private.account_job set result=extensions.pgp_sym_encrypt(nonce,seal) where id=j.id;
 perform metromax_private.attempt_gate(j.nh,'otp','success');
 perform metromax_private.attempt_gate(j.nh,'lookup','success');
 return 'done';
end $$;

-- The encrypted claim stays private and belongs to the backend that committed it.
create table if not exists metromax_private.account_dispatch_claim(
 job_id uuid primary key references metromax_private.account_job(id) on delete cascade,
 job metromax_private.account_job not null, backend_pid integer not null,
 backend_started timestamptz not null);
revoke all on metromax_private.account_dispatch_claim from public,anon,authenticated;

-- A definer helper can access the queue without granting its caller access to account data.
create or replace function metromax_private.claim_account_job()
returns uuid language plpgsql security definer set search_path='' as $$
declare j metromax_private.account_job;
begin
 delete from metromax_private.login_grant where expires<=now();
 delete from metromax_private.reset_receipt where expires<=now();
 delete from metromax_private.grant_receipt where expires<=now();
 delete from metromax_private.account_job where created<now()-interval '31 days' and state not in ('unknown','dispatching','queued');
 update metromax_private.account_job set result=null where result is not null and finished<now()-interval '10 minutes';
 update metromax_private.account_job set state='unknown',payload=null where state='dispatching' and created<now()-interval '3 minutes';
 delete from metromax_private.account_dispatch_claim c using metromax_private.account_job q
   where q.id=c.job_id and q.state<>'dispatching';
 update metromax_private.account_job set state='expired',payload=null
   where state='queued' and (created<now()-interval '1 minute' or day_id<>metromax_private.otp_day());
 if exists(select from metromax_private.account_budget where halted) then return null; end if;
 select * into j from metromax_private.account_job where state='queued' order by created limit 1 for update skip locked;
 if not found then return null; end if;
 update metromax_private.account_job set state='dispatching',payload=null where id=j.id;
 insert into metromax_private.account_dispatch_claim values
   (j.id,j,pg_backend_pid(),(select backend_start from pg_stat_activity where pid=pg_backend_pid()));
 return j.id;
end $$;

-- Consume only an already committed claim owned by this backend. No caller-supplied payload.
create or replace function metromax_private.finish_account_job(p_job uuid)
returns boolean language plpgsql security definer set search_path='' as $$
declare j metromax_private.account_job; outcome text; lock_key integer:=hashtext(p_job::text);
begin
 perform 1 from metromax_private.account_job where id=p_job and state='dispatching' for update;
 if not found then return false; end if;
 -- A session lock survives an aborted transaction. Never repeat an ambiguous dispatch in this backend.
 if exists(select from pg_locks where locktype='advisory' and pid=pg_backend_pid()
     and classid=8142105::oid and objid=(lock_key::bigint & 4294967295)::oid and objsubid=2 and granted)
 then return false; end if;
 delete from metromax_private.account_dispatch_claim
   where job_id=p_job and backend_pid=pg_backend_pid()
     and backend_started=(select backend_start from pg_stat_activity where pid=pg_backend_pid())
   returning (job).* into j;
 if not found then return false; end if;
 perform pg_advisory_lock(8142105,lock_key);
 begin
   outcome:=metromax_private.dispatch_account(j);
 exception when others then outcome:='unknown';
 end;
 update metromax_private.account_job set state=outcome,finished=clock_timestamp() where id=j.id;
 return true;
end $$;

-- Only the invoker procedure controls transactions. A lost backend cannot resume a claim.
create or replace procedure metromax_private.run_account_job()
language plpgsql as $$
declare job_id uuid; finished boolean;
begin
 job_id:=metromax_private.claim_account_job();
 commit;
 if job_id is null then return; end if;
 finished:=metromax_private.finish_account_job(job_id);
 commit;
 if finished then perform pg_advisory_unlock(8142105,hashtext(job_id::text)); end if;
end $$;
revoke all on procedure metromax_private.run_account_job() from public,anon,authenticated;
revoke all on function metromax_private.dispatch_account(metromax_private.account_job),
 metromax_private.reserve_account(text,text,public.app_user,bytea,bytea,uuid,jsonb),
 metromax_private.claim_account_job(),metromax_private.finish_account_job(uuid)
 from public,anon,authenticated;
