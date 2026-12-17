begin;
-- Private receipt survives lost replies, even for capped events without a ledger entry.
create schema if not exists metromax_sync;
revoke all on schema metromax_sync from public, anon, authenticated;
create table if not exists metromax_sync.point_receipt (
    event_id uuid primary key, passenger bigint not null
);
revoke all on metromax_sync.point_receipt from public, anon, authenticated;

create or replace function public.submit_rides_v2(p_token text, p_rides jsonb) returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare
    me public.app_user := public.app_caller(p_token);
    r jsonb; v jsonb; v_id uuid; v_seq integer; v_key text; v_doubt text;
    done text[] := '{}'; refused text[] := '{}'; seen text[] := '{}';
    retries jsonb := '[]'; rejected jsonb := '[]'; reason text;
begin
    perform pg_catalog.pg_advisory_xact_lock(me.user_id);
    if jsonb_typeof(p_rides) is distinct from 'array' or jsonb_array_length(p_rides) > 50 then raise exception 'bad_batch' using errcode = 'P0001'; end if;
    for r in select * from jsonb_array_elements(p_rides) loop
        v_key := coalesce(r->>'id', '');
        if v_key = any(seen) then continue; end if;
        seen := array_append(seen, v_key);
        reason := 'INVALID_PAYLOAD';
        if v_key !~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' then
            refused := array_append(refused, v_key);
            rejected := rejected || jsonb_build_object('id', v_key, 'reason', reason);
            continue;
        end if;
        begin
            v_id := v_key::uuid;
            if exists (select 1 from public.ride x where x.ride_id = v_id) then
                if exists (select 1 from public.ride x where x.ride_id = v_id and x.user_id = me.user_id) then
                    done := done || v_key;
                else
                    refused := refused || v_key;
                    rejected := rejected || jsonb_build_object('id', v_key, 'reason', 'ID_CONFLICT');
                end if;
                continue;
            end if;
            if jsonb_typeof(r->'visits') is distinct from 'array' then
                refused := refused || v_key;
                rejected := rejected || jsonb_build_object('id', v_key, 'reason', reason);
                continue;
            end if;
            if jsonb_array_length(r->'visits') not between 1 and 200 then
                refused := refused || v_key;
                rejected := rejected || jsonb_build_object('id', v_key, 'reason', reason);
                continue;
            end if;
            -- Only input conversions belong here. Even a data exception from award_ride must retry.
            begin
                perform (r->>'origin')::integer, (r->>'destination')::integer,
                        (r->>'reached')::boolean, (r->>'by_bus')::boolean;
                perform (x->>'station_id')::integer from jsonb_array_elements(r->'visits') x;
                reason := 'INVALID_TIME';
                if not coalesce(isfinite((r->>'started_at')::timestamptz), false)
                   or exists (select 1 from jsonb_array_elements(r->'visits') x
                              where not coalesce(isfinite((x->>'t')::timestamptz), false)) then
                    raise sqlstate '22007';
                end if;
            exception when data_exception then
                refused := refused || v_key;
                rejected := rejected || jsonb_build_object('id', v_key, 'reason', reason);
                continue;
            end;
            reason := 'INVALID_PAYLOAD';
            if exists (select 1 from jsonb_array_elements(r->'visits') x
                          where not exists (select 1 from public.stations s where s.station_id = (x->>'station_id')::integer)) then
                refused := refused || v_key;
                rejected := rejected || jsonb_build_object('id', v_key, 'reason', reason);
                continue;
            end if;
            v_doubt := public.ride_doubt(r);
            insert into public.ride(ride_id, user_id, device_id, started_at, origin_station_id, destination_station_id, reached, by_bus, status, doubt)
                values (v_id, me.user_id, me.device_id, (r->>'started_at')::timestamptz, (r->>'origin')::integer,
                        (r->>'destination')::integer, coalesce((r->>'reached')::boolean, false), coalesce((r->>'by_bus')::boolean, false),
                        case when v_doubt is null then 'accepted' else 'suspicious' end, v_doubt);
            v_seq := 0;
            for v in select * from jsonb_array_elements(r->'visits') loop
                insert into public.ride_visit(ride_id, seq, station_id, line_id, arrived_at)
                    values (v_id, v_seq, (v->>'station_id')::integer, v->>'line_id', (v->>'t')::timestamptz);
                v_seq := v_seq + 1;
            end loop;
            -- An odd ride earns its points only when an administrator approves it (ride_decide).
            if v_doubt is null then perform public.award_ride(me.user_id, v_id); end if;
            done := done || v_key;
        exception when others then
            retries := retries || jsonb_build_object('id', v_key, 'reason', 'TEMPORARY_SERVER_ERROR');
        end;
    end loop;
    return jsonb_build_object('version', 2, 'accepted', done, 'refused', refused,
                              'rejected', rejected, 'retry', retries);
end $$;
revoke all on function public.submit_rides_v2(text, jsonb) from public;
grant execute on function public.submit_rides_v2(text, jsonb) to anon, authenticated;

-- 7f72023 deletes an unacknowledged singleton on HTTP success. Fail the whole
-- legacy request on retry, rolling back sibling writes before individual fallback.
create or replace function public.submit_rides(p_token text, p_rides jsonb) returns jsonb
language plpgsql volatile security invoker set search_path = '' as $$
declare
    reply jsonb := public.submit_rides_v2(p_token, p_rides);
begin
    if jsonb_array_length(reply->'retry') > 0 then
        raise sqlstate 'PT503' using message = 'TEMPORARY_SERVER_ERROR';
    end if;
    return reply;
end $$;
revoke all on function public.submit_rides(text, jsonb) from public;
grant execute on function public.submit_rides(text, jsonb) to anon, authenticated;
create or replace function public.submit_points_v2(p_token text, p_events jsonb) returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare
    me public.app_user := public.app_caller(p_token);
    e jsonb; v_key text; v_at timestamptz; v_day date; m public.mission_def; v_period text; v_amount integer; v_today integer;
    v_each integer := public.setting_int('quiz_points_each', 4); v_cap integer := public.setting_int('daily_quiz_points_max', 200);
    done text[] := '{}'; refused text[] := '{}'; seen text[] := '{}';
    retries jsonb := '[]'; rejected jsonb := '[]'; reason text;
begin
    perform pg_catalog.pg_advisory_xact_lock(me.user_id);
    if jsonb_typeof(p_events) is distinct from 'array' or jsonb_array_length(p_events) > 100 then raise exception 'bad_batch' using errcode = 'P0001'; end if;
    for e in select * from jsonb_array_elements(p_events) loop
        v_key := coalesce(e->>'id', '');
        if v_key = any(seen) then continue; end if;
        seen := array_append(seen, v_key);
        reason := 'INVALID_PAYLOAD';
        if v_key !~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' then
            refused := array_append(refused, v_key);
            rejected := rejected || jsonb_build_object('id', v_key, 'reason', reason);
            continue;
        end if;
        begin
            if exists (select 1 from metromax_sync.point_receipt where event_id = v_key::uuid) then
                if exists (select 1 from metromax_sync.point_receipt where event_id = v_key::uuid and passenger = me.user_id) then
                    done := done || v_key;
                else
                    refused := refused || v_key;
                    rejected := rejected || jsonb_build_object('id', v_key, 'reason', 'ID_CONFLICT');
                end if;
                continue;
            end if;
            -- Keep conversions separate from reads, triggers and ledger writes.
            begin
                if e->>'kind' = 'quiz' then
                    v_amount := (e->>'amount')::integer;
                end if;
                reason := 'INVALID_TIME';
                v_at := (e->>'at')::timestamptz;
            exception when data_exception then
                refused := refused || v_key;
                rejected := rejected || jsonb_build_object('id', v_key, 'reason', reason);
                continue;
            end;
            reason := 'INVALID_PAYLOAD';
            if v_at is null or v_at > now() + interval '10 minutes' or v_at < now() - interval '45 days' then
                refused := refused || v_key;
                rejected := rejected || jsonb_build_object('id', v_key, 'reason', 'INVALID_TIME');
                continue;
            end if;
            v_day := (v_at at time zone 'Asia/Tehran')::date;
            if e->>'kind' = 'mission' then
                select * into m from public.mission_def where mission_id = e->>'mission_id' and active;
                if not found or not public.feature_allowed(me.user_id, 'Missions') or not public.feature_allowed(me.user_id,
                    case m.kind when 'chat_message' then 'MissionChat' when 'game_right' then 'MissionGame'
                        when 'wallet_pay' then 'MissionWalletPay' when 'seller_invite_approved' then 'MissionInviteSeller'
                        when 'shop_report_approved' then 'MissionReportShop' when 'place_report_approved' then 'MissionReportShop' end) then
                    refused := refused || v_key;
                    rejected := rejected || jsonb_build_object('id', v_key, 'reason', 'POLICY_DENIED');
                    continue;
                end if;
                v_period := case m.period when 'daily' then v_day::text
                                          when 'weekly' then to_char(v_day, 'IYYY') || '-W' || extract(week from v_day)::int
                                          else 'once' end;
                insert into public.user_mission(user_id, mission_id, period_key, progress, claimed_at)
                    values (me.user_id, m.mission_id, v_period, m.target, v_at) on conflict do nothing;
                if found then
                    insert into public.point_entry(user_id, amount, reason, source_id)
                        values (me.user_id, m.points, 'mission', 'mission:' || m.mission_id || ':' || v_period) on conflict do nothing;
                end if;
            elsif e->>'kind' = 'quiz' then
                if v_amount is null or v_amount not between 1 and v_each or not public.feature_allowed(me.user_id, 'Game') or not public.feature_allowed(me.user_id, 'Ranked') then
                    refused := refused || v_key;
                    rejected := rejected || jsonb_build_object('id', v_key, 'reason', 'POLICY_DENIED');
                    continue;
                end if;
                select coalesce(sum(amount), 0) into v_today from public.point_entry
                    where user_id = me.user_id and point_entry.reason = 'quiz' and (created_at at time zone 'Asia/Tehran')::date = v_day;
                if v_today < v_cap then
                    insert into public.point_entry(user_id, amount, reason, source_id, created_at)
                        values (me.user_id, least(v_amount, v_cap - v_today), 'quiz', 'quiz:' || v_key, v_at) on conflict do nothing;
                end if;
            else
                refused := refused || v_key;
                rejected := rejected || jsonb_build_object('id', v_key, 'reason', reason);
                continue;
            end if;
            insert into metromax_sync.point_receipt values (v_key::uuid, me.user_id);
            done := done || v_key;
        exception when others then
            retries := retries || jsonb_build_object('id', v_key, 'reason', 'TEMPORARY_SERVER_ERROR');
        end;
    end loop;
    return jsonb_build_object('version', 2, 'accepted', done, 'refused', refused,
                              'rejected', rejected, 'retry', retries);
end $$;
revoke all on function public.submit_points_v2(text, jsonb) from public;
grant execute on function public.submit_points_v2(text, jsonb) to anon, authenticated;

-- 7f72023 deletes an unacknowledged singleton on HTTP success. Fail the whole
-- legacy request on retry, rolling back sibling writes before individual fallback.
create or replace function public.submit_points(p_token text, p_events jsonb) returns jsonb
language plpgsql volatile security invoker set search_path = '' as $$
declare
    reply jsonb := public.submit_points_v2(p_token, p_events);
begin
    if jsonb_array_length(reply->'retry') > 0 then
        raise sqlstate 'PT503' using message = 'TEMPORARY_SERVER_ERROR';
    end if;
    return reply;
end $$;
revoke all on function public.submit_points(text, jsonb) from public;
grant execute on function public.submit_points(text, jsonb) to anon, authenticated;
commit;
