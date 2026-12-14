-- Charge issued codes immediately. A valid proof moves one reservation to success.
insert into public.base_setting(setting_id,name,description,int_value) values
 (30,'otp_daily_failed','سقف کدهای تأییدنشدهٔ هر هویت در روز',5),
 (31,'otp_daily_total','سقف کل پیامک هر هویت در روز',10),
 (32,'otp_daily_budget','حداکثر پیامک روزانهٔ سامانه',200),
 (33,'otp_daily_device','سقف پیامک یک دستگاه در روز',10),
 (34,'otp_daily_mobile','سقف پیامک یک شماره در روز',10)
on conflict(name) do nothing;
create table if not exists metromax_private.otp_daily(
 identity_hash bytea primary key, "lastDayGet" integer not null,
 success_count integer not null default 0, failed_count integer not null default 0,
 total_count integer not null default 0, last_sent_at timestamptz not null,
 check(success_count>=0 and failed_count>=0 and total_count=success_count+failed_count));
create table if not exists metromax_private.otp_budget(
 bucket bytea primary key, day_id integer not null, used integer not null);
alter table metromax_private.challenge add column if not exists purpose text;
alter table metromax_private.challenge add column if not exists quota_day integer;
revoke all on metromax_private.otp_daily,metromax_private.otp_budget from public,anon,authenticated;

create or replace function metromax_private.otp_day() returns integer
language sql stable set search_path='' as $$
 select to_char(statement_timestamp() at time zone 'Asia/Tehran','YYYYMMDD')::integer $$;

-- The caller holds the per-identity lock. A rejected or unavailable delivery rolls back all reservations.
create or replace function metromax_private.issue_code(
 nh bytea, ph bytea, device text, mobile text, pin text, h text)
returns text language plpgsql set search_path='' as $$
declare d integer:=metromax_private.otp_day(); r metromax_private.otp_daily; k bytea; cap bigint; used_now integer;
begin
 select * into r from metromax_private.otp_daily where identity_hash=nh for update;
 if r.last_sent_at>clock_timestamp()-interval '60 seconds' or r."lastDayGet">d then return 'too_many'; end if;
 if coalesce(case when r."lastDayGet"=d then r.failed_count end,0)>=public.setting_int('otp_daily_failed',5)
 or coalesce(case when r."lastDayGet"=d then r.total_count end,0)>=public.setting_int('otp_daily_total',10)
 then return 'too_many'; end if;
 for k,cap in select * from (values
   (extensions.hmac('device:'||device,h,'sha256'),public.setting_int('otp_daily_device',10)),
   (ph,public.setting_int('otp_daily_mobile',10)),
   (extensions.hmac('system',h,'sha256'),public.setting_int('otp_daily_budget',200))
 ) as buckets(key,lim) loop
   insert into metromax_private.otp_budget as b values(k,d,1)
   on conflict(bucket) do update set used=case when b.day_id<d then 1 else b.used+1 end,day_id=greatest(d,b.day_id)
   returning used into used_now;
   if used_now>cap then raise exception 'limit' using errcode='P0141'; end if;
 end loop;
 insert into metromax_private.otp_daily as t values(nh,d,0,1,1,clock_timestamp())
 on conflict(identity_hash) do update set "lastDayGet"=d,last_sent_at=clock_timestamp(),
 success_count=case when t."lastDayGet"<d then 0 else t.success_count end,
 failed_count=case when t."lastDayGet"<d then 1 else t.failed_count+1 end,
 total_count=case when t."lastDayGet"<d then 1 else t.total_count+1 end;
 if metromax_private.deliver_sms(mobile,pin) is not true then raise exception 'disabled' using errcode='P0142'; end if;
 return 'sent';
exception when sqlstate 'P0141' then return 'too_many';
 when sqlstate 'P0142' then return 'unavailable';
end $$;
revoke all on function metromax_private.issue_code(bytea,bytea,text,text,text,text),metromax_private.otp_day() from public,anon,authenticated;
