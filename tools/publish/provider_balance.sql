-- Provider balances for the owner and a future read-only tool. No identity, OTP, password or API key is stored.
create table if not exists metromax_private.provider_balance(
 provider text primary key check (provider in ('sms.ir','ehrazino')),
 reported_balance numeric, balance_unit text not null check (balance_unit in ('credit','rial')),
 available_balance numeric, available_at timestamptz, checked_at timestamptz, last_success_at timestamptz,
 status text not null default 'unknown', last_http_status integer, last_error_category text);
create table if not exists metromax_private.provider_balance_history(
 id bigserial primary key, provider text not null, reported_balance numeric not null,
 balance_unit text not null, recorded_at timestamptz not null default clock_timestamp(),
 source text not null check (source in ('response','probe')), request_reference text);
create table if not exists metromax_private.provider_probe(
 provider text primary key, min_interval interval not null default interval '60 seconds',
 last_attempt timestamptz);
insert into metromax_private.provider_probe(provider) values ('sms.ir'),('ehrazino')
 on conflict do nothing;
create table if not exists metromax_private.account_job_decision(
 job_id uuid primary key, decided_at timestamptz not null default clock_timestamp(),
 note text not null check (char_length(note) between 1 and 200));
alter table metromax_private.provider_balance add column if not exists available_at timestamptz;
create table if not exists metromax_private.provider_charge(
 id bigserial primary key, provider text not null, amount numeric, unit text not null,
 known boolean not null, recorded_at timestamptz not null default clock_timestamp(),
 check (unit in ('credit','rial')), check (known or amount is null));
revoke all on metromax_private.provider_balance, metromax_private.provider_balance_history,
 metromax_private.provider_charge,
 metromax_private.provider_probe, metromax_private.account_job_decision
 from public, anon, authenticated;

-- A failed reading updates the clock and the error only. It never writes zero over the last real balance.
create or replace function metromax_private.note_provider_balance(
 p_provider text, p_balance numeric, p_unit text, p_source text, p_http integer,
 p_error text, p_reference text, p_available numeric)
returns void language plpgsql set search_path='' as $$
declare seen timestamptz:=clock_timestamp();
begin
 if p_provider not in ('sms.ir','ehrazino') or p_unit not in ('credit','rial')
    or p_source not in ('response','probe') then return; end if;
 if p_balance is null then
   insert into metromax_private.provider_balance(provider,balance_unit,checked_at,status,last_http_status,last_error_category)
     values(p_provider,p_unit,clock_timestamp(),'error',p_http,left(p_error,40))
   on conflict(provider) do update set checked_at=clock_timestamp(),status='error',
     last_http_status=excluded.last_http_status,last_error_category=excluded.last_error_category;
   return;
 end if;
 insert into metromax_private.provider_balance(provider,reported_balance,balance_unit,available_balance,available_at,
   checked_at,last_success_at,status,last_http_status,last_error_category)
  values(p_provider,p_balance,p_unit,p_available,case when p_available is null then null else seen end,
   seen,seen,'ok',p_http,null)
 on conflict(provider) do update set reported_balance=excluded.reported_balance,balance_unit=excluded.balance_unit,
   available_balance=excluded.available_balance,available_at=excluded.available_at,
   checked_at=excluded.checked_at,last_success_at=excluded.last_success_at,status='ok',
   last_http_status=excluded.last_http_status,last_error_category=null;
 insert into metromax_private.provider_balance_history(provider,reported_balance,balance_unit,source,request_reference)
  values(p_provider,p_balance,p_unit,p_source,left(p_reference,80));
end $$;

-- Official SMS.ir field is data, a decimal credit. It is not a rial amount.
create or replace function metromax_private.probe_sms_credit()
returns void language plpgsql set search_path='' as $$
declare gap interval; recent timestamptz; key text; r extensions.http_response; body jsonb;
begin
 select min_interval,last_attempt into gap,recent from metromax_private.provider_probe where provider='sms.ir' for update;
 if recent is not null and recent>clock_timestamp()-gap then return; end if;
 update metromax_private.provider_probe set last_attempt=clock_timestamp() where provider='sms.ir';
 key:=btrim(public.kyc_secret('smsir_api_key'));
 if nullif(key,'') is null or key='PASTE_FULL_KEY_HERE' then
   perform metromax_private.note_provider_balance('sms.ir',null,'credit','probe',null,'not_configured',null,null);
   return;
 end if;
 begin
   perform extensions.http_set_curlopt('CURLOPT_TIMEOUT_MS','8000');
   r:=extensions.http(('GET','https://api.sms.ir/v1/credit',
     array[extensions.http_header('Accept','application/json'),extensions.http_header('x-api-key',key)],
     null,null)::extensions.http_request);
   body:=r.content::jsonb;
   if r.status=200 and (body->>'status')::integer=1 and jsonb_typeof(body->'data')='number' then
     perform metromax_private.note_provider_balance('sms.ir',(body->>'data')::numeric,'credit','probe',r.status,null,null,null);
   else
     perform metromax_private.note_provider_balance('sms.ir',null,'credit','probe',r.status,'bad_response',null,null);
   end if;
 exception when others then
   perform metromax_private.note_provider_balance('sms.ir',null,'credit','probe',null,'unreachable',null,null);
 end;
end $$;

-- Official balance endpoint. billing.balanceRial on a charged call is recorded separately.
create or replace function metromax_private.probe_shahkar_balance()
returns void language plpgsql set search_path='' as $$
declare gap interval; recent timestamptz; key text; r extensions.http_response; body jsonb; data jsonb;
begin
 select min_interval,last_attempt into gap,recent from metromax_private.provider_probe where provider='ehrazino' for update;
 if recent is not null and recent>clock_timestamp()-gap then return; end if;
 update metromax_private.provider_probe set last_attempt=clock_timestamp() where provider='ehrazino';
 key:=btrim(public.kyc_secret('ehrazino_api_key'));
 if nullif(key,'') is null then
   perform metromax_private.note_provider_balance('ehrazino',null,'rial','probe',null,'not_configured',null,null);
   return;
 end if;
 begin
   perform extensions.http_set_curlopt('CURLOPT_TIMEOUT_MS','8000');
   r:=extensions.http(('GET','https://ehrazino.com/api/v1/balance/',
     array[extensions.http_header('Authorization','Bearer '||key)],null,null)::extensions.http_request);
   body:=r.content::jsonb; data:=body->'data';
   if r.status=200 and (body->>'ok')::boolean is true and jsonb_typeof(data->'balanceRial')='number' then
     perform metromax_private.note_provider_balance('ehrazino',(data->>'balanceRial')::numeric,'rial','probe',r.status,null,
       body->>'requestId', case when jsonb_typeof(data->'availableRial')='number' then (data->>'availableRial')::numeric end);
   else
     perform metromax_private.note_provider_balance('ehrazino',null,'rial','probe',r.status,'bad_response',null,null);
   end if;
 exception when others then
   perform metromax_private.note_provider_balance('ehrazino',null,'rial','probe',null,'unreachable',null,null);
 end;
end $$;

create or replace function metromax_private.probe_provider_balances()
returns void language plpgsql set search_path='' as $$
begin
 perform metromax_private.probe_sms_credit();
 perform metromax_private.probe_shahkar_balance();
end $$;

-- Same-response balance. amountRial is the charge, never the remaining balance.
create or replace function metromax_private.note_shahkar_billing(p_body jsonb, p_status integer)
returns void language plpgsql set search_path='' as $$
begin
 if p_body is null then
   perform metromax_private.note_provider_charge('ehrazino',null,'rial',false);
   return;
 end if;
 if jsonb_typeof(p_body->'billing'->'amountRial')='number' then
   perform metromax_private.note_provider_charge('ehrazino',(p_body->'billing'->>'amountRial')::numeric,'rial',true);
 else
   perform metromax_private.note_provider_charge('ehrazino',null,'rial',false);
 end if;
 if jsonb_typeof(p_body->'billing'->'balanceRial') is distinct from 'number' then return; end if;
 perform metromax_private.note_provider_balance('ehrazino',(p_body->'billing'->>'balanceRial')::numeric,'rial','response',
   p_status,null,p_body->>'requestId',null);
end $$;

create or replace view metromax_private.provider_monitor as
 select provider, reported_balance, balance_unit,
  case when available_at is not null and available_at=last_success_at then available_balance end as available_balance,
  checked_at, last_success_at, status, last_http_status, last_error_category,
  last_success_at is null or last_success_at<clock_timestamp()-interval '1 day' as stale
 from metromax_private.provider_balance;
create or replace view metromax_private.provider_usage as
 select (created at time zone 'Asia/Tehran')::date as day,
  count(*) filter (where kind='sms') as sms_jobs,
  count(*) filter (where kind='sms' and state='done') as sms_accepted,
  count(*) filter (where kind='sms' and state='unknown') as sms_unknown,
  count(*) filter (where kind='kyc' and state='done') as shahkar_matched,
  count(*) filter (where kind='kyc' and state='mismatch') as shahkar_rejected,
  count(*) filter (where kind='kyc' and state='unknown') as shahkar_unknown
 from metromax_private.account_job group by 1;
-- Records one provider contact. A null body means the cost was not reported. Nothing here is an identity or a key.
create or replace function metromax_private.note_sms_contact(p_body jsonb)
returns void language plpgsql set search_path='' as $$
begin
 if p_body is not null and jsonb_typeof(p_body->'data'->'cost') = 'number' then
  perform metromax_private.note_provider_charge('sms.ir', (p_body->'data'->>'cost')::numeric, 'credit', true);
 else
  perform metromax_private.note_provider_charge('sms.ir', null, 'credit', false);
 end if;
exception when others then null;
end $$;

create or replace function metromax_private.note_provider_charge(
 p_provider text, p_amount numeric, p_unit text, p_known boolean)
returns void language plpgsql set search_path='' as $$
begin
 if p_provider not in ('sms.ir','ehrazino') or p_unit not in ('credit','rial') then return; end if;
 if not p_known then p_amount:=null; end if;
 insert into metromax_private.provider_charge(provider,amount,unit,known) values(p_provider,p_amount,p_unit,p_known);
end $$;

create or replace view metromax_private.provider_spend as
 select provider, unit, count(*) filter (where known) as known_charges,
  count(*) filter (where not known) as unknown_charges, sum(amount) filter (where known) as amount
 from metromax_private.provider_charge group by provider, unit;

create or replace view metromax_private.shahkar_spend as
 select (created_at at time zone 'Asia/Tehran')::date as day,
  count(*) filter (where outcome='matched') as matched,
  count(*) filter (where outcome='not_matched') as not_matched,
  count(*) filter (where outcome='error') as unresolved,
  sum(charged_rial) as charged_rial
 from public.kyc_attempt group by 1;
-- One row per Tehran day, provider and unit. Credit and rial are never added together.
-- total_known_amount is null when every charge that day is unknown. It is not a manufactured zero.
create or replace view metromax_private.provider_daily_spend as
 select (recorded_at at time zone 'Asia/Tehran')::date as day, provider, unit,
  count(*)::bigint as request_count,
  count(*) filter (where known)::bigint as known_charge_count,
  count(*) filter (where not known)::bigint as unknown_charge_count,
  sum(amount) filter (where known) as total_known_amount
 from metromax_private.provider_charge group by 1, 2, 3;
revoke all on metromax_private.provider_monitor, metromax_private.provider_usage,
 metromax_private.provider_spend, metromax_private.provider_daily_spend,
 metromax_private.shahkar_spend from public, anon, authenticated;
do $$ begin
 if not exists (select 1 from pg_roles where rolname = 'metromax_monitor') then
  create role metromax_monitor nologin;
 end if;
end $$;
grant usage on schema metromax_private to metromax_monitor;
grant select on metromax_private.provider_monitor, metromax_private.provider_usage,
 metromax_private.provider_spend, metromax_private.provider_daily_spend,
 metromax_private.shahkar_spend to metromax_monitor;

-- Supabase Auth administrators only. Passengers and anon cannot read balances or close an unknown job.
create or replace function public.admin_provider_monitor()
returns jsonb language plpgsql security definer set search_path='' as $$
declare jobs jsonb;
begin
 if to_regprocedure('public.is_administrator()') is null then raise exception 'not an administrator'; end if;
 if not public.is_administrator() then raise exception 'not an administrator'; end if;
 select jsonb_build_object(
   'queued',count(*) filter (where state='queued'),
   'dispatching',count(*) filter (where state='dispatching'),
   'unknown',count(*) filter (where state='unknown'),
   'oldest_seconds',coalesce(floor(extract(epoch from clock_timestamp()-min(created)))::bigint,0))
  into jobs from metromax_private.account_job where state in ('queued','dispatching','unknown');
 return jsonb_build_object('balances',(select coalesce(jsonb_agg(to_jsonb(m)),'[]'::jsonb) from metromax_private.provider_monitor m),
   'spend',(select coalesce(jsonb_agg(to_jsonb(s)),'[]'::jsonb) from metromax_private.provider_spend s),
   'daily',(select coalesce(jsonb_agg(to_jsonb(d)),'[]'::jsonb) from metromax_private.provider_daily_spend d),
   'jobs',jobs);
end $$;

-- Unknown stays unknown until an operator records why. This never returns a job to the queue.
create or replace function public.admin_reconcile_job(p_job uuid, p_note text)
returns jsonb language plpgsql security definer set search_path='' as $$
declare n text:=left(btrim(p_note),200);
begin
 if to_regprocedure('public.is_administrator()') is null then raise exception 'not an administrator'; end if;
 if not public.is_administrator() then raise exception 'not an administrator'; end if;
 if n is null or char_length(n)<1 then return jsonb_build_object('reason','invalid'); end if;
 update metromax_private.account_job set state='reconciled',payload=null,finished=clock_timestamp()
  where id=p_job and state='unknown';
 if not found then return jsonb_build_object('reason','invalid'); end if;
 insert into metromax_private.account_job_decision(job_id,note) values(p_job,n)
  on conflict(job_id) do update set note=excluded.note,decided_at=clock_timestamp();
 return jsonb_build_object('ok',true);
end $$;
revoke all on function public.admin_provider_monitor(), public.admin_reconcile_job(uuid,text) from public, anon;
grant execute on function public.admin_provider_monitor(), public.admin_reconcile_job(uuid,text) to authenticated;
-- Balance reads stay outside the OTP transaction. A timeout here cannot roll a delivery back.
create or replace procedure metromax_private.probe_account_balances()
language plpgsql security definer set search_path='' as $$
begin
 perform set_config('statement_timeout','12000',true);
 perform metromax_private.probe_provider_balances();
exception when others then null;
end $$;

create or replace function metromax_private.worker_health()
returns jsonb language sql stable security definer set search_path='' as $$
 select jsonb_build_object(
  'queued',count(*) filter (where state='queued'),
  'dispatching',count(*) filter (where state='dispatching'),
  'unknown',count(*) filter (where state='unknown'),
  'halted',coalesce((select halted from metromax_private.account_budget), false),
  'halt_sms',coalesce((select halt_sms from metromax_private.account_budget), false),
  'halt_shahkar',coalesce((select halt_shahkar from metromax_private.account_budget), false))
 from metromax_private.account_job; $$;

revoke all on function metromax_private.note_provider_balance(text,numeric,text,text,integer,text,text,numeric),
 metromax_private.note_sms_contact(jsonb),
 metromax_private.note_provider_charge(text,numeric,text,boolean),
 metromax_private.probe_sms_credit(), metromax_private.probe_shahkar_balance(),
 metromax_private.probe_provider_balances(), metromax_private.note_shahkar_billing(jsonb,integer),
 metromax_private.worker_health()
 from public, anon, authenticated;
revoke all on procedure metromax_private.probe_account_balances() from public, anon, authenticated;
