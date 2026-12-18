// Run with Node and @electric-sql/pglite in an isolated directory. No external calls.
import {PGlite} from '@electric-sql/pglite'
import {pgcrypto} from '@electric-sql/pglite/contrib/pgcrypto'
import fs from 'node:fs'
import assert from 'node:assert/strict'
const db = new PGlite({extensions:{pgcrypto}})
const schema=fs.readFileSync('tools/publish/schema_v2.sql','utf8')
const sql=['login_v3','otp_daily','account_jobs','login_flow','provider_balance'].map(n=>fs.readFileSync('tools/publish/'+n+'.sql','utf8')).join('\n')
function part(start,end) {
 const i=schema.indexOf(start), j=schema.indexOf(end,i)
 assert(i>=0 && j>i)
 return schema.slice(i,j+end.length)
}
const fn=name=>part('create or replace function '+name+'(', '$$;')
const query=async(q,args=[])=> (await db.query(q,args)).rows[0]?.v
try {
await db.exec(`
create table public.base_setting(setting_id int primary key,name text unique,description text,int_value bigint);
create role anon; create role authenticated;
create schema metromax_private; create schema extensions;
create extension pgcrypto schema extensions;
${part('create table if not exists public.app_user (',');')}
alter table public.app_user add column app_id text default 'ir.metromax';
${part('create table if not exists metromax_private.identity_welcome (',');')}
create table public.subscription(user_id bigint,source text,starts_at timestamptz,ends_at timestamptz);
create table public.kyc_attempt(user_id bigint,outcome text,http_status int, request_id text,charged_rial bigint,created_at timestamptz default now());
create function public.pro_until(bigint) returns timestamptz language sql as $$ select max(ends_at) from public.subscription where user_id=$1 $$;
create function public.setting_int(text,integer) returns integer language sql as $$ select $2 $$;
create function public.kyc_secret(text) returns text language sql as $$ select md5($1) $$;
create function public.kyc_shahkar(text,text,text) returns void language sql as $$ select $$;
create type extensions.http_response as (status int,content text);
create type extensions.http_request as (method text,url text,headers text[],mime text,body text);
create function extensions.http_header(text,text) returns text language sql as $$ select '' $$;
create function extensions.http_set_curlopt(text,text) returns boolean language sql as $$ select true $$;
create table simulated(pin text, matched boolean);
insert into simulated values(null,true);
create table public.probe_fail(kind text primary key);
create function extensions.http(extensions.http_request) returns extensions.http_response language plpgsql as $$
declare matched boolean;
begin
 if $1.url like '%/v1/credit' then
   if exists(select from public.probe_fail where kind='sms') then return row(503,'{}'::text); end if;
   return row(200,'{"status":1,"message":"ok","data":165.3}'::text);
 end if;
 if $1.url like '%/v1/balance/' then
   if exists(select from public.probe_fail where kind='shahkar') then return row(503,'{}'::text); end if;
   return row(200,'{"ok":true,"data":{"balanceRial":4800000,"availableRial":4700000,"reservedRial":0}}'::text);
 end if;
 select simulated.matched into matched from public.simulated;
 return row(200,jsonb_build_object('ok',true,'requestId','req-test','data',jsonb_build_object('matched',matched),
   'billing',jsonb_build_object('amountRial',1,'balanceRial',500000))::text);
end $$;
${fn('public.app_token_hash')}
${fn('public.valid_national_code')}
${fn('public.grant_welcome')}
${fn('public.is_pro')}
${fn('public.shahkar_outcome')}
${fn('metromax_private.finish_verified_login')}
${sql}`)
// The anniversary uses Tehran local time, not the database session timezone or a fixed 30 days.
const due=when=>query("select metromax_private.mobile_due('2024-01-31 01:15:00+03:30',$1::timestamptz) v",[when])
assert.equal(await due('2024-02-29 01:14:59+03:30'),false)
assert.equal(await due('2024-02-29 01:15:00+03:30'),true)
assert.equal(await query("select metromax_private.mobile_due('2025-07-01 09:00:00+03:30','2025-07-31 09:00:00+03:30') v"),false)
const guest=async name=>query("insert into public.app_user(device_id,token_hash) values($1,public.app_token_hash($1)) returning user_id v",[name])
const a='phone-0001', b='phone-0002', id='0013542419', mobile='09121111111', pass='local-only-test-pass'
const guestId = await guest(a); await guest(b)
await db.exec("create or replace function public.setting_int(text,integer) returns integer language sql as $$ select case when $1='Skipping_pro_and_enable_pro_for_all' then 1 else $2 end $$")
assert.equal(await query("select public.is_pro($1) v",[guestId]),true)
assert.equal(await query("select count(*)::int v from public.subscription where user_id=$1",[guestId]),0)
await db.exec("create or replace function public.setting_int(text,integer) returns integer language sql as $$ select $2 $$")
assert.equal(await query("select public.is_pro($1) v",[guestId]),false)
const begin=(t,code=null,n=id,m=mobile,purpose='register',grant=null,pw=null,resend=false)=>query(
 'select public.login_flow_v4($1,$2,$3,$4,$5,$6,$7,p_resend=>$8) v',[t,n,m,purpose,code,grant,pw,resend])
const status=(t,j)=>query('select public.account_status($1,$2) v',[t,j])
const dispatch=()=>db.exec('call metromax_private.run_account_job()')
const otp=async(t,...args)=>{
 const receipt=await begin(t,...args)
 if(!receipt.job)return receipt
 assert.equal((await status(t,receipt.job)).job,receipt.job)
 assert.equal((await status('other',receipt.job)).reason,'expired')
 await dispatch()
 return status(t,receipt.job)
}
const tick=()=>db.exec("update metromax_private.attempt set retry_at=now()-interval '1 second'")
const advance=()=>db.exec("update metromax_private.otp_daily set last_sent_at=now()-interval '61 seconds';update metromax_private.challenge set issued=now()-interval '61 seconds';update metromax_private.attempt set retry_at=now()-interval '1 second';truncate metromax_private.login_limit")
const manage=(t,d,x,p=null)=>query('select public.login_manage($1,$2,$3,$4) v',[t,d,x,p])
const password=(t,u,p)=>query('select public.login_password($1,$2,$3) v',[t,u,p])
await db.exec('update metromax_private.account_budget set halted=true')
assert.equal((await otp(a)).reason,'busy')
assert.equal(await query('select count(*)::int v from metromax_private.otp_daily'),0)
await db.exec('update metromax_private.account_budget set halted=false,enabled=true,daily=29,sms=10,shahkar=20')
await advance()
assert.equal((await otp(a)).reason,'busy')
assert.equal(await query('select count(*)::int v from metromax_private.account_job'),0)
await db.exec('update metromax_private.account_budget set daily=10000')
await advance()
const lost=await begin(a)
assert.ok(lost.job)
const repeatSend=m=>query("select public.login_flow_v4($1,$2,$3,'register',p_request=>$4) v",[a,id,m,lost.job])
assert.equal((await repeatSend(mobile)).job,lost.job)
assert.equal((await repeatSend('09120000000')).reason,'expired')
assert.equal(await query('select sum(reserved)::int v from metromax_private.account_job'),30)
await dispatch()
await dispatch()
assert.equal((await status(a,lost.job)).reason,'unknown')
assert.equal(await query("select count(*)::int v from metromax_private.account_job where state='unknown' and payload is null"),1)
await advance()
assert.equal((await otp(a)).reason,'busy')
await db.exec("update metromax_private.account_job set state='reconciled' where state='unknown'")
await db.exec(`create or replace function metromax_private.deliver_sms(mobile text,code text) returns boolean language plpgsql as $$
begin update public.simulated set pin=code;return true;end $$;`)
assert.equal(await query('select total_count v from metromax_private.otp_daily'),1)
await advance()
const sent=await otp(a)
assert.ok(sent.ok && sent.ttl===300 && sent.resend===60)
assert.equal((await otp(a)).reason,'wait')
await tick()
assert.ok((await otp(a)).ok)
assert.equal(await query("select count(*)::int v from metromax_private.account_job where state='done'"),1)
const pin=()=>query('select pin v from simulated')
assert.equal((await otp(b,await pin())).reason,'expired')
assert.equal((await otp(a,'bad')).reason,'wrong')
assert.equal(await query('select count(*)::int v from kyc_attempt'),0)
await db.exec("update metromax_private.challenge set issued=now()-interval '5 minutes'")
await tick()
assert.equal((await otp(a,await pin())).reason,'expired')
await advance()
assert.ok((await otp(a,null,id,mobile,'register',null,null,true)).ok)
const registration=await otp(a,await pin())
assert.ok(registration.grant && !registration.token)
assert.equal(await query('select count(*)::int v from subscription'),0)
const finish=(t,p)=>otp(t,null,id,mobile,'register',registration.grant,p)
await db.exec("update metromax_private.login_grant set expires=now()-interval '1 second'")
assert.equal((await finish(a,pass)).reason,'expired')
await db.exec("update metromax_private.login_grant set expires=now()+interval '10 minutes'")
assert.equal((await finish(b,pass)).reason,'expired')
assert.equal((await finish(a,'short')).reason,'weak')
const first=await finish(a,pass)
assert.ok(first.ok && first.registered)
assert.equal(await query("select public.is_pro($1) v",[first.user_id]),true)
await assert.rejects(otp(a,await pin()),/session_ended/)
assert.equal((await manage(first.token,a,'set',pass)).reason,'reauth')
for (const seconds of [3600,7200]) {
 for(let i=1;i<=5;i++){
  const failure=await password(b,i%2?id:mobile,'invalid-test-pass')
  assert.equal(failure.seconds,i===5?seconds:5)
  assert.equal((await password(b,mobile,pass)).reason,'wait')
  await tick()
 }
}
const next=await password(b,mobile,pass)
assert.equal(next.user_id,first.user_id)
await assert.rejects(manage(first.token,a,'check'),/session_ended/)
await assert.rejects(manage(next.token,a,'check'),/session_ended/)
assert.ok((await manage(next.token,b,'check')).ok)
assert.equal(await query("select count(*)::int v from metromax_private.attempt where kind='password'"),0)
const edit=(old,fresh)=>query('select public.login_change($1,$2,$3,$4,$5,$6) v',[next.token,b,'','',old,fresh])
assert.equal((await edit('bad',pass)).seconds,5)
await tick()
assert.equal((await edit(pass,'7'.repeat(5))).reason,'weak')
assert.ok((await edit(pass,'7'.repeat(6))).ok)
assert.ok((await edit('7'.repeat(6),pass)).ok)
assert.ok((await manage(next.token,b,'logout')).ok)
await assert.rejects(manage(next.token,b,'check'),/session_ended/)
const c='phone-0003'
await guest(c)
assert.equal((await password(c,id,pass)).user_id,first.user_id)
await db.exec('truncate metromax_private.login_limit')
const d='phone-0004'; await guest(d)
const before=await query('select ends_at::text v from subscription')
assert.equal((await otp(d)).reason,'password')
const changed='09120000000'
await tick()
assert.equal((await otp(d,null,id,changed)).reason,'conflict')
for(let i=1;i<=5;i++){
 await tick()
 const mismatch=await otp(d,null,id,changed,'recover')
 assert.ok(!mismatch.masked && mismatch.reason==='conflict')
 assert.equal(mismatch.seconds,5)
}
assert.equal(await query("select coalesce(max(cycle),0)::int v from metromax_private.attempt where kind='lookup'"),0)
assert.equal((await otp(d,null,'0084575948')).reason,'conflict')
assert.equal(await query('select total_count v from metromax_private.otp_daily'),3)
const recover=(t,code=null)=>otp(t,code,id,mobile,'recover')
await advance()
assert.ok((await recover(d)).ok)
const verifyOp=await query('select gen_random_uuid() v')
const recovered=await query("select public.login_flow_v4($1,$2,$3,'recover',$4,null,null,$5,false) v",[d,id,mobile,await pin(),verifyOp])
assert.ok(recovered.grant && !recovered.token)
assert.equal((await status(d,verifyOp)).grant,recovered.grant)
assert.equal((await otp(d,null,id,mobile,'register',recovered.grant,pass)).reason,'expired')
assert.equal((await otp(d,null,id,changed,'recover',recovered.grant,pass)).reason,'expired')
const reset=t=>otp(t,null,id,mobile,'recover',recovered.grant,pass)
await guest(d + '-other')
assert.equal((await reset(d + '-other')).reason,'expired')
const operation=await query('select gen_random_uuid() v')
const finishReset=()=>query("select public.login_flow_v4($1,$2,$3,'recover',null,$4,$5,$6) v",[d,id,mobile,recovered.grant,pass,operation])
assert.ok((await finishReset()).saved)
assert.ok((await finishReset()).saved)
assert.ok((await status(d,operation)).saved)
assert.equal((await status(a,operation)).reason,'expired')
assert.equal((await reset(d)).reason,'expired')
assert.equal((await recover(d)).reason,'daily')
assert.equal(await query('select count(*)::int v from kyc_attempt'),1)
const e='phone-0005'; await guest(e)
assert.equal((await otp(e,null,id,changed,'change')).reason,'invalid')
const active=(await password(e,id,pass)).token
await advance()
const match=(pw=pass,m=changed)=>otp(active,null,id,m,'match',null,pw)
const stamp=()=>query('select mobile_registered_at::text v from app_user where user_id=$1',[first.user_id])
const count=kind=>query("select count(*)::int v from metromax_private.account_job where kind=$1",[kind])
const registered=await stamp()
assert.ok(registered)
const smsBefore=await count('sms'), kycBefore=await count('kyc')
assert.equal((await match()).reason,'month')
assert.equal(await count('kyc'),kycBefore)
assert.equal(await count('sms'),smsBefore)
await db.query("update app_user set mobile_registered_at=now()-interval '27 days' where user_id=$1",[first.user_id])
assert.equal((await match()).reason,'month')
await db.query('update app_user set mobile_registered_at=null where user_id=$1',[first.user_id])
await db.exec('update metromax_private.otp_budget set used=200')
assert.equal((await match()).reason,'too_many')
assert.equal(await count('kyc'),kycBefore)
await db.exec('update metromax_private.otp_budget set used=0')
assert.equal((await match('bad')).reason,'wrong')
assert.equal(await count('kyc'),kycBefore)
await advance()
await db.exec('update simulated set matched=false')
assert.equal((await match()).reason,'mismatch')
assert.equal(await count('sms'),smsBefore)
assert.equal(await stamp(),null)
assert.ok((await manage(active,e,'check')).ok)
await advance()
await db.query("update app_user set mobile_registered_at=now()-interval '32 days' where user_id=$1",[first.user_id])
const previous=await stamp()
await db.exec('update simulated set matched=true')
const verified=await otp(active,null,'0000000000',changed,'match',null,pass)
assert.ok(verified.grant)
assert.equal((await match()).grant,verified.grant)
assert.equal(await count('kyc'),kycBefore+2)
assert.equal(await count('sms'),smsBefore)
const change=(code=null)=>otp(active,code,id,changed,'change',verified.grant)
assert.equal((await otp(active,null,id,changed,'change')).reason,'reauth')
assert.equal((await otp(active,null,id,'09123333333','change',verified.grant)).reason,'reauth')
assert.ok((await change()).ok)
assert.equal(await count('sms'),smsBefore+1)
assert.equal(await stamp(),previous)
const currentNumber=()=>query("select mobile_hash=extensions.hmac($1,public.kyc_secret('kyc_hmac_key'),'sha256') v from app_user where user_id=$2",[mobile,first.user_id])
assert.ok(await currentNumber())
assert.equal((await change('bad')).reason,'wrong')
assert.equal(await stamp(),previous)
await tick()
assert.ok((await change(await pin())).ok)
assert.equal(await count('kyc'),kycBefore+2)
assert.notEqual(await stamp(),previous)
assert.equal(await currentNumber(),false)
const finalStamp=await stamp()
await db.query("update app_user set mobile_hash=mobile_hash where user_id=$1",[first.user_id])
assert.equal(await stamp(),finalStamp)
await assert.rejects(db.query("update app_user set mobile_hash=extensions.gen_random_bytes(32) where user_id=$1",[first.user_id]),/mobile_not_due/)
assert.equal((await change()).reason,'month')
assert.equal((await match(pass,mobile)).reason,'month')
assert.equal(await count('sms'),smsBefore+1)
assert.equal(await count('kyc'),kycBefore+2)
assert.equal(await query("select extensions.crypt($1,password_digest)=password_digest v from metromax_private.login_secret where uid=$2",[pass,first.user_id]),true)
await db.exec('update metromax_private.login_secret set reset_day=null;truncate metromax_private.otp_daily')
assert.equal(await query('select ends_at::text v from subscription'),before)
const f='phone-0006'; await guest(f)
const resend=(code=null)=>otp(f,code,id,changed,'recover',null,null,true)
await advance()
assert.ok((await resend()).ok)
for(let i=0;i<5;i++){await tick();assert.equal((await resend('bad')).reason,'wrong')}
await tick()
assert.equal((await resend(await pin())).reason,'expired')
await db.exec('update metromax_private.otp_daily set "lastDayGet"=20261212,failed_count=5,total_count=10,success_count=5')
for(let i=0;i<5;i++){await advance();assert.ok((await resend()).ok)}
await advance()
assert.equal((await resend()).reason,'too_many')
await tick()
assert.equal(await query('select failed_count v from metromax_private.otp_daily'),5)
assert.equal(await query('select total_count v from metromax_private.otp_daily'),5)
await db.exec('update metromax_private.otp_daily set failed_count=0,total_count=10,success_count=10')
assert.equal((await resend()).reason,'too_many')
await tick()
await db.exec('update metromax_private.otp_daily set total_count=0,success_count=0;update metromax_private.otp_budget set used=200')
assert.equal((await resend()).reason,'too_many')
assert.equal(await query("select has_function_privilege('anon','public.kyc_shahkar(text,text,text)','execute') v"),false)
assert.equal(await query("select has_table_privilege('anon','metromax_private.login_secret','select') v"),false)
assert.equal(await query('select count(*)::int v from subscription'),1)
assert.equal(await query("select has_function_privilege('anon','metromax_private.run_account_job()','execute') v"),false)
assert.equal(await query("select has_table_privilege('anon','metromax_private.account_job','select') v"),false)
assert.equal((await query("select public.login_flow($1,$2,$3,'recover') v",[f,id,changed])).reason,'upgrade')
await db.exec('call metromax_private.probe_account_balances()')
assert.equal(await query("select balance_unit v from metromax_private.provider_balance where provider='sms.ir'"),'credit')
assert.equal(await query("select reported_balance::text v from metromax_private.provider_balance where provider='sms.ir'"),'165.3')
assert.equal(await query("select balance_unit v from metromax_private.provider_balance where provider='ehrazino'"),'rial')
const kept=await query("select reported_balance::text v from metromax_private.provider_balance where provider='ehrazino'")
assert.notEqual(kept,'0')
const history=await query("select count(*)::int v from metromax_private.provider_balance_history where provider='ehrazino'")
await db.exec("insert into public.probe_fail values('sms'),('shahkar')")
await db.exec("update metromax_private.provider_probe set last_attempt='epoch'")
await db.exec('select metromax_private.probe_provider_balances()')
assert.equal(await query("select reported_balance::text v from metromax_private.provider_balance where provider='sms.ir'"),'165.3')
assert.equal(await query("select reported_balance::text v from metromax_private.provider_balance where provider='ehrazino'"),kept)
assert.equal(await query("select count(*)::int v from metromax_private.provider_balance_history where provider='ehrazino'"),history)
await db.exec(`insert into metromax_private.provider_balance(provider,reported_balance,balance_unit,available_balance,available_at,checked_at,last_success_at,status)
 values('sms.ir',10,'credit',9,clock_timestamp()-interval '3 days',clock_timestamp()-interval '3 days',clock_timestamp()-interval '3 days','ok')
 on conflict(provider) do update set reported_balance=10,balance_unit='credit',available_balance=9,
 available_at=clock_timestamp()-interval '3 days',checked_at=clock_timestamp()-interval '3 days',
 last_success_at=clock_timestamp()-interval '3 days',status='ok'`)
await db.exec("select metromax_private.note_provider_balance('sms.ir',null,'credit','probe',503,'bad_response',null,null)")
const aged=await query(`select jsonb_build_object('balance',reported_balance::int,'status',status,'stale',stale,
 'available',available_balance::int,'newer',checked_at>last_success_at) v
 from metromax_private.provider_monitor where provider='sms.ir'`)
assert.equal(aged.balance,10)
assert.equal(aged.status,'error')
assert.equal(aged.stale,true)
assert.equal(aged.newer,true)
assert.equal(aged.available,9)
await db.exec('delete from public.probe_fail')
await db.exec("update metromax_private.otp_budget set used=0")
await db.exec("update metromax_private.account_budget set enabled=false,halted=false,daily=0,sms=0,shahkar=0")
const g='phone-0007'; await guest(g)
await advance()
const uncapped=await otp(g,null,'0499370899','09125555555')
assert.ok(uncapped.ok)
await db.exec('update metromax_private.account_budget set halted=true')
await advance()
const beforeJobs=await query('select count(*)::int v from metromax_private.account_job')
assert.equal((await otp(g,null,'0499370899','09126666666')).reason,'busy')
assert.equal(await query('select count(*)::int v from metromax_private.account_job'),beforeJobs)
await db.exec("create function public.is_administrator() returns boolean language sql as $$ select true $$")
assert.equal(await query("select has_function_privilege('anon','public.admin_provider_monitor()','execute') v"),false)
assert.equal(await query("select has_table_privilege('anon','metromax_private.provider_balance','select') v"),false)
// A worker that died after committing its claim must never re-enter the provider.
await db.exec("update metromax_private.account_budget set halted=false")
await db.exec("update metromax_private.otp_budget set used=0;update metromax_private.otp_daily set total_count=0,failed_count=0,success_count=0")
await advance()
const claimed=await begin(f,null,id,changed,'recover',null,null,true)
assert.ok(claimed.job)
await db.query("update metromax_private.account_job set state='dispatching',payload=null,created=now()-interval '4 minutes' where id=$1",[claimed.job])
await db.exec("update simulated set pin=null")
await dispatch()
assert.equal((await status(f,claimed.job)).reason,'unknown')
assert.equal(await pin(),null)
assert.equal(await query("select state v from metromax_private.account_job where id=$1",[claimed.job]),'unknown')
const closed=await query('select public.admin_reconcile_job($1,$2) v',[claimed.job,'provider receipt checked'])
assert.equal(closed.ok,true)
assert.equal(await query('select state v from metromax_private.account_job where id=$1',[claimed.job]),'reconciled')
assert.equal((await query('select public.admin_reconcile_job($1,$2) v',[claimed.job,'again'])).reason,'invalid')
await db.exec("update metromax_private.account_budget set enabled=true,halted=false,daily=10000,sms=10,shahkar=20")
const h='phone-hold'; await guest(h)
const holdId='0084575948', holdMobile='09127777777'
await advance()
const opened=await otp(h,null,holdId,holdMobile,'register')
assert.ok(opened.ok)
const ownerId=await query('select user_id v from app_user where device_id=$1',[h])
assert.equal(await query("select reserved::int v from metromax_private.account_job where uid=$1 and kind='sms' and reserved=30",[ownerId]),30)
await advance()
assert.ok((await otp(h,null,holdId,holdMobile,'register',null,null,true)).ok)
assert.equal(await query("select count(*)::int v from metromax_private.account_job where uid=$1 and kind='sms' and reserved=10",[ownerId]),1)
assert.equal(await query("select count(*)::int v from metromax_private.account_job where uid=$1 and reserved=30 and hold_state='held'",[ownerId]),1)
const proved=await otp(h,await pin(),holdId,holdMobile,'register')
assert.ok(proved.grant)
assert.equal(await query("select hold_state v from metromax_private.account_job where uid=$1 and reserved=30",[ownerId]),'consumed')
assert.equal(await query("select coalesce(sum(reserved),0)::int v from metromax_private.account_job where uid=$1 and kind='kyc'",[ownerId]),0)
const h2='phone-hold-2'; await guest(h2)
await advance()
assert.ok((await otp(h2,null,'1234567891','09129999999','register')).ok)
const owner2=await query('select user_id v from app_user where device_id=$1',[h2])
assert.equal(await query("select reserved::int v from metromax_private.account_job where uid=$1 and kind='sms'",[owner2]),30)
await db.query('update metromax_private.account_job set day_id=19990101 where uid=$1 and reserved=30',[owner2])
const aged=await query(`select (metromax_private.reserve_account('kyc','register',u,j.nh,j.ph,gen_random_uuid(),'{}'::jsonb)->>'job') v
 from app_user u join metromax_private.account_job j on j.uid=u.user_id and j.reserved=30
 where u.user_id=$1`,[owner2])
assert.equal(await query('select reserved::int v from metromax_private.account_job where id=$1::uuid',[aged]),20)
await db.exec(sql)
assert.equal(await query("select count(*)::int v from subscription"),1)
console.log('PASS monthly mobile policy, Shahkar before SMS for changes, OTP expiry, resend, binding, replay, Shahkar, gift, password, rotation, logout')
} catch(e){ console.error(e.message,e.where,e.position);process.exitCode=1 } finally {await db.close()}
