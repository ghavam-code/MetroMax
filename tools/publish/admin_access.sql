-- این فایل را پس از ساخت جدول‌های آنلاین، با حساب مالک در SQL Editor اجرا کنید؛ اجرای دوباره مجاز است.
-- یا ابتدا python tools/publish/apply_admin_access.py را برای دیدن SQL اجرا کنید و با --yes اعمال کنید.
-- سپس حساب را در Supabase dashboard → Authentication → Users → Add user بسازید و با
-- python tools/publish/grant_admin.py --email someone@example.com دسترسی مدیریت بدهید.
-- ثبت‌نام Supabase Auth را در داشبورد خاموش کنید تا فقط حساب‌های ساخته‌شده توسط مالک وجود داشته باشند:
-- Authentication → Sign In / Providers → "Allow new users to sign up" = off
-- مهاجرتِ دوباره با migrate_to_supabase.py جدول‌های داده را بازسازی می‌کند؛ پس از آن این فایل را دوباره اجرا کنید.

create table if not exists public.administrators (
    user_id uuid primary key references auth.users(id) on delete cascade,
    email text not null,
    added_at timestamptz not null default now()
);
comment on table public.administrators is 'حساب‌هایی که مالک اجازهٔ خواندن داده‌های مدیریتی را به آن‌ها داده است';
comment on column public.administrators.user_id is 'شناسهٔ حساب در احراز هویت Supabase؛ با حذف حساب، دسترسی مدیریت هم حذف می‌شود';
comment on column public.administrators.email is 'ایمیل حساب هنگام اعطای دسترسی مدیریت';
comment on column public.administrators.added_at is 'زمان اعطای دسترسی مدیریت';
alter table public.administrators enable row level security;
revoke all on table public.administrators from anon, authenticated;

create or replace function public.is_administrator()
returns boolean
language sql stable security definer
set search_path = ''
as $$
    select exists (
        select 1 from public.administrators as administrator
        where administrator.user_id = auth.uid()
    );
$$;
comment on function public.is_administrator() is 'بررسی دسترسی مدیریت حساب واردشده، بدون نمایش فهرست مدیران به برنامه';
revoke all on function public.is_administrator() from public, anon;
grant execute on function public.is_administrator() to authenticated;

grant select on table public.recording_phones to authenticated;
drop policy if exists "administrators may read" on public.recording_phones;
create policy "administrators may read" on public.recording_phones
    for select to authenticated using (public.is_administrator());

grant select on table public.imported_files to authenticated;
drop policy if exists "administrators may read" on public.imported_files;
create policy "administrators may read" on public.imported_files
    for select to authenticated using (public.is_administrator());

grant select on table public.recording_sessions to authenticated;
drop policy if exists "administrators may read" on public.recording_sessions;
create policy "administrators may read" on public.recording_sessions
    for select to authenticated using (public.is_administrator());

grant select on table public.scans to authenticated;
drop policy if exists "administrators may read" on public.scans;
create policy "administrators may read" on public.scans
    for select to authenticated using (public.is_administrator());

grant select on table public.scan_signals to authenticated;
drop policy if exists "administrators may read" on public.scan_signals;
create policy "administrators may read" on public.scan_signals
    for select to authenticated using (public.is_administrator());

grant select on table public.scan_station_labels to authenticated;
drop policy if exists "administrators may read" on public.scan_station_labels;
create policy "administrators may read" on public.scan_station_labels
    for select to authenticated using (public.is_administrator());

grant select on table public.station_marks to authenticated;
drop policy if exists "administrators may read" on public.station_marks;
create policy "administrators may read" on public.station_marks
    for select to authenticated using (public.is_administrator());

grant select on table public.session_events to authenticated;
drop policy if exists "administrators may read" on public.session_events;
create policy "administrators may read" on public.session_events
    for select to authenticated using (public.is_administrator());

grant select on table public.phone_uploads to authenticated;
drop policy if exists "administrators may read" on public.phone_uploads;
create policy "administrators may read" on public.phone_uploads
    for select to authenticated using (public.is_administrator());

-- فقط مدیر می‌تواند یک بارگذاری را پاک کند (دکمهٔ «حذف» در بخش ثبت داده)؛ بقیهٔ جدول‌ها هیچ حذفی ندارند.
grant delete on table public.phone_uploads to authenticated;
drop policy if exists "administrators may delete" on public.phone_uploads;
create policy "administrators may delete" on public.phone_uploads
    for delete to authenticated using (public.is_administrator());

create or replace function public.admin_table_overview()
returns table (
    table_name text,
    description text,
    row_count bigint,
    sort_column text,
    only_administrators boolean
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
        only_administrators := base_table.admin_only;
        return next;
    end loop;
end;
$$;
comment on function public.admin_table_overview() is 'فهرست جدول‌های داده با توضیح فارسی، شمارش دقیق ردیف‌ها و ستون مرتب‌سازی؛ فقط برای مدیر واردشده';
revoke all on function public.admin_table_overview() from public, anon;
grant execute on function public.admin_table_overview() to authenticated;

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

create or replace function public.admin_table_columns(target_table text)
returns table (
    column_name text,
    data_type text,
    description text,
    ordinal_position integer
)
language plpgsql stable security definer
set search_path = ''
as $$
begin
    if not public.is_administrator() then
        raise exception 'not an administrator';
    end if;

    return query
        select attribute.attname::text,
               pg_catalog.format_type(attribute.atttypid, attribute.atttypmod),
               pg_catalog.col_description(relation.oid, attribute.attnum),
               attribute.attnum::integer
        from pg_catalog.pg_class as relation
        join pg_catalog.pg_namespace as namespace on namespace.oid = relation.relnamespace
        join pg_catalog.pg_attribute as attribute on attribute.attrelid = relation.oid
        where namespace.nspname = 'public'
          and relation.relkind in ('r', 'p', 'v')
          and relation.relname = target_table
          and relation.relname <> 'administrators'
          and attribute.attnum > 0
          and not attribute.attisdropped
        order by attribute.attnum;
end;
$$;
comment on function public.admin_table_columns(text) is 'نام، نوع و معنای فارسی همهٔ ستون‌های جدول یا نمای عمومی به ترتیب تعریف؛ فقط برای مدیر واردشده و بدون نمایش جدول مدیران';
revoke all on function public.admin_table_columns(text) from public, anon;
grant execute on function public.admin_table_columns(text) to authenticated;

create or replace view public.phone_uploads_preview
with (security_invoker = true)
as
    select upload_id, uploaded_at, phone_id, app_version, file_name,
           pg_catalog.pg_column_size(contents) as contents_bytes,
           pg_catalog.left(contents::text, 300) as contents_start
    from public.phone_uploads;
comment on view public.phone_uploads_preview is 'پیش‌نمایش سبک فایل‌های بارگذاری‌شده با اجرای سیاست دسترسی جدول اصلی برای حساب درخواست‌کننده';
comment on column public.phone_uploads_preview.upload_id is 'شناسهٔ یکتای بارگذاری';
comment on column public.phone_uploads_preview.uploaded_at is 'زمان دریافت فایل در سرور';
comment on column public.phone_uploads_preview.phone_id is 'شناسهٔ گوشی فرستندهٔ فایل';
comment on column public.phone_uploads_preview.app_version is 'نسخهٔ برنامه هنگام بارگذاری';
comment on column public.phone_uploads_preview.file_name is 'نام فایل بارگذاری‌شده';
comment on column public.phone_uploads_preview.contents_bytes is 'اندازهٔ ذخیره‌سازی محتوای فایل در پایگاه داده، به بایت';
comment on column public.phone_uploads_preview.contents_start is '۳۰۰ نویسهٔ نخست متن محتوای فایل بارگذاری‌شده';
revoke all on table public.phone_uploads_preview from public, anon;
grant select on table public.phone_uploads_preview to authenticated;
