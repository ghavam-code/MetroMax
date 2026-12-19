-- A dedicated executor with no direct access to tables, Vault or provider functions.
do $$ begin
 if not exists(select from pg_roles where rolname='metromax_account_worker') then
   create role metromax_account_worker nologin noinherit nosuperuser nocreatedb nocreaterole noreplication nobypassrls;
 end if;
end $$;
grant usage on schema metromax_private to metromax_account_worker;
grant execute on function metromax_private.claim_account_job(),
 metromax_private.finish_account_job(uuid), metromax_private.worker_health()
 to metromax_account_worker;
grant execute on procedure metromax_private.run_account_job(),
 metromax_private.probe_account_balances() to metromax_account_worker;
-- Cron runs as the existing database owner, but its wrapper drops privileges before processing.
grant metromax_account_worker to current_user;
create or replace procedure metromax_private.run_scheduled_account_job()
language plpgsql as $$
begin
 set role metromax_account_worker;
 call metromax_private.run_account_job();
 reset role;
end $$;
create or replace procedure metromax_private.run_scheduled_balance_probe()
language plpgsql as $$
begin
 set role metromax_account_worker;
 call metromax_private.probe_account_balances();
 reset role;
end $$;
revoke all on procedure metromax_private.run_scheduled_account_job(),
 metromax_private.run_scheduled_balance_probe() from public,anon,authenticated;
