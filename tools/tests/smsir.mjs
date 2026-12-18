// Run from the repository root with @electric-sql/pglite. All HTTP is simulated.
import {PGlite} from '@electric-sql/pglite'
import fs from 'node:fs'
import assert from 'node:assert/strict'
import {execFileSync} from 'node:child_process'

const db = new PGlite()
const send = async (mobile='9000000000',code='0001') =>
  (await db.query('select metromax_private.deliver_sms($1,$2) as ok',[mobile,code])).rows[0].ok
try {
  await db.exec(`
    create role anon; create role authenticated;
    create schema metromax_private; create schema extensions;
    create table fixture(k text, tid text, status int, content text, calls int);
    insert into fixture values ('mock','413196',200,'{"status":1}',0);
    create function public.kyc_secret(text) returns text language sql as $$
      select case $1 when 'smsir_api_key' then k when 'smsir_template_id' then tid end from public.fixture $$;
    create type extensions.http_response as (status int,content text);
    create type extensions.http_request as (method text,url text,headers text[],mime text,body text);
    create function extensions.http_header(text,text) returns text language sql as $$ select $1||':'||$2 $$;
    create function extensions.http_set_curlopt(text,text) returns boolean language plpgsql as $$
    begin
      if $1 <> 'CURLOPT_TIMEOUT_MS' or $2 <> '20000' then raise exception 'timeout option'; end if;
      return true;
    end $$;
    create function extensions.http(req extensions.http_request) returns extensions.http_response
    language plpgsql as $$
    begin
      if req.headers is distinct from array['Accept:application/json','x-api-key:mock'] then
        raise exception 'invalid headers';
      end if;
      if req.method='GET' and req.url='https://api.sms.ir/v1/credit' then return (200,'{"status":1}'::text); end if;
      update public.fixture set calls=calls+1;
      if req.method <> 'POST' or req.url <> 'https://api.sms.ir/v1/send/verify'
         or req.mime <> 'application/json' or req.body::jsonb is distinct from
         '{"mobile":"09000000000","templateId":413196,"parameters":[{"name":"CODE","value":"0001"}]}'::jsonb
      then return (400,'{}'::text); end if;
      if (select status from public.fixture)=-1 then raise exception 'timeout'; end if;
      return (select row(status,content)::extensions.http_response from public.fixture);
    end $$;`)
  await db.exec(fs.readFileSync('tools/publish/deliver_sms_smsir.sql','utf8'))
  for (const role of ['anon','authenticated']) {
    assert.equal((await db.query("select has_function_privilege($1,'metromax_private.deliver_sms(text,text)','execute') as ok",[role])).rows[0].ok,false)
  }
  assert.equal(await send(),true)
  assert.equal(await send('09000000000'),true)
  for(const mobile of [null,'','900','+989000000000','0900000000x']) assert.equal(await send(mobile),false)
  for(const code of [null,'','123','123456789','abcd','۱۲۳۴']) assert.equal(await send(undefined,code),false)
  assert.equal((await db.query('select calls from fixture')).rows[0].calls,2)
  const [check,credit]=JSON.parse(execFileSync('python',['-B','-c',
    'import sys,json; sys.path.insert(0,"tools/publish"); import probe_smsir as p; print(json.dumps([p.CHECK,p.CREDIT]))'
  ],{encoding:'utf8'}))
  assert.deepEqual((await db.query(check,[],{rowMode:'array'})).rows[0],[true,true,true])
  assert.deepEqual((await db.query(credit,[],{rowMode:'array'})).rows[0],[200,true])
  for(const [status,content] of [[400,'{"status":1}'],[401,'{}'],[500,'error'],[-1,null],
    [200,'{}'],[200,'{"status":0}'],[200,'{"status":"error"}'],[200,null],[200,'invalid']]) {
    await db.query('update fixture set status=$1,content=$2',[status,content])
    assert.equal(await send(),false)
  }
  for(const [k,tid] of [[null,'413196'],['','413196'],['mock',null],['mock',''],['mock','x'],['mock','99999999999']]) {
    await db.query('update fixture set k=$1,tid=$2,status=200,content=\'{"status":1}\',calls=0',[k,tid])
    assert.equal(await send(),false)
    assert.equal((await db.query('select calls from fixture')).rows[0].calls,0)
  }
  const balance = fs.readFileSync('tools/publish/provider_balance.sql','utf8')
  const charge = balance.slice(balance.indexOf('create table if not exists metromax_private.provider_charge'),
    balance.indexOf('revoke all on metromax_private.provider_balance'))
  const notes = balance.slice(balance.indexOf('create or replace function metromax_private.note_sms_contact'),
    balance.indexOf('create or replace view metromax_private.provider_spend'))
  const daily = balance.slice(balance.indexOf('create or replace view metromax_private.provider_daily_spend'),
    balance.indexOf('revoke all on metromax_private.provider_monitor'))
  await db.exec(charge + notes + daily)
  await db.query("update fixture set k='mock',tid='413196',calls=0")
  const charges = async () => (await db.query(
    "select known, amount, unit from metromax_private.provider_charge order by id")).rows
  await db.query("update fixture set status=200,content=$1",['{"status":1,"data":{"cost":1.5}}'])
  assert.equal(await send(),true)
  await db.query("update fixture set status=200,content=$1",['{"status":1,"data":{}}'])
  assert.equal(await send(),true)
  await db.query("update fixture set status=200,content=$1",['{"status":0}'])
  assert.equal(await send(),false)
  await db.query("update fixture set status=500,content='{}'")
  assert.equal(await send(),false)
  await db.query('update fixture set status=-1,content=null')
  assert.equal(await send(),false)
  assert.deepEqual(await charges(),[
    {known:true,amount:'1.5',unit:'credit'},
    {known:false,amount:null,unit:'credit'},
    {known:false,amount:null,unit:'credit'},
    {known:false,amount:null,unit:'credit'},
    {known:false,amount:null,unit:'credit'}])
  const before = (await charges()).length
  await db.query("update fixture set k=null,tid='413196',status=200,content='{\"status\":1,\"data\":{\"cost\":9}}',calls=0")
  assert.equal(await send(),false)
  assert.equal((await db.query('select calls from fixture')).rows[0].calls,0)
  assert.equal((await charges()).length,before)
  const spent = (await db.query('select request_count,known_charge_count,unknown_charge_count,total_known_amount from metromax_private.provider_daily_spend')).rows
  assert.equal(spent.length,1)
  assert.equal(Number(spent[0].request_count),5)
  assert.equal(Number(spent[0].known_charge_count),1)
  assert.equal(Number(spent[0].unknown_charge_count),4)
  assert.equal(Number(spent[0].total_known_amount),1.5)
  console.log('sms.ir SQL and credit probe passed')
} finally { await db.close() }
