-- Preview only. Do not apply without a separate owner decision.
-- Current passenger/admin apps read public metro tables. Tightening GRANT/RLS can break them.

-- Observed: anon and authenticated have table-level INSERT/UPDATE/DELETE/TRUNCATE on public.stations.
-- RLS is enabled. A write still needs a matching policy; catalog GRANT is broader than the intended read-only contract.

-- Proposed later, after checking every current client query:
-- REVOKE INSERT, UPDATE, DELETE, TRUNCATE, TRIGGER, REFERENCES ON public.stations FROM anon, authenticated;
-- Keep SELECT for the roles that the published apps actually use.

-- Private schemas mm_reference and mm_ops must stay without USAGE for anon/authenticated.
