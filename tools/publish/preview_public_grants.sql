-- Preview only. Do not apply without a separate owner decision.
-- Current passenger/admin apps read public metro tables. Tightening GRANT/RLS can break them.

-- Observed: anon and authenticated have table-level INSERT/UPDATE/DELETE/TRUNCATE on public.stations.
-- RLS is enabled. A write still needs a matching policy; catalog GRANT is broader than the intended read-only contract.

-- Proposed later, after checking every current client query:
-- REVOKE INSERT, UPDATE, DELETE, TRUNCATE, TRIGGER, REFERENCES ON public.stations FROM anon, authenticated;
-- Keep SELECT for the roles that the published apps actually use.

-- Private schemas mm_reference and mm_ops must stay without USAGE for anon/authenticated.

-- Generate a reviewable migration for existing grants only. No generated SQL is executed.
select format('REVOKE %s ON TABLE %I.%I FROM %I;',
              string_agg(distinct privilege_type, ', ' order by privilege_type),
              table_schema, table_name, grantee) as proposed_sql
from information_schema.role_table_grants
where table_schema = 'public'
  and table_name in ('stations','metro_lines','data_version','reference_bundle')
  and grantee in ('anon','authenticated')
  and privilege_type in ('INSERT','UPDATE','DELETE','TRUNCATE','TRIGGER','REFERENCES')
group by table_schema, table_name, grantee
order by table_name, grantee;
