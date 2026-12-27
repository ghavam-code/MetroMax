-- Deployment proposal only. Provision the verified set before publishing the corresponding network.
begin;
create table if not exists mm_reference.offline_file (
    network bigint not null check (network > 0),
    name text not null,
    package bytea not null check (octet_length(package) between 1 and 8389632),
    primary key(network, name)
);
alter table mm_reference.offline_file enable row level security;
revoke all on mm_reference.offline_file from public, anon, authenticated;

-- One immutable set per network. No enumeration or access to unpublished private revisions.
create or replace function public.verified_offline_chunk(
    p_token text, p_network bigint, p_name text, p_offset integer
) returns jsonb language plpgsql stable security definer set search_path='' as $$
declare caller public.app_user := public.app_caller(p_token);
begin
    if caller.user_id is null or caller.status is distinct from 'active'
       or p_offset < 0 or p_offset % 1048576 <> 0 then return null; end if;
    if not exists (select 1 from public.reference_bundle
                   where dataset='network_rows_v1' and version=p_network)
       or (select count(*) from mm_reference.offline_file where network=p_network) <> 16
       then return null; end if;
    return (select jsonb_build_object('size',octet_length(package),
            'data',encode(substr(package,p_offset+1,1048576),'base64'))
            from mm_reference.offline_file where network=p_network and name=p_name
            and p_offset < octet_length(package));
end $$;
revoke all on function public.verified_offline_chunk(text,bigint,text,integer) from public;
grant execute on function public.verified_offline_chunk(text,bigint,text,integer) to anon,authenticated;
commit;
