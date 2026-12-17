begin;
create or replace function public.admin_table_overview_v2()
returns table (
    table_name text,
    description text,
    row_count bigint,
    sort_column text,
    only_administrators boolean,
    sort_columns text[]
)
language plpgsql security definer
set search_path = ''
as $$
declare
    base_table record;
begin
    if not public.is_administrator() then
        raise exception 'not an administrator';
    end if;

    for base_table in
        select relation.oid, relation.relname,
               not pg_catalog.has_table_privilege('anon', relation.oid, 'select') as admin_only
        from pg_catalog.pg_class as relation
        join pg_catalog.pg_namespace as namespace on namespace.oid = relation.relnamespace
        where namespace.nspname = 'public'
          and relation.relkind in ('r', 'p')
          and relation.relname <> 'administrators'
          and pg_catalog.has_table_privilege('authenticated', relation.oid, 'select')
        order by admin_only, relation.relname
    loop
        table_name := base_table.relname;
        description := pg_catalog.obj_description(base_table.oid, 'pg_class');
        execute pg_catalog.format('select count(*) from public.%I', base_table.relname) into row_count;
        select attribute.attname into sort_column
        from pg_catalog.pg_attribute as attribute
        left join pg_catalog.pg_constraint as primary_key
            on primary_key.conrelid = attribute.attrelid and primary_key.contype = 'p'
        where attribute.attrelid = base_table.oid
          and attribute.attnum > 0 and not attribute.attisdropped
        order by (attribute.attnum = primary_key.conkey[1]) desc nulls last, attribute.attnum
        limit 1;
        -- A nullable UNIQUE constraint permits repeated NULLs. Prefer a validated primary key.
        select array_agg(a.attname::text order by k.ord)
        into sort_columns
        from pg_catalog.pg_constraint c
        cross join lateral pg_catalog.unnest(c.conkey) with ordinality k(num, ord)
        join pg_catalog.pg_attribute a on a.attrelid=c.conrelid and a.attnum=k.num
        where c.conrelid=base_table.oid and c.contype in ('p','u') and c.convalidated
        group by c.oid, c.contype
        having bool_and(a.attnotnull and not a.attisdropped)
        order by (c.contype='p') desc, c.oid
        limit 1;
        sort_columns := coalesce(sort_columns, array[]::text[]);
        only_administrators := base_table.admin_only;
        return next;
    end loop;
end;
$$;
comment on function public.admin_table_overview_v2() is 'فهرست جدول‌های داده با توضیح فارسی، شمارش دقیق ردیف‌ها و ستون مرتب‌سازی؛ فقط برای مدیر واردشده';
revoke all on function public.admin_table_overview_v2() from public, anon;
grant execute on function public.admin_table_overview_v2() to authenticated;

commit;
