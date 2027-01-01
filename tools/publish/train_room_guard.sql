-- Preview only. Populate exact train:v2 IDs and Tehran service windows from the
-- validated published timetable before deploying. Never accept device-supplied expiry.
create table if not exists metromax_private.train_window(
    room_id text primary key check (room_id like 'train:v2:%'),
    opens_at timestamptz not null,
    closes_at timestamptz not null check (closes_at > opens_at)
);
alter table metromax_private.train_window enable row level security;
revoke all on metromax_private.train_window from public, anon, authenticated;

create or replace function metromax_private.room_active(room text)
returns boolean language sql volatile set search_path = '' as $$
    select coalesce(room like 'station:%',false) or exists (
        select 1 from metromax_private.train_window w
        where w.room_id = room and w.opens_at <= clock_timestamp() and clock_timestamp() < w.closes_at
    )
$$;
revoke all on function metromax_private.room_active(text) from public, anon, authenticated;

-- Patch only reviewed bodies and preserve existing ACLs. Abort on schema drift.
do $guard$
declare
    rpc regprocedure;
    body text;
    anchor text;
    guard text;
begin
    if not exists(select 1 from metromax_private.train_window where closes_at > now()) then
        raise exception 'No approved schedule loaded';
    end if;
    foreach rpc in array array['public.chat_send(text,jsonb,text,text)'::regprocedure,
                               'public.chat_messages(text,text,bigint)'::regprocedure] loop
        select pg_get_functiondef(rpc) into body;
        if position('metromax_private.room_active(' in body)>0 then continue; end if;
        if rpc='public.chat_send(text,jsonb,text,text)'::regprocedure then
            anchor := 'insert into public.chat_message(';
            guard := $sql$if not metromax_private.room_active(v_room)
                or ((v_room like 'train:%') is distinct from (coalesce(p_room->>'kind','station')='train'))
                then raise exception 'room_expired'; end if;
            $sql$;
        else
            anchor := 'return coalesce((select jsonb_agg(';
            guard := $sql$if not metromax_private.room_active(p_room) then return '[]'::jsonb; end if;
            $sql$;
        end if;
        if array_length(string_to_array(body, anchor),1) <> 2 then raise exception 'Unexpected RPC body'; end if;
        execute replace(body,anchor,guard || anchor);
    end loop;
end $guard$;
