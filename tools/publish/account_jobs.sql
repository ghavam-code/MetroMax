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

-- enabled is the optional rial cap. halted is the separate emergency stop.
create table if not exists metromax_private.account_budget(
 singleton boolean primary key default true check(singleton),
 enabled boolean not null default false, halted boolean not null default true,
 daily bigint not null default 0, sms bigint not null default 0, shahkar bigint not null default 0);
alter table metromax_private.account_budget add column if not exists halted boolean not null default true;
insert into metromax_private.account_budget default values on conflict do nothing;
create table if not exists metromax_private.account_job(
 id uuid primary key default gen_random_uuid(), created timestamptz not null default clock_timestamp(),
 day_id integer not null, reserved bigint not null, kind text not null, purpose text not null,
 uid bigint not null, session_hash bytea not null, nh bytea not null, ph bytea not null,
 payload bytea, state text not null default 'queued', finished timestamptz, result bytea);
create index if not exists account_job_day on metromax_private.account_job(day_id);
create index if not exists account_job_pending on metromax_private.account_job(created)
 where state in ('queued','dispatching','unknown');
alter table metromax_private.account_job add column if not exists hold_state text not null default 'held';
revoke all on metromax_private.account_budget,metromax_private.account_job from public,anon,authenticated;

-- The budget row serializes reservations, never provider calls. No refund on ambiguous delivery.
create or replace function metromax_private.reserve_account(kind_in text, purpose_in text, actor public.app_user,
 identity_key bytea, phone_key bytea, operation uuid, body jsonb)
returns jsonb language plpgsql set search_path='' as $$
declare b metromax_private.account_budget; cost bigint; required_cost numeric; id_out uuid;
 d integer:=metromax_private.otp_day(); covered boolean:=false; cover uuid;
begin
 select * into strict b from metromax_private.account_budget for update;
 if b.halted then return jsonb_build_object('reason','busy'); end if;
 cost:=0; required_cost:=0;
 if nullif(public.kyc_secret('kyc_seal_key'),'') is null then return jsonb_build_object('reason','unavailable'); end if;
 if purpose_in in ('match','register') and nullif(public.kyc_secret('ehrazino_api_key'),'') is null
 then return jsonb_build_object('reason','unavailable'); end if;
 if b.enabled then
   cost:=case when kind_in='sms' then b.sms else b.shahkar end;
   required_cost:=cost;
   if purpose_in in ('match','register') and (b.shahkar<=0 or b.sms<=0) then
     return jsonb_build_object('reason','busy'); end if;
   -- A second leg spends one open hold for this session, identity, phone and permit. Old totals do not qualify.
   if purpose_in='register' and kind_in='kyc' then
     select id into cover from metromax_private.account_job
      where session_hash=actor.token_hash and nh=identity_key and ph=phone_key and day_id=d
        and purpose='register' and kind='sms' and hold_state='held' and reserved>=b.sms+b.shahkar
      order by created desc limit 1 for update;
     if cover is not null then cost:=0; covered:=true; end if;
   elsif purpose_in='change' and kind_in='sms' then
     select j.id into cover from metromax_private.account_job j
      where j.session_hash=actor.token_hash and j.nh=identity_key and j.ph=phone_key and j.day_id=d
        and j.purpose='match' and j.kind='kyc' and j.hold_state='held' and j.reserved>=b.sms+b.shahkar
        and exists(select 1 from metromax_private.login_grant g
          where g.session_hash=actor.token_hash and g.identity_hash=identity_key and g.phone=phone_key
            and g.purpose='match' and g.expires>clock_timestamp())
      order by j.created desc limit 1 for update;
     if cover is not null then cost:=0; covered:=true; end if;
   elsif purpose_in='register' and kind_in='sms' and exists(select 1 from metromax_private.account_job
        where session_hash=actor.token_hash and nh=identity_key and ph=phone_key and day_id=d
          and purpose='register' and kind='sms' and hold_state='held' and reserved>=b.sms+b.shahkar) then
     cost:=b.sms;
   elsif (purpose_in='register' and kind_in='sms') or (purpose_in='match' and kind_in='kyc') then
     cost:=b.sms+b.shahkar;
   end if;
   if (not covered and cost<=0) or (cost>0 and cost+(select coalesce(sum(reserved),0)
      from metromax_private.account_job where day_id=d and hold_state in ('held','consumed'))>b.daily)
   then return jsonb_build_object('reason','busy'); end if;
 end if;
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
 insert into metromax_private.account_job(id,day_id,reserved,kind,purpose,uid,session_hash,nh,ph,payload,hold_state)
 values(operation,d,cost,kind_in,purpose_in,actor.user_id,actor.token_hash,identity_key,phone_key,
   extensions.pgp_sym_encrypt(body::text,public.kyc_secret('kyc_seal_key')),
   case when covered then 'consumed' else 'held' end) returning id into id_out;
 if cover is not null then
   update metromax_private.account_job set hold_state='consumed' where id=cover and hold_state='held';
 end if;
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
