-- Apply after schema_v2 in a single transaction. No client can read the tables or call the provider.
create table if not exists metromax_private.login_secret(
 uid bigint primary key references public.app_user on delete cascade,
 password_digest text, otp_verified_at timestamptz);
create table if not exists metromax_private.challenge(
 phone bytea primary key, identity_hash bytea not null, guest_hash bytea not null,
 proof bytea not null, issued timestamptz not null, tries integer not null default 0);
create table if not exists metromax_private.login_limit(
 bucket bytea primary key, started timestamptz not null, hits integer not null);
revoke all on metromax_private.login_secret, metromax_private.challenge, metromax_private.login_limit from public,anon,authenticated;

-- Atomic per-identity and per-installation limits. Never store the input as a bucket name.
create or replace function metromax_private.allowed(k bytea, maximum integer) returns boolean
language plpgsql set search_path='' as $$
declare n integer;
begin
 insert into metromax_private.login_limit as l values(k,now(),1)
 on conflict(bucket) do update set
 hits=case when l.started<=now()-interval '15 minutes' then 1 else l.hits+1 end,
 started=case when l.started<=now()-interval '15 minutes' then now() else l.started end
 returning hits into n;
 return n<=maximum;
end $$;

-- Deliberately unavailable until the SMS adapter is configured. Never return the code to a client.
do $install$ begin
 if to_regprocedure('metromax_private.deliver_sms(text,text)') is null then
   create function metromax_private.deliver_sms(mobile text, code text) returns boolean
   language sql set search_path='' as $$ select false $$;
 end if;
end $install$;

-- Caller holds the account lock. One bucket per identity and proof, regardless of login alias.
alter table metromax_private.login_secret add column if not exists reset_day date;
create table if not exists metromax_private.attempt(
 identity_key bytea, kind text, failures int not null default 0, cycle int not null default 0,
 retry_at timestamptz not null default 'epoch', primary key(identity_key,kind));
revoke all on metromax_private.attempt from public,anon,authenticated;

create or replace function metromax_private.attempt_gate(k bytea, scope text, outcome text)
returns jsonb language plpgsql set search_path='' as $$
declare a metromax_private.attempt; seconds bigint;
begin
 if outcome='success' then
   delete from metromax_private.attempt where identity_key=k and kind=scope;
   return null;
 end if;
 insert into metromax_private.attempt(identity_key,kind) values(k,scope) on conflict do nothing;
 select * into strict a from metromax_private.attempt where identity_key=k and kind=scope for update;
 seconds:=ceil(extract(epoch from a.retry_at-clock_timestamp()));
 if seconds>0 then return jsonb_build_object('reason','wait','seconds',seconds); end if;
 if outcome='check' then return null; end if;
 seconds:=5;
 if outcome='fail' then
   a.failures:=a.failures+1;
   if a.failures>=5 then
     seconds:=3600*(1::bigint<<least(a.cycle,20));
     a.cycle:=least(a.cycle+1,20);
     a.failures:=0;
   end if;
 end if;
 update metromax_private.attempt set failures=a.failures,cycle=a.cycle,
 retry_at=clock_timestamp()+seconds*interval '1 second' where identity_key=k and kind=scope;
 return jsonb_build_object('reason','wrong','seconds',seconds);
end $$;
revoke all on function metromax_private.attempt_gate(bytea,text,text) from public,anon,authenticated;

-- A guest must prove knowledge of the password. Rotate both credentials under row locks.
create or replace function public.login_password(p_token text,p_login text,p_password text)
returns jsonb language plpgsql security definer set search_path='' as $$
declare me public.app_user; owner_row public.app_user; digest text; fresh text; key_hash bytea;
 gate jsonb; bucket bytea;
 denied jsonb:=jsonb_build_object('reason','denied');
begin
 select * into me from public.app_user where token_hash=public.app_token_hash(p_token) and status='active' for update;
 if not found then raise exception 'session_ended'; end if;
 if me.kyc_level<>0 then return jsonb_build_object('reason','session'); end if;
 if p_login is null or p_login !~ '^([0-9]{10}|09[0-9]{9})$'
 or p_password is null then return denied; end if;
 key_hash:=extensions.hmac(p_login,public.kyc_secret('kyc_hmac_key'),'sha256');
 if key_hash is null then return denied; end if;
 if not metromax_private.allowed(me.token_hash,30)
 then return jsonb_build_object('reason','too_many'); end if;
 select * into owner_row from public.app_user where app_id in (me.app_id,'ir.metromax') and status='active' and kyc_level>=1
 and (mobile_hash=key_hash or national_code_hash=key_hash) order by (app_id=me.app_id) desc limit 1 for update;
 bucket:=coalesce(owner_row.national_code_hash,key_hash);
 gate:=metromax_private.attempt_gate(bucket,'password','check');
 if gate is not null then return gate; end if;
 select password_digest into digest from metromax_private.login_secret where uid=owner_row.user_id;
 if octet_length(p_password)>72 or extensions.crypt(p_password,coalesce(digest,extensions.gen_salt('bf',12))) is distinct from digest
 or digest is null then return metromax_private.attempt_gate(bucket,'password','fail'); end if;
 perform metromax_private.attempt_gate(bucket,'password','success');
 perform metromax_private.attempt_gate(bucket,'lookup','success');
 perform metromax_private.attempt_gate(bucket,'otp','success');
 fresh:=encode(extensions.gen_random_bytes(32),'hex');
 update public.app_user set token_hash=extensions.gen_random_bytes(32),session_version=session_version+1 where user_id=me.user_id;
 update public.app_user set token_hash=public.app_token_hash(fresh),session_version=session_version+1,
 device_changed_at=case when device_id<>me.device_id then now() else device_changed_at end,
 device_id=me.device_id,app_version=me.app_version,last_seen_at=now() where user_id=owner_row.user_id;
 update metromax_private.login_secret set otp_verified_at=null where uid=owner_row.user_id;
 return jsonb_build_object('ok',true,'token',fresh,'user_id',owner_row.user_id);
end $$;

-- A logged-in change requires both identifiers and the current password, even with a valid token.
create or replace function public.login_change(p_token text,p_device text,p_national text,p_mobile text,p_old text,p_password text)
returns jsonb language plpgsql security definer set search_path='' as $$
declare me public.app_user; digest text; gate jsonb; h text:=public.kyc_secret('kyc_hmac_key');
begin
 select * into me from public.app_user where token_hash=public.app_token_hash(p_token)
 and device_id=p_device and status='active' and kyc_level>=1 for update;
 if not found then raise exception 'session_ended'; end if;
 gate:=metromax_private.attempt_gate(me.national_code_hash,'password','check');
 if gate is not null then return gate; end if;
 select password_digest into digest from metromax_private.login_secret where uid=me.user_id;
 if digest is null then return jsonb_build_object('reason','reauth'); end if;
 if me.national_code_hash is distinct from extensions.hmac(p_national,h,'sha256')
 or me.mobile_hash is distinct from extensions.hmac(p_mobile,h,'sha256')
 or octet_length(p_old)>72 or extensions.crypt(p_old,digest) is distinct from digest
 then return metromax_private.attempt_gate(me.national_code_hash,'password','fail'); end if;
 if p_password is null or btrim(p_password)='' or length(p_password)<12 or octet_length(p_password)>72
 then return jsonb_build_object('reason','weak'); end if;
 update metromax_private.login_secret set password_digest=extensions.crypt(p_password,extensions.gen_salt('bf',12)),
 otp_verified_at=null where uid=me.user_id;
 perform metromax_private.attempt_gate(me.national_code_hash,'password','success');
 return jsonb_build_object('ok',true);
end $$;
revoke all on function public.login_change(text,text,text,text,text,text) from public;
grant execute on function public.login_change(text,text,text,text,text,text) to anon,authenticated;

-- Setting or resetting a password requires a recent OTP and Shahkar on this session.
create or replace function public.login_manage(p_token text,p_device text,p_action text,p_password text default null)
returns jsonb language plpgsql security definer set search_path='' as $$
declare me public.app_user;
begin
 select * into me from public.app_user where token_hash=public.app_token_hash(p_token)
 and device_id=p_device and status='active' and kyc_level>=1 for update;
 if not found then raise exception 'session_ended'; end if;
 if p_action='logout' then
   update public.app_user set token_hash=extensions.gen_random_bytes(32),session_version=session_version+1 where user_id=me.user_id;
 elsif p_action='set' then
   if exists(select from metromax_private.login_secret where uid=me.user_id and password_digest is not null and reset_day=(now() at time zone 'Asia/Tehran')::date)
   then return jsonb_build_object('reason','daily'); end if;
   if p_password is null or btrim(p_password)='' or length(p_password)<12 or octet_length(p_password)>72 then return jsonb_build_object('reason','weak'); end if;
   update metromax_private.login_secret set password_digest=extensions.crypt(p_password,extensions.gen_salt('bf',12)),
    reset_day=case when password_digest is null then reset_day else (now() at time zone 'Asia/Tehran')::date end,otp_verified_at=null where uid=me.user_id and otp_verified_at>clock_timestamp()-interval '10 minutes';
   if not found then return jsonb_build_object('reason','reauth'); end if;
   perform metromax_private.attempt_gate(me.national_code_hash,'password','success');
 elsif p_action is distinct from 'check' then return jsonb_build_object('reason','invalid'); end if;
 return jsonb_build_object('ok',true,'user_id',me.user_id);
end $$;
revoke all on function metromax_private.allowed(bytea,integer),metromax_private.deliver_sms(text,text) from public,anon,authenticated;
revoke all on function public.kyc_shahkar(text,text,text) from public,anon,authenticated;
revoke all on function public.login_manage(text,text,text,text),public.login_password(text,text,text) from public;
grant execute on function public.login_manage(text,text,text,text),public.login_password(text,text,text) to anon,authenticated;
