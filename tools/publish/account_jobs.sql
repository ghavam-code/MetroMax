-- NULL is deliberate for legacy accounts with no trustworthy registration date.
alter table public.app_user add column if not exists mobile_registered_at timestamptz;
create or replace function metromax_private.mobile_due(registered timestamptz, as_of timestamptz default statement_timestamp())
returns boolean language sql stable set search_path='' as $$
 select registered is null or (as_of at time zone 'Asia/Tehran') >=
     (registered at time zone 'Asia/Tehran') + interval '1 month'
$$;

-- Timestamp actual writes only, including initial registration. Never use installation time.
create or replace function metromax_private.stamp_mobile()
returns trigger language plpgsql set search_path='' as $$
begin
 if new.mobile_hash is not null and (tg_op='INSERT' or new.mobile_hash is distinct from old.mobile_hash) then
   if tg_op='UPDATE' and not metromax_private.mobile_due(old.mobile_registered_at) then
     raise exception 'mobile_not_due';
   end if;
   new.mobile_registered_at:=clock_timestamp();
 end if;
 return new;
end $$;
drop trigger if exists stamp_mobile on public.app_user;
create trigger stamp_mobile before insert or update of mobile_hash on public.app_user
 for each row execute function metromax_private.stamp_mobile();
revoke all on function metromax_private.stamp_mobile(),metromax_private.mobile_due(timestamptz,timestamptz)
 from public,anon,authenticated;

-- Emergency switches only. Rial prices are not decided here; the owner watches the provider panels.
create table if not exists metromax_private.account_budget(
 singleton boolean primary key default true check(singleton),
 halted boolean not null default true, halt_sms boolean not null default false,
 halt_shahkar boolean not null default false);
alter table metromax_private.account_budget add column if not exists halted boolean not null default true;
alter table metromax_private.account_budget add column if not exists halt_sms boolean not null default false;
alter table metromax_private.account_budget add column if not exists halt_shahkar boolean not null default false;
insert into metromax_private.account_budget(singleton) values(true) on conflict do nothing;
create table if not exists metromax_private.account_job(
 id uuid primary key default gen_random_uuid(), created timestamptz not null default clock_timestamp(),
 day_id integer not null, kind text not null, purpose text not null,
 uid bigint not null, session_hash bytea not null, nh bytea not null, ph bytea not null,
 payload bytea, state text not null default 'queued', finished timestamptz, result bytea);
create index if not exists account_job_day on metromax_private.account_job(day_id);
create index if not exists account_job_pending on metromax_private.account_job(created)
 where state in ('queued','dispatching','unknown');
-- Older local drafts stored a rial hold. Leave the column if it is already there; new decisions do not read it.
do $$ begin
 if exists(select 1 from information_schema.columns
    where table_schema='metromax_private' and table_name='account_job' and column_name='reserved') then
   execute 'alter table metromax_private.account_job alter column reserved set default 0';
 end if;
end $$;
revoke all on metromax_private.account_budget,metromax_private.account_job from public,anon,authenticated;

-- Queue one paid step. Count quotas stay in otp_daily and kyc_attempt; no rial reservation.
create or replace function metromax_private.reserve_account(kind_in text, purpose_in text, actor public.app_user,
 identity_key bytea, phone_key bytea, operation uuid, body jsonb)
returns jsonb language plpgsql set search_path='' as $$
declare b metromax_private.account_budget; id_out uuid; d integer:=metromax_private.otp_day();
begin
 select * into strict b from metromax_private.account_budget for update;
 if b.halted or (kind_in='sms' and b.halt_sms) or (kind_in='kyc' and b.halt_shahkar)
    or (purpose_in='register' and kind_in='sms' and b.halt_shahkar)
    or (purpose_in='match' and b.halt_sms)
 then return jsonb_build_object('reason','unavailable'); end if;
 if nullif(public.kyc_secret('kyc_seal_key'),'') is null then return jsonb_build_object('reason','unavailable'); end if;
 if purpose_in in ('match','register') and nullif(public.kyc_secret('ehrazino_api_key'),'') is null
 then return jsonb_build_object('reason','unavailable'); end if;
 if exists(select from metromax_private.account_job where (nh=identity_key or ph=phone_key)
     and state in ('queued','dispatching','unknown')) then return jsonb_build_object('reason','busy'); end if;
 if purpose_in in ('match','register') and (
   (select count(*) from public.kyc_attempt where user_id=actor.user_id and created_at>now()-interval '1 day')
     >=public.setting_int('kyc_attempts_per_day',3)
   or (select count(*) from public.kyc_attempt where created_at>now()-interval '1 day')
     >=public.setting_int('kyc_calls_per_day_max',200)
   or
   (select count(*) from metromax_private.account_job where kind='kyc' and (nh=identity_key or uid=actor.user_id)
     and created>now()-interval '1 day')>=public.setting_int('kyc_attempts_per_day',3)
   or (select count(*) from metromax_private.account_job where kind='kyc' and created>now()-interval '1 day')
     >=public.setting_int('kyc_calls_per_day_max',200))
 then return jsonb_build_object('reason','too_many'); end if;
 insert into metromax_private.account_job(id,day_id,kind,purpose,uid,session_hash,nh,ph,payload)
 values(operation,d,kind_in,purpose_in,actor.user_id,actor.token_hash,identity_key,phone_key,
   extensions.pgp_sym_encrypt(body::text,public.kyc_secret('kyc_seal_key'))) returning id into id_out;
 return jsonb_build_object('job',id_out);
end $$;

create table if not exists metromax_private.reset_receipt(
 operation uuid primary key, session_hash bytea not null, expires timestamptz not null);
create table if not exists metromax_private.grant_receipt(
 operation uuid primary key, session_hash bytea not null, sealed bytea, expires timestamptz not null);
revoke all on metromax_private.reset_receipt, metromax_private.grant_receipt from public,anon,authenticated;

-- Poll by random receipt and current session. Status can never dispatch or resend.
create or replace function public.account_status(p_token text,p_job uuid)
returns jsonb language plpgsql security definer set search_path='' as $$
declare j metromax_private.account_job; g metromax_private.grant_receipt; age integer;
begin
 if exists(select from metromax_private.reset_receipt where operation=p_job
    and session_hash=public.app_token_hash(p_token) and expires>clock_timestamp()) then
    return jsonb_build_object('ok',true,'saved',true);
 end if;
 select * into g from metromax_private.grant_receipt where operation=p_job
  and session_hash=public.app_token_hash(p_token) and expires>clock_timestamp();
 if found then
   if g.sealed is null then return jsonb_build_object('ok',true); end if;
   return jsonb_build_object('ok',true,'grant',extensions.pgp_sym_decrypt(g.sealed,public.kyc_secret('kyc_seal_key')));
 end if;
 select * into j from metromax_private.account_job where id=p_job and session_hash=public.app_token_hash(p_token);
 if not found or not exists(select from public.app_user where user_id=j.uid and token_hash=j.session_hash and status='active')
 then return jsonb_build_object('reason','expired'); end if;
 if j.state in ('queued','dispatching') then return jsonb_build_object('job',j.id); end if;
 if j.state<>'done' then return jsonb_build_object('reason',j.state); end if;
 age:=greatest(0,floor(extract(epoch from clock_timestamp()-j.finished))::integer);
 if j.kind='sms' then
   if not exists(select from metromax_private.challenge where guest_hash=j.session_hash and phone=j.ph
      and identity_hash=j.nh and purpose=j.purpose and issued between j.created and j.finished)
   then return jsonb_build_object('reason','expired'); end if;
   if age>=300 then return jsonb_build_object('reason','expired'); end if;
   return jsonb_build_object('ok',true,'ttl',300-age,'resend',greatest(0,60-age));
 end if;
 if age>=600 then return jsonb_build_object('reason','expired'); end if;
 return jsonb_build_object('ok',true,'grant',extensions.pgp_sym_decrypt(j.result,public.kyc_secret('kyc_seal_key')));
end $$;
revoke all on function public.account_status(text,uuid) from public;
grant execute on function public.account_status(text,uuid) to anon,authenticated;
