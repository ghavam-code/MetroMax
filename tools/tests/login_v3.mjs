// Run with Node and @electric-sql/pglite in an isolated directory. No external calls.
import {PGlite} from '@electric-sql/pglite'
import {pgcrypto} from '@electric-sql/pglite/contrib/pgcrypto'
import fs from 'node:fs'
import assert from 'node:assert/strict'
const db = new PGlite({extensions:{pgcrypto}})
const schema=fs.readFileSync('tools/publish/schema_v2.sql','utf8')
const sql=['login_v3','otp_daily','login_flow'].map(n=>fs.readFileSync('tools/publish/'+n+'.sql','utf8')).join('\n')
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
create function extensions.http(extensions.http_request) returns extensions.http_response language sql as $$
 select 200,jsonb_build_object('ok',true,'data',jsonb_build_object('matched',matched))::text from public.simulated $$;
${fn('public.app_token_hash')}
${fn('public.valid_national_code')}
${fn('public.grant_welcome')}
${fn('public.is_pro')}
${fn('public.shahkar_outcome')}
${fn('metromax_private.finish_verified_login')}
${sql}`)
const guest=async name=>query("insert into public.app_user(device_id,token_hash) values($1,public.app_token_hash($1)) returning user_id v",[name])
const a='phone-0001', b='phone-0002', id='0013542419', mobile='09121111111', pass='local-only-test-pass'
const guestId = await guest(a); await guest(b)
await db.exec("create or replace function public.setting_int(text,integer) returns integer language sql as $$ select case when $1='Skipping_pro_and_enable_pro_for_all' then 1 else $2 end $$")
assert.equal(await query("select public.is_pro($1) v",[guestId]),true)
assert.equal(await query("select count(*)::int v from public.subscription where user_id=$1",[guestId]),0)
await db.exec("create or replace function public.setting_int(text,integer) returns integer language sql as $$ select $2 $$")
assert.equal(await query("select public.is_pro($1) v",[guestId]),false)
const otp=(t,code=null,n=id,m=mobile,purpose='register')=>query('select public.login_flow($1,$2,$3,$4,$5) v',[t,n,m,purpose,code])
const tick=()=>db.exec("update metromax_private.attempt set retry_at=now()-interval '1 second'")
const advance=()=>db.exec("update metromax_private.otp_daily set last_sent_at=now()-interval '61 seconds';update metromax_private.challenge set issued=now()-interval '61 seconds';update metromax_private.attempt set retry_at=now()-interval '1 second';truncate metromax_private.login_limit")
const manage=(t,d,x,p=null)=>query('select public.login_manage($1,$2,$3,$4) v',[t,d,x,p])
const password=(t,u,p)=>query('select public.login_password($1,$2,$3) v',[t,u,p])
assert.equal((await otp(a)).reason,'unavailable')
await db.exec(`create or replace function metromax_private.deliver_sms(mobile text,code text) returns boolean language plpgsql as $$
begin update public.simulated set pin=code;return true;end $$;`)
await tick()
assert.ok((await otp(a)).ok)
assert.equal((await otp(a)).reason,'wait')
const pin=()=>query('select pin v from simulated')
assert.equal((await otp(b,await pin())).reason,'expired')
assert.equal((await otp(a,'bad')).reason,'wrong')
assert.equal(await query('select count(*)::int v from kyc_attempt'),0)
await db.exec("update metromax_private.challenge set issued=now()-interval '5 minutes'")
await tick()
assert.equal((await otp(a,await pin())).reason,'expired')
await advance()
assert.ok((await otp(a)).ok)
let first=await otp(a,await pin())
assert.ok(first.ok && first.registered)
assert.equal(await query("select public.is_pro($1) v",[first.user_id]),true)
await assert.rejects(otp(a,await pin()),/session_ended/)
assert.equal((await manage(first.token,a,'set','short')).reason,'weak')
assert.ok((await manage(first.token,a,'set',pass)).ok)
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
const edit=(old,fresh)=>query('select public.login_change($1,$2,$3,$4,$5,$6) v',[next.token,b,id,mobile,old,fresh])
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
assert.equal((await otp(d,null,id,changed)).reason,'password')
for(let i=1;i<=5;i++){
 await tick()
 const mismatch=await otp(d,null,id,changed,'recover')
 assert.equal(mismatch.masked,'0912*****11')
 assert.equal(mismatch.seconds,i===5?3600:5)
}
assert.equal((await otp(d,null,'0084575948')).reason,'conflict')
assert.equal(await query('select total_count v from metromax_private.otp_daily'),2)
const recover=(t,code=null)=>otp(t,code,id,mobile,'recover')
await advance()
assert.ok((await recover(d)).ok)
const recovered=await recover(d,await pin())
assert.equal(recovered.registered,false)
assert.ok((await manage(recovered.token,d,'set','7'.repeat(6))).ok)
assert.equal((await recover(recovered.token)).reason,'daily')
assert.equal(await query('select count(*)::int v from kyc_attempt'),1)
const e='phone-0005'; await guest(e)
const change=(code=null)=>otp(e,code,id,changed,'change')
await advance()
await db.exec('update simulated set matched=false')
assert.ok((await change()).ok)
assert.equal((await change(await pin())).reason,'mismatch')
await tick()
assert.equal((await otp(e,null,id,changed,'recover')).masked,'0912*****11')
await advance()
await db.exec('update simulated set matched=true')
assert.ok((await change()).ok)
assert.equal((await change(await pin())).user_id,first.user_id)
assert.equal(await query('select ends_at::text v from subscription'),before)
const f='phone-0006'; await guest(f)
const resend=(code=null)=>otp(f,code,id,changed,'recover')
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
console.log('PASS OTP expiry, resend, binding, replay, Shahkar, gift, password, rotation, logout')
} catch(e){ console.error(e.message,e.where,e.position);process.exitCode=1 } finally {await db.close()}
