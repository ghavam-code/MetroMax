-- MetroMax online database, design v2 (docs/DATABASE_DESIGN.md). Additive: it creates new tables and functions only and
-- never drops or empties an existing one; running it again changes nothing. Leftover copies of section policy in
-- base_setting (`IsActive_*` / `Subscription_*` / `Account_*`) are deleted after the policy table is filled. One approved rename (Dec 2026) turns
-- "ALL_Section_IsActive_Subscription_Account" into all_section_isactive_subscription_account and keeps every row. Apply:
--     python tools/publish/with_password.py apply_schema_v2.py --yes
-- The existing tables keep their names (stations, metro_lines, line_directions, direction_stops, timetable_*,
-- signal_station_map, neighbour_signal_station_map, phone_uploads, administrators ...): the design maps onto them.
--
-- Security: every new table has row level security on and no access for anon/authenticated, unless it is public
-- reference data (read only). Everything a person does goes through the security-definer functions at the end, which
-- find the caller from the app's own token (a guest is a user too) and check every rule there. Money is double entry
-- in whole rials: the entries of one transaction add up to zero, and nothing is ever edited, only reversed.

create extension if not exists pgcrypto with schema extensions;

-- ===================================================================================== users
create table if not exists public.app_user (
    user_id bigint generated always as identity primary key,
    device_id text not null check (length(device_id) between 8 and 80),
    device_changed_at timestamptz not null default now(),
    session_version integer not null default 1,
    token_hash bytea not null unique,
    mobile_encrypted bytea,
    mobile_hash bytea unique,
    national_code_encrypted bytea,
    national_code_hash bytea unique,
    kyc_level smallint not null default 0 check (kyc_level between 0 and 3),
    first_name text, last_name text, avatar_id integer,
    invite_code text unique,
    status text not null default 'active' check (status in ('active', 'blocked', 'merged')),
    merged_into_id bigint references public.app_user(user_id),
    app_version integer,
    created_at timestamptz not null default now(),
    last_seen_at timestamptz not null default now()
);
create index if not exists app_user_device on public.app_user(device_id);
comment on table public.app_user is 'کاربران: مهمان (فقط شناسهٔ گوشی) یا احرازشده (موبایل و کد ملی رمزشده)';
comment on column public.app_user.device_id is 'آخرین گوشی کاربر؛ تکراری مجاز است (چند حساب روی یک گوشی)';
comment on column public.app_user.session_version is 'با ورود روی گوشی تازه بالا می‌رود و ورود قبلی باطل می‌شود';
comment on column public.app_user.token_hash is 'هش توکن ورود اپ (خود توکن فقط روی گوشی است)';
comment on column public.app_user.kyc_level is 'سطح احراز: ۰ هیچ، ۱ موبایل و شاهکار، ۲ کارت ملی، ۳ جواز کسب';

create table if not exists public.user_document (
    document_id bigint generated always as identity primary key,
    user_id bigint not null references public.app_user(user_id),
    kind text not null check (kind in ('id_card', 'business_license')),
    file_path text not null,
    status text not null default 'pending' check (status in ('pending', 'approved', 'rejected')),
    reviewed_by uuid, reviewed_at timestamptz, reject_reason text,
    created_at timestamptz not null default now()
);
comment on table public.user_document is 'مدارک احراز هویت (کارت ملی، جواز کسب)';

create table if not exists public.invite (
    invite_id bigint generated always as identity primary key,
    inviter_id bigint not null references public.app_user(user_id),
    invitee_id bigint not null unique references public.app_user(user_id),
    invitee_device_id text not null,
    created_at timestamptz not null default now()
);
create unique index if not exists invite_one_per_device on public.invite(invitee_device_id);
comment on table public.invite is 'کد معرف‌های پذیرفته‌شده؛ هر کاربر یک بار و هر گوشی یک بار جایزه می‌گیرد';

create table if not exists public.subscription_plan (
    plan_id text primary key, title text not null, days integer not null check (days > 0),
    price_rial bigint not null check (price_rial >= 0), active boolean not null default true
);
comment on table public.subscription_plan is 'طرح‌های اشتراک و قیمت (مرجع)';

create table if not exists public.subscription (
    subscription_id bigint generated always as identity primary key,
    user_id bigint not null references public.app_user(user_id),
    source text not null check (source in ('purchase', 'invite', 'points', 'admin_gift')),
    plan_id text references public.subscription_plan(plan_id),
    starts_at timestamptz not null, ends_at timestamptz not null check (ends_at > starts_at),
    payment_id bigint, invite_id bigint references public.invite(invite_id),
    created_at timestamptz not null default now()
);
create index if not exists subscription_user on public.subscription(user_id, ends_at);
comment on table public.subscription is 'هر دورهٔ اشتراک یک ردیف؛ پایان اشتراک = بزرگ‌ترین ends_at';

-- ===================================================================================== points
create table if not exists public.point_rule (
    rule_key text primary key, points integer not null, active boolean not null default true, description text
);
comment on table public.point_rule is 'امتیاز هر کار (مرجع، بدون انتشار نسخه قابل تغییر)';

create table if not exists public.rank_def (
    level integer primary key check (level between 1 and 100), title text not null, min_points integer not null
);
comment on table public.rank_def is 'صد رتبهٔ رقابت (مرجع)';

create table if not exists public.point_entry (
    entry_id bigint generated always as identity primary key,
    user_id bigint not null references public.app_user(user_id),
    amount integer not null,
    reason text not null,
    source_id text not null,
    created_at timestamptz not null default now(),
    unique (user_id, reason, source_id)
);
comment on table public.point_entry is 'دفتر امتیاز: هر رویداد یک بار؛ مصرف امتیاز منفی ثبت می‌شود';

-- ===================================================================================== rides, medals, missions
create table if not exists public.ride (
    ride_id uuid primary key,
    user_id bigint not null references public.app_user(user_id),
    device_id text not null,
    started_at timestamptz not null,
    origin_station_id integer, destination_station_id integer,
    reached boolean not null default false, by_bus boolean not null default false,
    received_at timestamptz not null default now(),
    status text not null default 'accepted' check (status in ('accepted', 'suspicious', 'rejected'))
);
create index if not exists ride_user on public.ride(user_id, started_at);
comment on table public.ride is 'سفرهایی که گوشی فرستاده (شناسه را گوشی می‌سازد؛ تکراری پذیرفته نمی‌شود)';

create table if not exists public.ride_visit (
    ride_id uuid not null references public.ride(ride_id) on delete cascade,
    seq integer not null, station_id integer not null, line_id text, arrived_at timestamptz not null,
    primary key (ride_id, seq)
);
comment on table public.ride_visit is 'ایستگاه‌هایی که برنامه در هر سفر تشخیص داده است';

create table if not exists public.user_medal (
    user_id bigint not null references public.app_user(user_id), line_id text not null,
    earned_at timestamptz not null default now(), primary key (user_id, line_id)
);
comment on table public.user_medal is 'مدال خط‌هایی که همهٔ ایستگاه‌هایشان رفته شده';

create table if not exists public.mission_def (
    mission_id text primary key, kind text not null,
    period text not null check (period in ('daily', 'weekly', 'once')),
    target integer not null, points integer not null, title text not null, body text,
    needs_pro boolean not null default false, needs_kyc smallint not null default 0, active boolean not null default true
);
comment on table public.mission_def is 'تعریف ماموریت‌ها (مرجع)';

create table if not exists public.user_mission (
    user_id bigint not null references public.app_user(user_id), mission_id text not null references public.mission_def(mission_id),
    period_key text not null, progress integer not null default 0, claimed_at timestamptz,
    primary key (user_id, mission_id, period_key)
);
comment on table public.user_mission is 'پیشرفت هر ماموریت در دورهٔ خودش';

create table if not exists public.favourite_trip (
    favourite_id bigint primary key, user_id bigint not null references public.app_user(user_id), city_id text not null,
    name text not null check (length(name) between 1 and 10), origin jsonb not null, destination jsonb not null,
    updated_at timestamptz not null default now(), deleted boolean not null default false
);
comment on table public.favourite_trip is 'سفرهای منتخب (حداکثر ۱۰ در هر شهر)';

create table if not exists public.competition (
    competition_id bigint generated always as identity primary key, title text not null,
    starts_at timestamptz not null, ends_at timestamptz not null, sponsor_name text,
    status text not null default 'planned' check (status in ('planned', 'running', 'drawn', 'closed'))
);
create table if not exists public.prize (
    prize_id bigint generated always as identity primary key, competition_id bigint not null references public.competition(competition_id),
    rank_from integer not null, rank_to integer not null, title text not null, quantity integer not null default 1
);
create table if not exists public.winner (
    competition_id bigint not null references public.competition(competition_id), user_id bigint not null references public.app_user(user_id),
    prize_id bigint not null references public.prize(prize_id), drawn_at timestamptz not null default now(),
    checked_by uuid, delivery_status text not null default 'pending', primary key (competition_id, user_id)
);
comment on table public.competition is 'رقابت‌ها و قرعه‌کشی‌ها (فقط کاربران احرازشده)';

-- ===================================================================================== wallet
create table if not exists public.wallet (
    wallet_id bigint generated always as identity primary key,
    owner_type text not null check (owner_type in ('user', 'system')),
    user_id bigint unique references public.app_user(user_id),
    system_name text unique,
    wallet_code text not null unique,
    balance_rial bigint not null default 0,
    status text not null default 'active' check (status in ('active', 'blocked')),
    created_at timestamptz not null default now(),
    check ((owner_type = 'user') = (user_id is not null))
);
comment on table public.wallet is 'کیف پول کاربران و حساب‌های سیستمی (درگاه، تسویه)؛ موجودی فقط کپی جمع دفتر است';

create table if not exists public.wallet_contact (
    contact_id bigint generated always as identity primary key, user_id bigint not null references public.app_user(user_id),
    contact_wallet_id bigint not null references public.wallet(wallet_id), title text not null,
    created_at timestamptz not null default now(), unique (user_id, contact_wallet_id)
);
comment on table public.wallet_contact is 'مخاطبان کیف پول هر کاربر (همسر، فرزند ...)';

create table if not exists public.limit_rule (
    rule_id bigint generated always as identity primary key,
    user_type text not null check (user_type in ('normal', 'vendor', 'shop')),
    user_id bigint references public.app_user(user_id),
    operation text not null check (operation in ('withdraw', 'transfer', 'purchase', 'top_up')),
    daily_max_rial bigint
);
create unique index if not exists limit_rule_one on public.limit_rule(user_type, coalesce(user_id, 0), operation);
comment on table public.limit_rule is 'سقف روزانهٔ هر عملیات برای هر نوع کاربر (خالی = نامحدود)؛ با user_id برای یک نفر';

create table if not exists public.wallet_transaction (
    transaction_id bigint generated always as identity primary key,
    kind text not null check (kind in ('top_up', 'transfer', 'purchase', 'subscription', 'withdraw', 'reversal')),
    status text not null default 'done' check (status in ('pending', 'done', 'failed', 'reversed')),
    amount_rial bigint not null check (amount_rial > 0),
    initiated_by bigint references public.app_user(user_id),
    request_key text not null unique,
    reversal_of_id bigint references public.wallet_transaction(transaction_id),
    description text,
    created_at timestamptz not null default now()
);
comment on table public.wallet_transaction is 'هر عملیات مالی؛ request_key یکتا تا با دوبار زدن دوبار پول کم نشود';

create table if not exists public.ledger_entry (
    entry_id bigint generated always as identity primary key,
    transaction_id bigint not null references public.wallet_transaction(transaction_id),
    wallet_id bigint not null references public.wallet(wallet_id),
    amount_rial bigint not null check (amount_rial <> 0),
    balance_after_rial bigint not null
);
create index if not exists ledger_wallet on public.ledger_entry(wallet_id, entry_id);
comment on table public.ledger_entry is 'دو طرف هر عملیات؛ جمع ردیف‌های یک عملیات همیشه صفر است';

create table if not exists public.payment (
    payment_id bigint generated always as identity primary key, user_id bigint not null references public.app_user(user_id),
    purpose text not null check (purpose in ('top_up', 'subscription')), amount_rial bigint not null check (amount_rial > 0),
    gateway text not null, authority text, ref_id text, card_mask text,
    status text not null default 'started' check (status in ('started', 'verified', 'failed')),
    created_at timestamptz not null default now(), verified_at timestamptz
);
comment on table public.payment is 'پرداخت‌های درگاه (شارژ کیف پول یا خرید اشتراک)';

create table if not exists public.bank_account (
    account_id bigint generated always as identity primary key, user_id bigint not null references public.app_user(user_id),
    iban_encrypted bytea not null, verified boolean not null default false, created_at timestamptz not null default now()
);
create table if not exists public.settlement (
    settlement_id bigint generated always as identity primary key, user_id bigint not null references public.app_user(user_id),
    account_id bigint not null references public.bank_account(account_id), amount_rial bigint not null check (amount_rial > 0),
    status text not null default 'requested' check (status in ('requested', 'paid', 'rejected')),
    tracking_code text, transaction_id bigint references public.wallet_transaction(transaction_id),
    requested_at timestamptz not null default now(), paid_at timestamptz
);
comment on table public.settlement is 'درخواست‌های برداشت به حساب بانکی';

-- ===================================================================================== sellers
create table if not exists public.seller (
    seller_id bigint generated always as identity primary key,
    owner_user_id bigint not null references public.app_user(user_id),
    kind text not null check (kind in ('shop', 'vendor')),
    name text not null, description text,
    status text not null default 'pending' check (status in ('pending', 'approved', 'rejected')),
    review_note text, reviewed_by uuid,
    active boolean not null default true, removed boolean not null default false,
    wallet_discount smallint not null default 0 check (wallet_discount in (0, 5, 10)),
    invited_by_id bigint references public.app_user(user_id),
    created_at timestamptz not null default now()
);
comment on table public.seller is 'فروشگاه‌ها و دست‌فروش‌ها (هر کاربر چندتا، هر کدام با تأیید ادمین)';

create table if not exists public.shop_detail (
    seller_id bigint primary key references public.seller(seller_id), station_id integer not null, category text not null,
    location text, phone text, opens_min smallint not null, closes_min smallint not null
);
create table if not exists public.vendor_detail (seller_id bigint primary key references public.seller(seller_id), sells text not null, area text);
create table if not exists public.vendor_line (seller_id bigint not null references public.seller(seller_id), line_id text not null, primary key (seller_id, line_id));
create table if not exists public.vendor_station (seller_id bigint not null references public.seller(seller_id), station_id integer not null, primary key (seller_id, station_id));
create table if not exists public.product (
    product_id bigint generated always as identity primary key, seller_id bigint not null references public.seller(seller_id),
    name text not null, price_rial bigint not null check (price_rial >= 0), description text,
    available boolean not null default true, updated_at timestamptz not null default now()
);
create table if not exists public.seller_review (
    review_id bigint generated always as identity primary key, seller_id bigint not null references public.seller(seller_id),
    user_id bigint not null references public.app_user(user_id), transaction_id bigint not null references public.wallet_transaction(transaction_id),
    rating smallint not null check (rating between 1 and 5), body text,
    status text not null default 'visible' check (status in ('visible', 'hidden')),
    created_at timestamptz not null default now(), unique (seller_id, user_id)
);
comment on table public.seller_review is 'نظر دربارهٔ فروشنده؛ فقط کسی که از او خرید کرده و یک بار';
create table if not exists public.place_report (
    report_id bigint generated always as identity primary key, kind text not null check (kind in ('shop', 'place')),
    name text not null, station_id integer not null, note text, user_id bigint not null references public.app_user(user_id),
    status text not null default 'pending' check (status in ('pending', 'approved', 'rejected')), review_note text,
    created_at timestamptz not null default now()
);
comment on table public.place_report is 'فروشگاه یا جای دیدنی تازه که کاربر گزارش داده';

-- ===================================================================================== chat and games
create table if not exists public.chat_room (
    room_id text primary key, kind text not null check (kind in ('train', 'station')), city_id text not null,
    line_id text, trip_no integer, station_id integer, service_date date not null,
    status text not null default 'open' check (status in ('open', 'closed'))
);
create table if not exists public.chat_message (
    message_id bigint generated always as identity primary key, room_id text not null references public.chat_room(room_id),
    user_id bigint not null references public.app_user(user_id), alias text not null,
    body text not null check (length(body) between 1 and 50),
    status text not null default 'visible' check (status in ('visible', 'hidden', 'deleted')),
    created_at timestamptz not null default now()
);
create index if not exists chat_message_room on public.chat_message(room_id, message_id);
comment on table public.chat_message is 'پیام‌های گفتگو؛ ۱۵ دقیقه نگه داشته می‌شوند';
create table if not exists public.chat_report (
    report_id bigint generated always as identity primary key, message_id bigint not null references public.chat_message(message_id),
    reporter_id bigint not null references public.app_user(user_id), reason text,
    status text not null default 'open', handled_by uuid, created_at timestamptz not null default now(),
    unique (message_id, reporter_id)
);
create table if not exists public.user_block (
    user_id bigint not null references public.app_user(user_id), blocked_user_id bigint not null references public.app_user(user_id),
    created_at timestamptz not null default now(), primary key (user_id, blocked_user_id)
);
create table if not exists public.user_ban (
    ban_id bigint generated always as identity primary key, user_id bigint not null references public.app_user(user_id),
    until timestamptz not null, reason text not null, banned_by uuid, created_at timestamptz not null default now()
);
create table if not exists public.banned_word (word text primary key);
create table if not exists public.quiz_question (
    question_id bigint generated always as identity primary key, kind text not null, body text not null,
    options jsonb not null, correct_index smallint not null, active boolean not null default true
);
comment on table public.quiz_question is 'سؤال‌های مسابقه؛ پاسخ درست پیش از پایان مهلت به گوشی نمی‌رود';
create table if not exists public.game_session (
    session_id bigint generated always as identity primary key, room_id text not null references public.chat_room(room_id),
    game_kind text not null, started_at timestamptz not null default now(), ended_at timestamptz
);
create table if not exists public.game_round (
    round_id bigint generated always as identity primary key, session_id bigint not null references public.game_session(session_id),
    round_no smallint not null, question_id bigint not null references public.quiz_question(question_id), deadline timestamptz not null
);
create table if not exists public.game_answer (
    round_id bigint not null references public.game_round(round_id), user_id bigint not null references public.app_user(user_id),
    choice smallint not null, answered_at timestamptz not null default now(), correct boolean not null,
    primary key (round_id, user_id)
);

-- ===================================================================================== reference (new pieces)
create table if not exists public.city (
    city_id text primary key, name_persian text not null, latitude double precision not null, longitude double precision not null,
    south double precision, west double precision, north double precision, east double precision, active boolean not null default true
);
comment on table public.city is 'شهرها (خط‌ها با ستون network در metro_lines به شهر وصل‌اند)';
create table if not exists public.station_facility (
    facility_id bigint generated always as identity primary key, station_id integer not null,
    kind text not null check (kind in ('wc', 'bike', 'prayer')), place_text text, source text
);
create table if not exists public.place (
    place_id bigint generated always as identity primary key, station_id integer not null, name text not null,
    category text not null, body text, hours text, access text, source text
);
create table if not exists public.station_story (
    station_id integer primary key, where_text text not null, story_text text, source text not null
);
create table if not exists public.holiday (holiday_date date primary key, title text not null);
create table if not exists public.service_notice (
    notice_id bigint generated always as identity primary key, station_id integer, line_id text, title text not null, body text,
    starts_at timestamptz not null, ends_at timestamptz
);
create table if not exists public.base_setting (
    setting_id integer primary key, name text not null unique, description text not null,
    int_value bigint, text_value text, updated_at timestamptz not null default now()
);
comment on table public.base_setting is 'تنظیمات سراسری؛ هر ردیف یک تنظیم (اپ نام ناشناخته را نادیده می‌گیرد)';
insert into public.base_setting(setting_id, name, description, int_value, text_value)
select 24, 'firebase_reports', 'ارسال گزارش خرابی و عملکرد به Firebase (۰ یا ۱)', 1, null
where not exists (select 1 from public.base_setting where name = 'firebase_reports' or setting_id = 24);
-- Preserve row identities across upgrades and leave future operator values alone on a rerun.
update public.base_setting set name='min_version_Mandatory',text_value='001001109',int_value=null,updated_at=now()
where name='min_version';
update public.base_setting set name='min_version_Optional',text_value='001001109',int_value=null,updated_at=now()
where name='min_version_runable_app';
-- Feature settings migration
update public.base_setting set name = 'Skipping_pro_and_enable_pro_for_all' where name = 'pro_for_all';
update public.base_setting set name = 'IsActive_ChatGame' where name = 'chat_enabled';
update public.base_setting set name = 'IsActive_Game' where name = 'games_enabled';
update public.base_setting set name = 'IsActive_WalletPay' where name = 'wallet_enabled';
update public.base_setting set name = 'IsActive_Companions' where name = 'local_companions_enabled';
-- Settings are published as one snapshot; section access lives only in the policy table.
-- Owner, Dec 2026: the mixed-case name needed quotes; rename in place so every row stays and queries need none.
do $$
begin
    if to_regclass('public."ALL_Section_IsActive_Subscription_Account"') is not null
       and to_regclass('public.all_section_isactive_subscription_account') is null then
        alter table public."ALL_Section_IsActive_Subscription_Account"
            rename to all_section_isactive_subscription_account;
    end if;
end $$;
create table if not exists public.all_section_isactive_subscription_account (
    section_key text primary key,
    is_active boolean not null,
    subscription text not null check (subscription in ('free','pro')),
    account text not null check (account in ('NotVerify','Verify_1','Verify_2','Verify_3'))
);
comment on table public.all_section_isactive_subscription_account is
    'فعال بودن، اشتراک و احراز هر بخش';
comment on column public.all_section_isactive_subscription_account.section_key is 'کلید بخش';
comment on column public.all_section_isactive_subscription_account.is_active is 'فعال است';
comment on column public.all_section_isactive_subscription_account.subscription is 'اشتراک لازم (رایگان یا پرو)';
comment on column public.all_section_isactive_subscription_account.account is 'سطح احراز لازم';
-- Bootstrap new sections only. Existing operator values stay; later deploys never recreate base_setting copies.
insert into public.all_section_isactive_subscription_account(section_key,is_active,subscription,account) values
('Live',true,'pro','NotVerify'),
('Trip',true,'free','NotVerify'),
('TripTracking',true,'pro','NotVerify'),
('LiveTrains',true,'pro','NotVerify'),
('FavouriteTrips',true,'pro','NotVerify'),
('TravelAnalysis',true,'pro','NotVerify'),
('Guide',true,'free','NotVerify'),
('Shops',true,'free','NotVerify'),
('ShopDiscountBadge',true,'free','NotVerify'),
('Profile',true,'free','NotVerify'),
('Competition',true,'free','NotVerify'),
('Ranked',true,'free','Verify_1'),
('Inbox',true,'free','NotVerify'),
('ChatGame',true,'free','NotVerify'),
('ChatSend',true,'pro','Verify_1'),
('GamesView',true,'free','NotVerify'),
('Game',true,'free','NotVerify'),
('ProAvatars',true,'pro','NotVerify'),
('Wallet',true,'free','Verify_1'),
('WalletPay',false,'free','Verify_1'),
('InviteFriends',true,'free','Verify_1'),
('VerifyIdentity',true,'pro','NotVerify'),
('Missions',true,'free','NotVerify'),
('MissionChat',true,'pro','Verify_1'),
('MissionGame',true,'pro','Verify_1'),
('MissionWalletPay',true,'free','Verify_1'),
('MissionInviteSeller',true,'free','Verify_1'),
('MissionReportShop',true,'free','Verify_1'),
('RegisterVendor',true,'free','Verify_2'),
('VendorDiscount',true,'free','Verify_2'),
('RegisterShop',true,'free','Verify_3'),
('ShopDiscount',true,'free','Verify_3'),
('Survey',true,'free','NotVerify'),
('Feedback',true,'free','NotVerify'),
('Settings',true,'free','NotVerify'),
('Companions',true,'free','NotVerify'),
('LocalChat',true,'pro','Verify_1'),
('WhyMetromax',true,'free','NotVerify'),
('About',true,'free','NotVerify'),
('Admin',true,'free','NotVerify'),
('OnlineData',true,'free','NotVerify'),
('Medals',true,'free','NotVerify')
on conflict (section_key) do nothing;
delete from public.base_setting where name ~ '^(IsActive|Subscription|Account)_';
-- End feature settings migration
create table if not exists public.app_release (
    version_code integer primary key, version_name text not null, url text, checksum_sha256 text, notes text,
    required boolean not null default false, released_at timestamptz not null default now()
);
create table if not exists public.announcement (
    announcement_id bigint generated always as identity primary key, title text not null, body text not null,
    audience text not null default 'all', starts_at timestamptz not null default now(), ends_at timestamptz
);
create table if not exists public.data_version (
    dataset text primary key check (dataset in ('network', 'timetable', 'cells', 'content', 'settings')),
    version integer not null, checksum_sha256 text, size_bytes bigint, min_app_version integer not null default 0,
    updated_at timestamptz not null default now()
);
comment on table public.data_version is 'نسخهٔ هر مجموعهٔ مرجع؛ گوشی هر ۲۴ ساعت مقایسه و فقط تغییرکرده را می‌گیرد';

-- ===================================================================================== administration
create table if not exists public.admin_role (role_id text primary key, title text not null);
create table if not exists public.admin_role_member (
    user_id uuid not null references public.administrators(user_id) on delete cascade,
    role_id text not null references public.admin_role(role_id), primary key (user_id, role_id)
);
create table if not exists public.role_permission (
    role_id text not null references public.admin_role(role_id), permission text not null, primary key (role_id, permission)
);
create table if not exists public.audit_log (
    log_id bigint generated always as identity primary key, admin_id uuid, action text not null, table_name text,
    record_id text, old_value jsonb, new_value jsonb, created_at timestamptz not null default now()
);
comment on table public.audit_log is 'کارهای ادمین؛ فقط اضافه می‌شود';
create table if not exists public.feedback (
    feedback_id bigint generated always as identity primary key, user_id bigint references public.app_user(user_id),
    kind text not null, body text not null, app_version integer, device_info jsonb,
    status text not null default 'new', answer text, answered_by uuid, created_at timestamptz not null default now()
);
create table if not exists public.feedback_photo (
    feedback_id bigint not null references public.feedback(feedback_id), file_path text not null, primary key (feedback_id, file_path)
);
create table if not exists public.notification (
    notification_id bigint generated always as identity primary key, user_id bigint not null references public.app_user(user_id),
    title text not null, body text not null, read_at timestamptz, created_at timestamptz not null default now()
);
create table if not exists public.crash_report (
    crash_id bigint generated always as identity primary key, user_id bigint references public.app_user(user_id),
    app_version integer not null, android_version integer, model text, stack_trace text not null,
    created_at timestamptz not null default now()
);

-- ===================================================================================== access
do $$
declare t text;
begin
    foreach t in array array['app_user','user_document','invite','subscription_plan','subscription','point_rule','rank_def',
        'point_entry','ride','ride_visit','user_medal','mission_def','user_mission','favourite_trip','competition','prize','winner',
        'wallet','wallet_contact','limit_rule','wallet_transaction','ledger_entry','payment','bank_account','settlement','seller',
        'shop_detail','vendor_detail','vendor_line','vendor_station','product','seller_review','place_report','chat_room',
        'chat_message','chat_report','user_block','user_ban','banned_word','quiz_question','game_session','game_round','game_answer',
        'city','station_facility','place','station_story','holiday','service_notice','base_setting','app_release','announcement',
        'data_version','admin_role','admin_role_member','role_permission','audit_log','feedback','feedback_photo','notification',
        'crash_report'] loop
        execute format('alter table public.%I enable row level security', t);
        execute format('revoke all on table public.%I from anon, authenticated', t);
        execute format('drop policy if exists "administrators may read" on public.%I', t);
        execute format('create policy "administrators may read" on public.%I for select to authenticated using (public.is_administrator())', t);
        execute format('grant select on table public.%I to authenticated', t);
    end loop;
    -- Public reference data: read only, for everyone.
    foreach t in array array['subscription_plan','point_rule','rank_def','mission_def','city','station_facility','place',
        'station_story','holiday','service_notice','base_setting','app_release','announcement','data_version'] loop
        execute format('grant select on table public.%I to anon', t);
        execute format('drop policy if exists "everyone may read" on public.%I', t);
        execute format('create policy "everyone may read" on public.%I for select to anon, authenticated using (true)', t);
    end loop;
end $$;

-- The cells are the app's own: they come inside the app, not from an open table (owner, Dec 2026).
revoke select on table public.signal_station_map from anon;
revoke select on table public.neighbour_signal_station_map from anon;
drop policy if exists "everyone may read" on public.signal_station_map;
drop policy if exists "everyone may read" on public.neighbour_signal_station_map;
drop policy if exists "administrators may read" on public.signal_station_map;
drop policy if exists "administrators may read" on public.neighbour_signal_station_map;
create policy "administrators may read" on public.signal_station_map for select to authenticated using (public.is_administrator());
create policy "administrators may read" on public.neighbour_signal_station_map for select to authenticated using (public.is_administrator());

-- ===================================================================================== functions
-- Every function the app calls is security definer with an empty search path and refuses a caller it cannot find.

create or replace function public.app_token_hash(p_token text) returns bytea
language sql immutable set search_path = '' as $$ select extensions.digest(convert_to(p_token, 'UTF8'), 'sha256') $$;
revoke all on function public.app_token_hash(text) from public, anon, authenticated;

create or replace function public.app_caller(p_token text) returns public.app_user
language plpgsql stable security definer set search_path = '' as $$
declare me public.app_user;
begin
    select * into me from public.app_user u where u.token_hash = public.app_token_hash(p_token) and u.status = 'active';
    if not found then raise exception 'session_ended' using errcode = 'P0001'; end if;
    return me;
end $$;
revoke all on function public.app_caller(text) from public, anon, authenticated;

create or replace function public.setting_int(p_name text, p_default bigint) returns bigint
language sql stable security definer set search_path = '' as $$
    select coalesce((select s.int_value from public.base_setting s where s.name = p_name), p_default) $$;
revoke all on function public.setting_int(text, bigint) from public, anon, authenticated;

create or replace function public.pro_until(p_user bigint) returns timestamptz
language sql stable security definer set search_path = '' as $$
    select max(s.ends_at) from public.subscription s where s.user_id = p_user $$;
revoke all on function public.pro_until(bigint) from public, anon, authenticated;

-- A new install: a guest user tied to this phone. Returns the token the app keeps (only its hash stays here).
create or replace function public.app_register(p_device_id text, p_app_version integer) returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare v_token text := encode(extensions.gen_random_bytes(32), 'hex'); v_id bigint;
begin
    if p_device_id is null or length(p_device_id) not between 8 and 80 then raise exception 'bad_device' using errcode = 'P0001'; end if;
    insert into public.app_user(device_id, token_hash, app_version) values (p_device_id, public.app_token_hash(v_token), p_app_version)
        returning user_id into v_id;
    return jsonb_build_object('user_id', v_id, 'token', v_token);
end $$;
revoke all on function public.app_register(text, integer) from public;
grant execute on function public.app_register(text, integer) to anon, authenticated;

-- Who I am, as the app shows it; the points count only once verified (competition rule).
create or replace function public.app_me(p_token text) returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare me public.app_user := public.app_caller(p_token); v_points bigint;
begin
    update public.app_user set last_seen_at = now() where user_id = me.user_id;
    select coalesce(sum(e.amount), 0) into v_points from public.point_entry e where e.user_id = me.user_id;
    return jsonb_build_object(
        'user_id', me.user_id, 'kyc_level', me.kyc_level, 'first_name', me.first_name, 'avatar_id', me.avatar_id,
        'invite_code', case when me.kyc_level >= 1 then me.invite_code end,
        'pro_until', public.pro_until(me.user_id), 'paid_pro', public.is_paid_pro(me.user_id), 'points', v_points, 'in_competition', me.kyc_level >= 1,
        'server_time', now());
end $$;
revoke all on function public.app_me(text) from public;
grant execute on function public.app_me(text) to anon, authenticated;

-- Points of one ride (stations, new stations, the trip) under the daily cap, then the medals of the lines it touched.
create or replace function public.award_ride(p_user bigint, p_ride uuid) returns void
language plpgsql volatile security definer set search_path = '' as $$
declare
    v_day date; v_today integer; v_cap integer := public.setting_int('daily_trip_points_max', 1500);
    v_station integer; v_new integer; v_trip integer; v record; v_line record;
    v_amount integer;
begin
    select (r.started_at at time zone 'Asia/Tehran')::date into v_day from public.ride r where r.ride_id = p_ride;
    select coalesce(sum(e.amount), 0) into v_today from public.point_entry e join public.ride r on e.source_id like r.ride_id::text || '%'
        where e.user_id = p_user and e.reason in ('station', 'new_station', 'trip') and (r.started_at at time zone 'Asia/Tehran')::date = v_day
          and r.status = 'accepted';
    select coalesce(max(points) filter (where rule_key = 'station'), 10), coalesce(max(points) filter (where rule_key = 'new_station'), 30),
           coalesce(max(points) filter (where rule_key = 'trip'), 20)
        into v_station, v_new, v_trip from public.point_rule where active;
    for v in select rv.seq, rv.station_id from public.ride_visit rv where rv.ride_id = p_ride order by rv.seq loop
        exit when v_today >= v_cap;
        v_amount := least(v_station, v_cap - v_today);
        insert into public.point_entry(user_id, amount, reason, source_id) values (p_user, v_amount, 'station', p_ride || ':' || v.seq)
            on conflict do nothing;
        v_today := v_today + v_amount;
        if v_today < v_cap and not exists (
            select 1 from public.ride_visit o join public.ride orr on orr.ride_id = o.ride_id
            where orr.user_id = p_user and orr.status = 'accepted' and o.station_id = v.station_id and (orr.ride_id <> p_ride or o.seq < v.seq)) then
            v_amount := least(v_new, v_cap - v_today);
            insert into public.point_entry(user_id, amount, reason, source_id) values (p_user, v_amount, 'new_station', p_ride || ':new:' || v.station_id)
                on conflict do nothing;
            v_today := v_today + v_amount;
        end if;
    end loop;
    if v_today < v_cap and (select count(distinct station_id) from public.ride_visit where ride_id = p_ride) >= 2 then
        insert into public.point_entry(user_id, amount, reason, source_id) values (p_user, least(v_trip, v_cap - v_today), 'trip', p_ride::text)
            on conflict do nothing;
    end if;
    -- A line is conquered when every station its trains stop at has been reached.
    for v_line in select distinct d.line_id from public.ride_visit rv join public.direction_stops ds on ds.station_id = rv.station_id
                  join public.line_directions d on d.direction_id = ds.direction_id where rv.ride_id = p_ride loop
        if not exists (select 1 from public.user_medal m where m.user_id = p_user and m.line_id = v_line.line_id)
           and not exists (
               select 1 from public.direction_stops ds join public.line_directions d on d.direction_id = ds.direction_id
               join public.stations s on s.station_id = ds.station_id
               where d.line_id = v_line.line_id and ds.trains_stop_here and s.is_active
                 and not exists (select 1 from public.ride_visit o join public.ride orr on orr.ride_id = o.ride_id
                                 where orr.user_id = p_user and orr.status = 'accepted' and o.station_id = ds.station_id)) then
            insert into public.user_medal(user_id, line_id) values (p_user, v_line.line_id);
            insert into public.point_entry(user_id, amount, reason, source_id)
                values (p_user, coalesce((select points from public.point_rule where rule_key = 'line' and active), 300), 'line', v_line.line_id)
                on conflict do nothing;
        end if;
    end loop;
end $$;
revoke all on function public.award_ride(bigint, uuid) from public, anon, authenticated;

-- An invite code: both verified, not one's own, another phone, once per person and once per phone.
-- Both sides get the days of Pro and the points of base_setting.
create or replace function public.redeem_invite(p_token text, p_code text) returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare me public.app_user := public.app_caller(p_token); host public.app_user; v_invite bigint;
        v_days integer := public.setting_int('invite_reward_days', 7); v_points integer := public.setting_int('invite_reward_points', 500);
        u bigint;
begin
    if not public.feature_allowed(me.user_id, 'InviteFriends') then return jsonb_build_object('ok', false, 'reason', 'not_verified'); end if;
    select * into host from public.app_user where invite_code = upper(trim(p_code)) and status = 'active';
    if not found or host.kyc_level < 1 then return jsonb_build_object('ok', false, 'reason', 'unknown_code'); end if;
    if host.user_id = me.user_id then return jsonb_build_object('ok', false, 'reason', 'own_code'); end if;
    if host.device_id = me.device_id then return jsonb_build_object('ok', false, 'reason', 'same_phone'); end if;
    if exists (select 1 from public.invite where invitee_id = me.user_id) then return jsonb_build_object('ok', false, 'reason', 'already_used'); end if;
    if exists (select 1 from public.invite where invitee_device_id = me.device_id) then return jsonb_build_object('ok', false, 'reason', 'phone_used'); end if;
    insert into public.invite(inviter_id, invitee_id, invitee_device_id) values (host.user_id, me.user_id, me.device_id) returning invite_id into v_invite;
    foreach u in array array[host.user_id, me.user_id] loop
        insert into public.subscription(user_id, source, starts_at, ends_at, invite_id)
            select u, 'invite', greatest(now(), coalesce(public.pro_until(u), now())),
                   greatest(now(), coalesce(public.pro_until(u), now())) + make_interval(days => v_days), v_invite;
        insert into public.point_entry(user_id, amount, reason, source_id) values (u, v_points, 'invite', v_invite::text);
    end loop;
    return jsonb_build_object('ok', true, 'days', v_days, 'points', v_points);
end $$;
revoke all on function public.redeem_invite(text, text) from public;
grant execute on function public.redeem_invite(text, text) to anon, authenticated;

-- What a user may still move today in [p_operation]: null = no limit.
create or replace function public.limit_left(p_user bigint, p_operation text) returns bigint
language plpgsql stable security definer set search_path = '' as $$
declare v_type text; v_max bigint; v_used bigint; v_kinds text[];
begin
    select case when exists (select 1 from public.seller s where s.owner_user_id = p_user and s.status = 'approved' and s.kind = 'shop') then 'shop'
                when exists (select 1 from public.seller s where s.owner_user_id = p_user and s.status = 'approved') then 'vendor'
                else 'normal' end into v_type;
    select l.daily_max_rial into v_max from public.limit_rule l
        where l.operation = p_operation and (l.user_id = p_user or (l.user_id is null and l.user_type = v_type))
        order by l.user_id nulls last limit 1;
    if v_max is null then return null; end if;
    v_kinds := case when p_operation = 'withdraw' then array['withdraw'] else array[p_operation] end;
    select coalesce(sum(t.amount_rial), 0) into v_used from public.wallet_transaction t
        where t.initiated_by = p_user and t.kind = any (v_kinds) and t.status in ('pending', 'done')
          and (t.created_at at time zone 'Asia/Tehran')::date = (now() at time zone 'Asia/Tehran')::date;
    return greatest(v_max - v_used, 0);
end $$;
revoke all on function public.limit_left(bigint, text) from public, anon, authenticated;

create or replace function public.wallet_of(p_user bigint) returns public.wallet
language plpgsql volatile security definer set search_path = '' as $$
declare w public.wallet;
begin
    select * into w from public.wallet where user_id = p_user;
    if not found then
        insert into public.wallet(owner_type, user_id, wallet_code) values ('user', p_user, lpad((p_user * 7919 % 100000000)::text, 8, '0') || p_user)
            returning * into w;
    end if;
    return w;
end $$;
revoke all on function public.wallet_of(bigint) from public, anon, authenticated;

create or replace function public.wallet_balance(p_token text) returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare me public.app_user := public.app_caller(p_token); w public.wallet;
begin
    if not public.feature_allowed(me.user_id, 'Wallet') then return jsonb_build_object('ok', false, 'reason', 'not_verified'); end if;
    w := public.wallet_of(me.user_id);
    return jsonb_build_object('ok', true, 'wallet_code', w.wallet_code, 'balance_rial', w.balance_rial,
        'transfer_left', public.limit_left(me.user_id, 'transfer'), 'withdraw_left', public.limit_left(me.user_id, 'withdraw'));
end $$;
revoke all on function public.wallet_balance(text) from public;
grant execute on function public.wallet_balance(text) to anon, authenticated;

-- Money from the caller's wallet to another's: to a person ('transfer') or to a seller ('purchase'). Both sides verified,
-- within the day's limit, never twice for one request key, and the two entries always add up to zero.
create or replace function public.wallet_send(p_token text, p_to_code text, p_amount_rial bigint, p_request_key text, p_kind text)
returns jsonb language plpgsql volatile security definer set search_path = '' as $$
declare me public.app_user := public.app_caller(p_token); src public.wallet; dst public.wallet; dst_user public.app_user;
        v_left bigint; v_tx bigint;
begin
    if p_kind not in ('transfer', 'purchase') or p_amount_rial is null or p_amount_rial <= 0 or length(coalesce(p_request_key, '')) < 8 then
        return jsonb_build_object('ok', false, 'reason', 'bad_request'); end if;
    if not public.feature_allowed(me.user_id, 'WalletPay') then return jsonb_build_object('ok', false, 'reason', 'wallet_off'); end if;
    if exists (select 1 from public.wallet_transaction where request_key = p_request_key) then
        return jsonb_build_object('ok', true, 'repeat', true); end if;
    src := public.wallet_of(me.user_id);
    select * into dst from public.wallet where wallet_code = p_to_code and status = 'active' and owner_type = 'user';
    if not found or dst.wallet_id = src.wallet_id then return jsonb_build_object('ok', false, 'reason', 'unknown_wallet'); end if;
    select * into dst_user from public.app_user where user_id = dst.user_id;
    if dst_user.kyc_level < 1 or dst_user.status <> 'active' then return jsonb_build_object('ok', false, 'reason', 'receiver_not_verified'); end if;
    if p_kind = 'purchase' and not exists (select 1 from public.seller s where s.owner_user_id = dst.user_id and s.status = 'approved' and s.active and not s.removed) then
        return jsonb_build_object('ok', false, 'reason', 'not_a_seller'); end if;
    v_left := public.limit_left(me.user_id, p_kind);
    if v_left is not null and p_amount_rial > v_left then return jsonb_build_object('ok', false, 'reason', 'daily_limit', 'left', v_left); end if;
    -- Both wallets locked in id order: two transfers at once never deadlock or spend the same money twice.
    perform 1 from public.wallet where wallet_id in (src.wallet_id, dst.wallet_id) order by wallet_id for update;
    select * into src from public.wallet where wallet_id = src.wallet_id;
    if src.status <> 'active' then return jsonb_build_object('ok', false, 'reason', 'wallet_blocked'); end if;
    if src.balance_rial < p_amount_rial then return jsonb_build_object('ok', false, 'reason', 'not_enough'); end if;
    insert into public.wallet_transaction(kind, amount_rial, initiated_by, request_key) values (p_kind, p_amount_rial, me.user_id, p_request_key)
        returning transaction_id into v_tx;
    update public.wallet set balance_rial = balance_rial - p_amount_rial where wallet_id = src.wallet_id;
    update public.wallet set balance_rial = balance_rial + p_amount_rial where wallet_id = dst.wallet_id;
    insert into public.ledger_entry(transaction_id, wallet_id, amount_rial, balance_after_rial)
        select v_tx, w.wallet_id, case when w.wallet_id = src.wallet_id then -p_amount_rial else p_amount_rial end, w.balance_rial
        from public.wallet w where w.wallet_id in (src.wallet_id, dst.wallet_id);
    return jsonb_build_object('ok', true, 'transaction_id', v_tx,
        'receiver', coalesce(dst_user.first_name, '') || ' ' || coalesce(dst_user.last_name, ''));
end $$;
revoke all on function public.wallet_send(text, text, bigint, text, text) from public;
grant execute on function public.wallet_send(text, text, bigint, text, text) to anon, authenticated;

-- What needs an outside provider (SMS, Shahkar, the payment gateway, the bank) gets its own functions when one is
-- connected; the placeholder that only answered "not available" was removed (Dec 2026: nothing called it).
drop function if exists public.provider_action(text, text, jsonb);

-- ===================================================================================== hardening (Dec 2026)
-- One guest per phone and edition (owner, Dec 2026): installing again on the same phone rejoins that phone's guest
-- (same points, same rides) with a new token, so the old one stops working. Only an unverified guest is rejoined this
-- way; a verified account is reached by signing in. A broad limit keeps a script from flooding the table.
create table if not exists public.registration_log (
    log_id bigint generated always as identity primary key, device_id text not null, created_at timestamptz not null default now()
);
create index if not exists registration_log_device on public.registration_log(device_id, created_at);
alter table public.registration_log enable row level security;
revoke all on table public.registration_log from anon, authenticated;
-- The two editions on one phone share its device id: each keeps its own guest.
alter table public.app_user add column if not exists app_id text not null default 'ir.metromax';
create index if not exists app_user_device on public.app_user(device_id, app_id);

-- Phones (per edition) that already had the welcome days of Pro: kept even when their guest is removed.
create table if not exists public.welcome_given (
    device_id text not null, app_id text not null, given_at timestamptz not null default now(), primary key (device_id, app_id)
);
alter table public.welcome_given enable row level security;
revoke all on table public.welcome_given from anon, authenticated;
alter table public.subscription drop constraint if exists subscription_source_check;
alter table public.subscription add constraint subscription_source_check
    check (source in ('purchase', 'invite', 'points', 'admin_gift', 'welcome'));

-- Historical device gifts remain untouched. Only a trusted, verified identity can claim a new gift.
create schema if not exists metromax_private;
revoke all on schema metromax_private from public, anon, authenticated;
create table if not exists metromax_private.identity_welcome (
    national_code_hash bytea primary key,
    granted_at timestamptz not null default now()
);
revoke all on metromax_private.identity_welcome from public, anon, authenticated;
insert into metromax_private.identity_welcome(national_code_hash)
select u.national_code_hash from public.app_user u
where u.national_code_hash is not null and u.kyc_level >= 1
  and exists (select 1 from public.subscription s where s.user_id=u.user_id and s.source='welcome')
on conflict do nothing;

create or replace function public.grant_welcome(p_user bigint) returns void
language plpgsql volatile security definer set search_path = '' as $$
declare u public.app_user; starts timestamptz;
begin
    select * into u from public.app_user where user_id=p_user for update;
    if not found or u.status <> 'active' or u.kyc_level < 1 or u.national_code_hash is null then return; end if;
    insert into metromax_private.identity_welcome(national_code_hash)
        values (u.national_code_hash) on conflict do nothing;
    if not found then return; end if;
    if exists (select 1 from public.subscription where user_id=p_user and source='welcome') then return; end if;
    starts := greatest(now(),public.pro_until(p_user));
    insert into public.subscription(user_id,source,starts_at,ends_at)
        values (p_user,'welcome',starts,starts + interval '30 days');
end $$;
revoke all on function public.grant_welcome(bigint) from public, anon, authenticated;

drop function if exists public.app_register(text, integer);
create or replace function public.app_register(p_device_id text, p_app_version integer, p_app_id text default 'ir.metromax') returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare v_token text := encode(extensions.gen_random_bytes(32), 'hex'); v_id bigint; v_app text := coalesce(p_app_id, 'ir.metromax');
begin
    if p_device_id is null or length(p_device_id) not between 8 and 80 then raise exception 'bad_device' using errcode = 'P0001'; end if;
    if v_app not in ('ir.metromax', 'ir.metromax.admin') then raise exception 'bad_app' using errcode = 'P0001'; end if;
    if (select count(*) from public.registration_log r where r.created_at > now() - interval '1 minute') >= 300 then
        raise exception 'too_many' using errcode = 'P0001';
    end if;
    insert into public.registration_log(device_id) values (p_device_id);
    update public.app_user u set token_hash = public.app_token_hash(v_token), session_version = u.session_version + 1,
            app_version = p_app_version, last_seen_at = now()
        where u.kyc_level = 0 and u.status = 'active' and u.user_id = (select x.user_id from public.app_user x where x.device_id = p_device_id and x.app_id = v_app
                           and x.kyc_level = 0 and x.status = 'active' order by x.last_seen_at desc limit 1)
        returning u.user_id into v_id;
    if v_id is not null then
        return jsonb_build_object('user_id', v_id, 'token', v_token, 'rejoined', true);
    end if;
    insert into public.app_user(device_id, app_id, token_hash, app_version) values (p_device_id, v_app, public.app_token_hash(v_token), p_app_version)
        returning user_id into v_id;
    return jsonb_build_object('user_id', v_id, 'token', v_token, 'rejoined', false);
end $$;
revoke all on function public.app_register(text, integer, text) from public;
grant execute on function public.app_register(text, integer, text) to anon, authenticated;

-- Guests are never removed (owner, Dec 2026): a phone's guest and its device id stay, so a reinstall rejoins it and
-- never gets the welcome days again. Only the week-old registration log is pruned (the name stays for the cron job).
create or replace function public.remove_idle_guests() returns integer
language plpgsql volatile security definer set search_path = '' as $$
begin
    delete from public.registration_log where created_at < now() - interval '7 days';
    return 0;
end $$;
revoke all on function public.remove_idle_guests() from public, anon, authenticated;

-- One ride's doubts (owner, Dec 2026: nothing is refused for them; a skipped station or an odd time is just as likely a
-- fault of the app, and such rides show where to look). The reason (in Persian, for the admin) is kept with the ride,
-- whose status is then 'suspicious': it earns nothing until an administrator approves it (ride_decide). Null: nothing odd.
alter table public.ride add column if not exists doubt text;
drop function if exists public.ride_is_plausible(jsonb);
create or replace function public.ride_doubt(r jsonb) returns text
language plpgsql stable security definer set search_path = '' as $$
declare v jsonb; v_start timestamptz; v_t timestamptz; v_last timestamptz; v_lat double precision; v_lon double precision;
        p_lat double precision; p_lon double precision; v_m double precision; v_n integer := 0;
begin
    v_start := (r->>'started_at')::timestamptz;
    if v_start > now() + interval '10 minutes' then return 'شروع سفر در آینده'; end if;
    if v_start < now() - interval '45 days' then return 'قدیمی‌تر از ۴۵ روز'; end if;
    for v in select * from jsonb_array_elements(r->'visits') loop
        v_n := v_n + 1;
        v_t := (v->>'t')::timestamptz;
        if v_t < v_start - interval '1 minute' or v_t > v_start + interval '6 hours' then return 'ایستگاه ' || v_n || ': بیرون از زمان سفر'; end if;
        if v_last is not null and v_t < v_last then return 'ایستگاه ' || v_n || ': خارج از ترتیب زمانی'; end if;
        select st.latitude, st.longitude into v_lat, v_lon from public.stations st where st.station_id = (v->>'station_id')::integer;
        if p_lat is not null and v_lat is not null then
            v_m := 6371000 * 2 * asin(sqrt(power(sin(radians(v_lat - p_lat) / 2), 2)
                   + cos(radians(p_lat)) * cos(radians(v_lat)) * power(sin(radians(v_lon - p_lon) / 2), 2)));
            if v_m > 3000 and v_m / greatest(extract(epoch from v_t - v_last), 1) > 150 / 3.6 then
                return 'ایستگاه ' || v_n || ': ' || round(v_m) || ' متر سریع‌تر از ۱۵۰ کیلومتر بر ساعت'; end if;
        end if;
        p_lat := v_lat;
        p_lon := v_lon;
        v_last := v_t;
    end loop;
    return null;
end $$;
revoke all on function public.ride_doubt(jsonb) from public, anon, authenticated;

-- Each ride on its own: only one that cannot be stored (malformed, no visits, more than 200, a station that does not
-- exist) is refused, without failing the whole batch; an odd one is kept with its doubt.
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

-- Points exchanged for days of Pro: kept apart, so exchanging never lowers the rank (owner, Nov 2026).
create table if not exists public.points_spend (
    spend_id bigint generated always as identity primary key, user_id bigint not null references public.app_user(user_id),
    points integer not null check (points > 0), days integer not null check (days > 0),
    subscription_id bigint references public.subscription(subscription_id), created_at timestamptz not null default now()
);
alter table public.points_spend enable row level security;
revoke all on table public.points_spend from anon, authenticated;

-- What the app shows as confirmed: the server's points, medals and rank.
create or replace function public.app_me(p_token text) returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare me public.app_user := public.app_caller(p_token); v_points bigint; v_spent bigint;
begin
    update public.app_user set last_seen_at = now() where user_id = me.user_id;
    select coalesce(sum(e.amount), 0) into v_points from public.point_entry e where e.user_id = me.user_id;
    select coalesce(sum(s.points), 0) into v_spent from public.points_spend s where s.user_id = me.user_id;
    return jsonb_build_object('points_spent', v_spent,
        'rides_in_review', (select count(*) from public.ride r where r.user_id = me.user_id and r.status = 'suspicious'),
        'user_id', me.user_id, 'kyc_level', me.kyc_level, 'first_name', me.first_name, 'avatar_id', me.avatar_id,
        'invite_code', case when me.kyc_level >= 1 then me.invite_code end,
        'pro_until', public.pro_until(me.user_id), 'paid_pro', public.is_paid_pro(me.user_id), 'points', v_points, 'in_competition', me.kyc_level >= 1,
        'medals', coalesce((select jsonb_agg(m.line_id order by m.line_id) from public.user_medal m where m.user_id = me.user_id), '[]'::jsonb),
        'rides', (select count(*) from public.ride r where r.user_id = me.user_id),
        'rank', (select max(d.level) from public.rank_def d where d.min_points <= v_points),
        'server_time', now());
end $$;
revoke all on function public.app_me(text) from public;
grant execute on function public.app_me(text) to anon, authenticated;

-- Days of Pro for points (points_per_pro_day each), from the points the server counted: the Pro then holds everywhere
-- (signed by app_entitlement), not only on the phone that exchanged.
create or replace function public.points_to_pro(p_token text, p_days integer) returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare me public.app_user := public.app_caller(p_token); v_cost bigint; v_left bigint; v_from timestamptz; v_sub bigint;
begin
    if p_days is null or p_days not between 1 and 365 then return jsonb_build_object('ok', false, 'reason', 'bad_request'); end if;
    perform 1 from public.app_user where user_id = me.user_id for update;   -- one exchange at a time per person
    v_cost := p_days * public.setting_int('points_per_pro_day', 1000);
    v_left := (select coalesce(sum(amount), 0) from public.point_entry where user_id = me.user_id)
            - (select coalesce(sum(points), 0) from public.points_spend where user_id = me.user_id);
    if v_left < v_cost then return jsonb_build_object('ok', false, 'reason', 'not_enough', 'balance', v_left); end if;
    v_from := greatest(now(), coalesce(public.pro_until(me.user_id), now()));
    insert into public.subscription(user_id, source, starts_at, ends_at) values (me.user_id, 'points', v_from, v_from + make_interval(days => p_days))
        returning subscription_id into v_sub;
    insert into public.points_spend(user_id, points, days, subscription_id) values (me.user_id, v_cost, p_days, v_sub);
    return jsonb_build_object('ok', true, 'pro_until', public.pro_until(me.user_id), 'balance', v_left - v_cost);
end $$;
revoke all on function public.points_to_pro(text, integer) from public;
grant execute on function public.points_to_pro(text, integer) to anon, authenticated;

-- ===================================================================================== signatures (Dec 2026)
-- One Ed25519 key (tools/publish/signing.py): its private half in Vault for the subscription signatures, the reference
-- bundles signed on the owner's PC; the app holds the public half and refuses anything else.
create extension if not exists pgsodium;

-- A signed copy of a reference dataset (the app's metro.db), uploaded by tools/publish/publish_reference.py. Public
-- data: everyone may read it; the app checks the signature, the checksum and the version before using it.
create table if not exists public.reference_bundle (
    dataset text not null, version bigint not null, data bytea not null, checksum_sha256 text not null,
    signature text not null, min_app_version integer not null default 0, created_at timestamptz not null default now(),
    primary key (dataset, version)
);
alter table public.reference_bundle enable row level security;
revoke all on table public.reference_bundle from anon, authenticated;
comment on table public.reference_bundle is 'بسته‌های امضاشدهٔ دادهٔ مرجع برای به‌روزرسانی گوشی';

-- data_version.version holds the app's data_version (a big number): widened before use.
alter table public.data_version alter column version type bigint;

-- The newest bundle of a dataset, if it is newer than the phone's (returns nothing otherwise).
create or replace function public.reference_bundle_newer(p_dataset text, p_have bigint, p_app_version integer) returns jsonb
language sql stable security definer set search_path = '' as $$
    select jsonb_build_object('dataset', b.dataset, 'version', b.version, 'data', encode(b.data, 'hex'),
                              'checksum_sha256', b.checksum_sha256, 'signature', b.signature, 'min_app_version', b.min_app_version)
    from public.reference_bundle b
    where b.dataset = p_dataset and b.version > p_have and b.min_app_version <= p_app_version
    order by b.version desc limit 1 $$;
revoke all on function public.reference_bundle_newer(text, bigint, integer) from public;
revoke all on function public.reference_bundle_newer(text, bigint, integer) from anon, authenticated;
create or replace function public.verified_reference(p_token text,p_have bigint,p_app_version integer) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare caller public.app_user := public.app_caller(p_token);
begin
    -- app_caller authenticates active guests as well as verified accounts.
    if caller.user_id is null or caller.status is distinct from 'active' then return null; end if;
    return public.reference_bundle_newer('network_rows_v1',p_have,p_app_version);
end $$;
revoke all on function public.verified_reference(text,bigint,integer) from public;
grant execute on function public.verified_reference(text,bigint,integer) to anon,authenticated;

-- The caller's subscription end, signed: kept on the phone it proves Pro offline (underground) until it ends, and
-- cannot be made up or stretched there.
create or replace function public.app_entitlement(p_token text) returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare me public.app_user := public.app_caller(p_token); v_until bigint; v_now bigint; v_message text; v_secret text;
begin
    v_until := coalesce(floor(extract(epoch from public.pro_until(me.user_id)) * 1000)::bigint, 0);
    v_now := floor(extract(epoch from now()) * 1000)::bigint;
    v_message := 'metromax-entitlement-v1|' || me.user_id || '|' || v_until || '|' || v_now;
    select decrypted_secret into v_secret from vault.decrypted_secrets where name = 'metromax_signing_key';
    if v_secret is null then return jsonb_build_object('ok', false, 'reason', 'no_key'); end if;
    return jsonb_build_object('ok', true, 'user_id', me.user_id, 'pro_until_ms', v_until, 'server_time_ms', v_now,
        'signature', encode(pgsodium.crypto_sign_detached(convert_to(v_message, 'UTF8'), decode(v_secret, 'hex')), 'hex'));
end $$;
revoke all on function public.app_entitlement(text) from public;
grant execute on function public.app_entitlement(text) to anon, authenticated;

-- ===================================================================================== chat and sellers on the server (Dec 2026)
-- Built but switched off (base_setting chat_online / shops_online = 0) until verified users exist; the app keeps its
-- local stand-ins meanwhile.

-- Pro, or everyone while base_setting Skipping_pro_and_enable_pro_for_all is 1 (owner, Dec 2026: a free period; verifying still needs is_paid_pro).
create or replace function public.is_pro(p_user bigint) returns boolean
language sql stable security definer set search_path = '' as $$
    select exists (
        select 1 from public.app_user where user_id = p_user and status = 'active'
        and (public.setting_int('Skipping_pro_and_enable_pro_for_all', 0) = 1
             or ((kyc_level >= 1 or to_regprocedure('public.login_flow(text,text,text,text,text)') is null)
                 and public.pro_until(p_user) > now()))
    ) $$;
revoke all on function public.is_pro(bigint) from public, anon, authenticated;


create table if not exists public."Detail_Subscription_Section_Info" (
    plan_id text primary key,
    duration_months integer not null check (duration_months > 0),
    price_toman bigint check (price_toman between 30 and 1000000000),
    purchase_discount_percent integer not null default 0 check (purchase_discount_percent between 0 and 100),
    renewal_discount_percent integer not null default 0 check (renewal_discount_percent between 0 and 100),
    is_active boolean not null default false check (not is_active or price_toman is not null),
    sort_order integer not null,
    updated_at timestamptz not null default statement_timestamp()
);
insert into public."Detail_Subscription_Section_Info" values
    ('pro_1m',1,49000,0,10,true,1,default), ('pro_3m',3,129000,0,10,true,2,default),
    ('pro_6m',6,null,0,0,false,3,default), ('pro_12m',12,399000,0,10,true,4,default)
on conflict do nothing;

create or replace function public.touch_subscription_plan() returns trigger
language plpgsql set search_path='' as $$
begin
    new.updated_at := statement_timestamp();
    return new;
end $$;
create or replace trigger touch_subscription_plan before update
on public."Detail_Subscription_Section_Info" for each row execute function public.touch_subscription_plan();

alter table public.all_section_isactive_subscription_account enable row level security;
alter table public."Detail_Subscription_Section_Info" enable row level security;
revoke all on public.all_section_isactive_subscription_account, public."Detail_Subscription_Section_Info" from public, anon, authenticated;

drop trigger if exists mirror_legacy_section_policy on public.all_section_isactive_subscription_account;
drop function if exists public.mirror_legacy_section_policy();

create or replace function public.app_settings_snapshot() returns jsonb
language sql stable security definer set search_path='' as $$
    select jsonb_build_object(
        'settings', coalesce((select jsonb_agg(jsonb_build_object('name',name,'int_value',int_value,'text_value',text_value))
            from public.base_setting where name !~ '^(IsActive|Subscription|Account)_'), '[]'::jsonb),
        'sections', coalesce((select jsonb_agg(to_jsonb(s)) from public.all_section_isactive_subscription_account s), '[]'::jsonb),
        'plans', coalesce((select jsonb_agg(to_jsonb(p) order by p.sort_order,p.plan_id) from public."Detail_Subscription_Section_Info" p), '[]'::jsonb)
    )
$$;
revoke all on function public.app_settings_snapshot() from public;
grant execute on function public.app_settings_snapshot() to anon, authenticated;

create or replace function public.feature_allowed(p_user bigint, p_feature text) returns boolean
language sql stable security definer set search_path = '' as $$
    select coalesce(bool_and(coalesce(policy.is_active and
        (policy.subscription = 'free' or (policy.subscription = 'pro' and public.is_pro(p_user))) and
        u.kyc_level >= case policy.account when 'NotVerify' then 0 when 'Verify_1' then 1
            when 'Verify_2' then 2 when 'Verify_3' then 3 else 4 end, false)), false)
    from unnest(case p_feature when 'ChatSend' then array['ChatGame','ChatSend']
        when 'Game' then array['ChatGame','GamesView','Game'] when 'WalletPay' then array['Wallet','WalletPay']
        else array[p_feature] end) f(key)
    join public.app_user u on u.user_id = p_user
    left join public.all_section_isactive_subscription_account policy on policy.section_key = f.key $$;
revoke all on function public.feature_allowed(bigint,text) from public, anon, authenticated;


-- Pro paid with money (owner, Dec 2026: verifying needs a bought subscription; welcome, invite, admin gifts and Pro
-- bought with points all count as gifts here).
create or replace function public.is_paid_pro(p_user bigint) returns boolean
language sql stable security definer set search_path = '' as $$
    select exists (select 1 from public.subscription s where s.user_id = p_user and s.source = 'purchase'
                   and s.starts_at <= now() and s.ends_at > now()) $$;
revoke all on function public.is_paid_pro(bigint) from public, anon, authenticated;

-- A message: Pro and verified, chat switched on, not banned, one per chat_message_gap_sec, no banned word.
create or replace function public.chat_send(p_token text, p_room jsonb, p_alias text, p_body text) returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare me public.app_user := public.app_caller(p_token); v_room text := p_room->>'room_id'; v_body text := trim(coalesce(p_body, ''));
        v_id bigint;
begin
    if not public.feature_allowed(me.user_id, 'ChatGame') then return jsonb_build_object('ok', false, 'reason', 'chat_off'); end if;
    if not public.feature_allowed(me.user_id, 'ChatSend') then return jsonb_build_object('ok', false, 'reason', 'not_allowed'); end if;
    if exists (select 1 from public.user_ban b where b.user_id = me.user_id and b.until > now()) then
        return jsonb_build_object('ok', false, 'reason', 'banned'); end if;
    if length(v_body) not between 1 and 50 or v_room is null or length(trim(coalesce(p_alias, ''))) not between 1 and 30 then
        return jsonb_build_object('ok', false, 'reason', 'bad_request'); end if;
    if exists (select 1 from public.chat_message m where m.user_id = me.user_id
               and m.created_at > now() - make_interval(secs => public.setting_int('chat_message_gap_sec', 10))) then
        return jsonb_build_object('ok', false, 'reason', 'too_soon'); end if;
    if exists (select 1 from public.banned_word w where position(w.word in v_body) > 0) then
        return jsonb_build_object('ok', false, 'reason', 'banned_word'); end if;
    insert into public.chat_room(room_id, kind, city_id, line_id, trip_no, station_id, service_date)
        values (v_room, coalesce(p_room->>'kind', 'station'), coalesce(p_room->>'city_id', 'tehran'), p_room->>'line_id',
                (p_room->>'trip_no')::integer, (p_room->>'station_id')::integer, (now() at time zone 'Asia/Tehran')::date)
        on conflict (room_id) do nothing;
    insert into public.chat_message(room_id, user_id, alias, body) values (v_room, me.user_id, trim(p_alias), v_body) returning message_id into v_id;
    return jsonb_build_object('ok', true, 'message_id', v_id);
end $$;
revoke all on function public.chat_send(text, jsonb, text, text) from public;
grant execute on function public.chat_send(text, jsonb, text, text) to anon, authenticated;

-- A room's visible messages after [p_after] (the newest 99), without those of people the caller hid; any app user reads.
create or replace function public.chat_messages(p_token text, p_room text, p_after bigint) returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare me public.app_user := public.app_caller(p_token);
begin
    -- Everyone reads (owner, Dec 2026: guests only read and watch); writing and reporting need Pro and verification.
    if not public.feature_allowed(me.user_id, 'ChatGame') then return '[]'::jsonb; end if;
    return coalesce((select jsonb_agg(x order by (x->>'message_id')::bigint) from (
        select jsonb_build_object('message_id', m.message_id, 'alias', m.alias, 'body', m.body, 'mine', m.user_id = me.user_id,
                                  'created_at', m.created_at) as x
        from public.chat_message m
        where m.room_id = p_room and m.message_id > coalesce(p_after, 0) and m.status = 'visible'
          and m.created_at > statement_timestamp() - interval '15 minutes'
          and not exists (select 1 from public.user_block b where b.user_id = me.user_id and b.blocked_user_id = m.user_id)
        order by m.message_id desc limit 99) q), '[]'::jsonb);
end $$;
revoke all on function public.chat_messages(text, text, bigint) from public;
grant execute on function public.chat_messages(text, text, bigint) to anon, authenticated;

-- A report: hidden once chat_hide_reports different people reported it.
create or replace function public.chat_report_message(p_token text, p_message bigint, p_reason text) returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare me public.app_user := public.app_caller(p_token); v_count integer;
begin
    if not exists (select 1 from public.chat_message where message_id = p_message) then return jsonb_build_object('ok', false, 'reason', 'unknown'); end if;
    -- Only people who may chat count: guests are cheap to make, so a guest's report would let one person hide anything.
    if not public.feature_allowed(me.user_id, 'ChatSend') then return jsonb_build_object('ok', false, 'reason', 'not_allowed'); end if;
    insert into public.chat_report(message_id, reporter_id, reason) values (p_message, me.user_id, left(p_reason, 200)) on conflict do nothing;
    select count(distinct reporter_id) into v_count from public.chat_report where message_id = p_message;
    if v_count >= public.setting_int('chat_hide_reports', 3) then update public.chat_message set status = 'hidden' where message_id = p_message; end if;
    return jsonb_build_object('ok', true, 'reports', v_count);
end $$;
revoke all on function public.chat_report_message(text, bigint, text) from public;
grant execute on function public.chat_report_message(text, bigint, text) to anon, authenticated;

-- Registering a shop (verification 3) or a vendor (verification 2); it waits for an admin.
create or replace function public.seller_register(p_token text, p_kind text, p_name text, p_description text, p_details jsonb) returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare me public.app_user := public.app_caller(p_token); v_id bigint; s text;
        v_feature text := case when p_kind = 'shop' then 'RegisterShop' else 'RegisterVendor' end;
begin
    if p_kind not in ('shop', 'vendor') or length(trim(coalesce(p_name, ''))) not between 2 and 60 then
        return jsonb_build_object('ok', false, 'reason', 'bad_request'); end if;
    if not public.feature_allowed(me.user_id, v_feature) then return jsonb_build_object('ok', false, 'reason', 'not_verified'); end if;
    insert into public.seller(owner_user_id, kind, name, description, invited_by_id)
        values (me.user_id, p_kind, trim(p_name), left(p_description, 500), (select user_id from public.app_user where invite_code = p_details->>'invited_by'))
        returning seller_id into v_id;
    if p_kind = 'shop' then
        insert into public.shop_detail(seller_id, station_id, category, location, phone, opens_min, closes_min)
            values (v_id, (p_details->>'station_id')::integer, coalesce(p_details->>'category', 'other'), p_details->>'location',
                    p_details->>'phone', coalesce((p_details->>'opens_min')::smallint, 480), coalesce((p_details->>'closes_min')::smallint, 1260));
    else
        insert into public.vendor_detail(seller_id, sells, area) values (v_id, coalesce(p_details->>'sells', ''), p_details->>'area');
        for s in select jsonb_array_elements_text(coalesce(p_details->'lines', '[]'::jsonb)) loop
            insert into public.vendor_line(seller_id, line_id) values (v_id, s) on conflict do nothing; end loop;
        for s in select jsonb_array_elements_text(coalesce(p_details->'stations', '[]'::jsonb)) limit 10 loop
            insert into public.vendor_station(seller_id, station_id) values (v_id, s::integer) on conflict do nothing; end loop;
    end if;
    return jsonb_build_object('ok', true, 'seller_id', v_id, 'status', 'pending');
end $$;
revoke all on function public.seller_register(text, text, text, text, jsonb) from public;
grant execute on function public.seller_register(text, text, text, text, jsonb) to anon, authenticated;

-- What everyone sees: approved, open sellers (of a station, or all), with their rating and the code to pay them.
create or replace function public.seller_public(p_station integer default null) returns jsonb
language sql stable security definer set search_path = '' as $$
    select coalesce(jsonb_agg(jsonb_build_object(
        'seller_id', s.seller_id, 'kind', s.kind, 'name', s.name, 'description', s.description, 'wallet_discount', s.wallet_discount,
        'owner_name', trim(coalesce(u.first_name, '') || ' ' || coalesce(u.last_name, '')), 'wallet_code', w.wallet_code,
        'station_id', d.station_id, 'category', d.category, 'location', d.location, 'opens_min', d.opens_min, 'closes_min', d.closes_min,
        'sells', v.sells, 'area', v.area,
        'rating', (select round(avg(r.rating)::numeric, 1) from public.seller_review r where r.seller_id = s.seller_id and r.status = 'visible'),
        'reviews', (select count(*) from public.seller_review r where r.seller_id = s.seller_id and r.status = 'visible')
    ) order by s.name), '[]'::jsonb)
    from public.seller s join public.app_user u on u.user_id = s.owner_user_id
    left join public.wallet w on w.user_id = s.owner_user_id
    left join public.shop_detail d on d.seller_id = s.seller_id left join public.vendor_detail v on v.seller_id = s.seller_id
    where s.status = 'approved' and s.active and not s.removed
      and (p_station is null or d.station_id = p_station
           or exists (select 1 from public.vendor_station vs where vs.seller_id = s.seller_id and vs.station_id = p_station)) $$;
revoke all on function public.seller_public(integer) from public;
grant execute on function public.seller_public(integer) to anon, authenticated;

create or replace function public.seller_products(p_seller bigint) returns jsonb
language sql stable security definer set search_path = '' as $$
    select coalesce(jsonb_agg(jsonb_build_object('product_id', p.product_id, 'name', p.name, 'price_rial', p.price_rial,
        'description', p.description, 'available', p.available) order by p.name), '[]'::jsonb)
    from public.product p join public.seller s on s.seller_id = p.seller_id where p.seller_id = p_seller and s.status = 'approved' $$;
revoke all on function public.seller_products(bigint) from public;
grant execute on function public.seller_products(bigint) to anon, authenticated;

-- The owner keeps their products.
create or replace function public.product_save(p_token text, p_seller bigint, p_product jsonb) returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare me public.app_user := public.app_caller(p_token); v_id bigint := (p_product->>'product_id')::bigint;
begin
    if not exists (select 1 from public.seller where seller_id = p_seller and owner_user_id = me.user_id and not removed) then
        return jsonb_build_object('ok', false, 'reason', 'not_owner'); end if;
    if length(trim(coalesce(p_product->>'name', ''))) not between 1 and 80 or coalesce((p_product->>'price_rial')::bigint, -1) < 0 then
        return jsonb_build_object('ok', false, 'reason', 'bad_request'); end if;
    if v_id is null then
        insert into public.product(seller_id, name, price_rial, description, available)
            values (p_seller, trim(p_product->>'name'), (p_product->>'price_rial')::bigint, left(p_product->>'description', 300),
                    coalesce((p_product->>'available')::boolean, true)) returning product_id into v_id;
    else
        update public.product set name = trim(p_product->>'name'), price_rial = (p_product->>'price_rial')::bigint,
            description = left(p_product->>'description', 300), available = coalesce((p_product->>'available')::boolean, true), updated_at = now()
        where product_id = v_id and seller_id = p_seller;
        if not found then return jsonb_build_object('ok', false, 'reason', 'unknown'); end if;
    end if;
    return jsonb_build_object('ok', true, 'product_id', v_id);
end $$;
revoke all on function public.product_save(text, bigint, jsonb) from public;
grant execute on function public.product_save(text, bigint, jsonb) to anon, authenticated;

-- A review: only someone who paid this seller, once.
create or replace function public.seller_review_add(p_token text, p_seller bigint, p_rating integer, p_body text) returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare me public.app_user := public.app_caller(p_token); v_tx bigint;
begin
    if p_rating not between 1 and 5 then return jsonb_build_object('ok', false, 'reason', 'bad_request'); end if;
    select t.transaction_id into v_tx from public.wallet_transaction t
        join public.ledger_entry e on e.transaction_id = t.transaction_id and e.amount_rial > 0
        join public.wallet w on w.wallet_id = e.wallet_id
        join public.seller s on s.owner_user_id = w.user_id and s.seller_id = p_seller
        where t.initiated_by = me.user_id and t.kind = 'purchase' and t.status = 'done' order by t.transaction_id desc limit 1;
    if v_tx is null then return jsonb_build_object('ok', false, 'reason', 'no_purchase'); end if;
    insert into public.seller_review(seller_id, user_id, transaction_id, rating, body) values (p_seller, me.user_id, v_tx, p_rating, left(p_body, 500))
        on conflict (seller_id, user_id) do nothing;
    if not found then return jsonb_build_object('ok', false, 'reason', 'already_reviewed'); end if;
    return jsonb_build_object('ok', true);
end $$;
revoke all on function public.seller_review_add(text, bigint, integer, text) from public;
grant execute on function public.seller_review_add(text, bigint, integer, text) to anon, authenticated;

-- An admin approves or rejects a seller (signed in as an administrator); kept in the audit log.
create or replace function public.seller_decide(p_seller bigint, p_approve boolean, p_note text) returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare v_old text;
begin
    if not public.is_administrator() then raise exception 'not an administrator'; end if;
    select status into v_old from public.seller where seller_id = p_seller;
    if not found then return jsonb_build_object('ok', false, 'reason', 'unknown'); end if;
    update public.seller set status = case when p_approve then 'approved' else 'rejected' end, review_note = left(p_note, 300),
        reviewed_by = auth.uid() where seller_id = p_seller;
    insert into public.audit_log(admin_id, action, table_name, record_id, old_value, new_value)
        values (auth.uid(), 'seller_decide', 'seller', p_seller::text, jsonb_build_object('status', v_old),
                jsonb_build_object('status', case when p_approve then 'approved' else 'rejected' end, 'note', p_note));
    return jsonb_build_object('ok', true);
end $$;
revoke all on function public.seller_decide(bigint, boolean, text) from public, anon;
grant execute on function public.seller_decide(bigint, boolean, text) to authenticated;

-- ===================================================================================== review of odd rides; mission and quiz points (Dec 2026)
-- Owner: a suspicious ride earns nothing until an administrator approves it; rejected ones stay for finding faults.
alter table public.ride add column if not exists reviewed_by uuid;
alter table public.ride add column if not exists reviewed_at timestamptz;
alter table public.ride add column if not exists review_note text;

-- The rides waiting for a decision, oldest first (administrators only, signed in through Supabase Auth).
create or replace function public.rides_in_review() returns jsonb
language plpgsql stable security definer set search_path = '' as $$
begin
    if not public.is_administrator() then raise exception 'not an administrator'; end if;
    return coalesce((select jsonb_agg(x order by x->>'started_at') from (
        select jsonb_build_object(
            'ride_id', r.ride_id, 'user_id', r.user_id, 'started_at', r.started_at, 'doubt', r.doubt,
            'visits', (select count(*) from public.ride_visit v where v.ride_id = r.ride_id),
            'stations', (select string_agg(coalesce(s.name_persian, v.station_id::text), ' ← ' order by v.seq)
                         from public.ride_visit v left join public.stations s on s.station_id = v.station_id where v.ride_id = r.ride_id)
        ) as x
        from public.ride r where r.status = 'suspicious' order by r.started_at limit 200) q), '[]'::jsonb);
end $$;
revoke all on function public.rides_in_review() from public, anon;
grant execute on function public.rides_in_review() to authenticated;

-- An administrator's decision: approved -> the ride counts and earns its points now; rejected -> it stays, earning nothing.
create or replace function public.ride_decide(p_ride uuid, p_approve boolean, p_note text default null) returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare v_user bigint;
begin
    if not public.is_administrator() then raise exception 'not an administrator'; end if;
    update public.ride set status = case when p_approve then 'accepted' else 'rejected' end, reviewed_by = auth.uid(),
            reviewed_at = now(), review_note = left(p_note, 300)
        where ride_id = p_ride and status = 'suspicious' returning user_id into v_user;
    if v_user is null then return jsonb_build_object('ok', false, 'reason', 'not_waiting'); end if;
    if p_approve then perform public.award_ride(v_user, p_ride); end if;
    insert into public.audit_log(admin_id, action, table_name, record_id, new_value)
        values (auth.uid(), 'ride_decide', 'ride', p_ride::text, jsonb_build_object('approved', p_approve, 'note', p_note));
    return jsonb_build_object('ok', true);
end $$;
revoke all on function public.ride_decide(uuid, boolean, text) from public, anon;
grant execute on function public.ride_decide(uuid, boolean, text) to authenticated;

-- The missions the app offers (missions/MissionModel.kt): the server pays each claim by this table, once per period.
-- needs_pro / needs_kyc follow the app's access table (profile/AccessPolicy.kt).
insert into public.mission_def(mission_id, kind, period, target, points, title, needs_pro, needs_kyc) values
    ('chat_daily', 'chat_message', 'daily', 3, 10, 'گفتگوی روزانه', true, 1),
    ('chat_weekly', 'chat_message', 'weekly', 20, 40, 'گفتگوی هفتگی', true, 1),
    ('game_daily', 'game_right', 'daily', 3, 10, 'بازی روزانه', true, 1),
    ('game_weekly', 'game_right', 'weekly', 15, 40, 'بازی هفتگی', true, 1),
    ('wallet_weekly', 'wallet_pay', 'weekly', 1, 30, 'پرداخت هفتگی با کیف پول', false, 1),
    ('invite_seller', 'seller_invite_approved', 'once', 1, 200, 'معرفی فروشنده', false, 1),
    ('report_shop', 'shop_report_approved', 'once', 1, 100, 'گزارش فروشگاه تازه', false, 1),
    ('report_place', 'place_report_approved', 'once', 1, 100, 'گزارش جای دیدنی تازه', false, 1)
on conflict (mission_id) do update set kind = excluded.kind, period = excluded.period, target = excluded.target,
    points = excluded.points, needs_pro = excluded.needs_pro, needs_kyc = excluded.needs_kyc;

-- Points of missions and train quizzes the phone earned (owner, Dec 2026: they count on the server too). Each event has
-- an id made on the phone, so sending it twice is harmless. A mission pays mission_def.points once per period (Tehran
-- day, ISO week, or once), and only to who may do it; a right answer at most quiz_points_each, and a Tehran day's quiz
-- points never more than daily_quiz_points_max. An event that does not qualify is answered (refused) and earns nothing.
-- Private receipt survives lost replies, even for capped events without a ledger entry.
create schema if not exists metromax_sync;
revoke all on schema metromax_sync from public, anon, authenticated;
create table if not exists metromax_sync.point_receipt (
    event_id uuid primary key, passenger bigint not null
);
revoke all on metromax_sync.point_receipt from public, anon, authenticated;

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
                    values (me.user_id, m.mission_id, v_period, m.target, v_at)
                    on conflict (user_id, mission_id, period_key) do update
                       set progress = greatest(public.user_mission.progress, excluded.progress),
                           claimed_at = coalesce(public.user_mission.claimed_at, excluded.claimed_at);
                -- Progress may already be on the row; the points are still paid once, by the ledger key.
                insert into public.point_entry(user_id, amount, reason, source_id)
                    values (me.user_id, m.points, 'mission', 'mission:' || m.mission_id || ':' || v_period) on conflict do nothing;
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

-- ===================================================================================== verification step 1: Shahkar (Dec 2026)
-- Owner: step 1 is Shahkar alone (Ehrazino, https://ehrazino.com/api/v1/shahkar/): the mobile and the national code
-- belong together -> kyc_level 1. Doing it needs Pro (afterwards the verification stays when Pro ends). Its key, and
-- the keys that seal and look up the numbers, live only in Vault (tools/publish/install_kyc_secrets.py). Every call
-- costs money: a person may try a few times a day, and all calls of a day have a cap.
create extension if not exists http with schema extensions;

create table if not exists public.kyc_attempt (
    attempt_id bigint generated always as identity primary key, user_id bigint not null references public.app_user(user_id),
    outcome text not null check (outcome in ('matched', 'not_matched', 'error')),
    http_status integer, request_id text, charged_rial bigint, created_at timestamptz not null default now()
);
create index if not exists kyc_attempt_user on public.kyc_attempt(user_id, created_at);
alter table public.kyc_attempt enable row level security;
revoke all on table public.kyc_attempt from anon, authenticated;

-- An Iranian national code: ten digits, not all the same, with a right check digit.
create or replace function public.valid_national_code(p text) returns boolean
language plpgsql immutable set search_path = '' as $$
declare s integer := 0; r integer;
begin
    if p !~ '^[0-9]{10}$' or p ~ '^(\d)\1{9}$' then return false; end if;
    for i in 1..9 loop s := s + substr(p, i, 1)::integer * (11 - i); end loop;
    r := s % 11;
    return substr(p, 10, 1)::integer = case when r < 2 then r else 11 - r end;
end $$;

-- Persian or Arabic digits to Latin ones, everything else dropped.
create or replace function public.latin_digits(p text) returns text
language sql immutable set search_path = '' as $$
    select regexp_replace(translate(coalesce(p, ''), '۰۱۲۳۴۵۶۷۸۹٠١٢٣٤٥٦٧٨٩', '01234567890123456789'), '[^0-9]', '', 'g') $$;

-- What Ehrazino's answer means (kept apart so the checks can try it without a paid call).
create or replace function public.shahkar_outcome(p_status integer, p_body jsonb) returns text
language sql immutable set search_path = '' as $$
    select case when p_status = 200 and (p_body->>'ok')::boolean is true and p_body->'data' ? 'matched'
                then case when (p_body->'data'->>'matched')::boolean then 'matched' else 'not_matched' end
                else 'error' end $$;

create or replace function public.kyc_secret(p_name text) returns text
language sql stable security definer set search_path = '' as $$
    select decrypted_secret from vault.decrypted_secrets where name = p_name limit 1 $$;
revoke all on function public.kyc_secret(text) from public, anon, authenticated;

-- Backend only. The caller must first consume the SMS challenge and verify mobile ownership
-- against the national ID. Never expose this routine as a client RPC.
create or replace function metromax_private.finish_verified_login(
    p_guest_token text, p_national_code text, p_mobile text
) returns jsonb language plpgsql volatile security invoker set search_path='' as $$
declare
    guest public.app_user; owner_row public.app_user;
    h text := public.kyc_secret('kyc_hmac_key'); seal text := public.kyc_secret('kyc_seal_key');
    code_hash bytea; phone_hash bytea; new_token text; target bigint; fresh boolean; invitation text;
begin
    if nullif(h,'') is null or nullif(seal,'') is null then raise exception 'not_configured'; end if;
    if p_mobile is null or p_mobile !~ '^09[0-9]{9}$' or p_national_code is null
       or not public.valid_national_code(p_national_code) then raise exception 'invalid'; end if;
    select * into guest from public.app_user where token_hash=public.app_token_hash(p_guest_token)
        and status='active' and kyc_level=0 for update;
    if not found then raise exception 'session_ended'; end if;
    code_hash := extensions.hmac(p_national_code,h,'sha256');
    phone_hash := extensions.hmac(p_mobile,h,'sha256');
    perform pg_advisory_xact_lock(hashtextextended(encode(code_hash,'hex'),0));
    select * into owner_row from public.app_user where national_code_hash=code_hash for update;
    fresh := not found;
    if fresh then
        if exists (select 1 from public.app_user where mobile_hash=phone_hash) then
            return jsonb_build_object('ok',false,'reason','conflict');
        end if;
        target := guest.user_id;
        loop
            select string_agg(substr('ABCDEFGHJKMNPQRSTUVWXYZ23456789',1+(get_byte(b,i)%31),1),'')
                into invitation from (select extensions.gen_random_bytes(6) as b) x, generate_series(0,5) i;
            exit when not exists (select 1 from public.app_user where invite_code=invitation);
        end loop;
        update public.app_user set national_code_hash=code_hash, mobile_hash=phone_hash,
            national_code_encrypted=extensions.pgp_sym_encrypt(p_national_code,seal),
            mobile_encrypted=extensions.pgp_sym_encrypt(p_mobile,seal), kyc_level=1,
            invite_code=coalesce(invite_code,invitation)
        where user_id=target;
    else
        if owner_row.mobile_hash is distinct from phone_hash or owner_row.status <> 'active'
           or owner_row.kyc_level < 1 or owner_row.app_id not in (guest.app_id,'ir.metromax') then
            return jsonb_build_object('ok',false,'reason','conflict');
        end if;
        target := owner_row.user_id;
        update public.app_user set token_hash=extensions.gen_random_bytes(32),session_version=session_version+1
            where user_id=guest.user_id;
    end if;
    new_token := encode(extensions.gen_random_bytes(32),'hex');
    update public.app_user set token_hash=public.app_token_hash(new_token),session_version=session_version+1,
        device_id=guest.device_id,app_version=guest.app_version,last_seen_at=now(),
        device_changed_at=case when device_id<>guest.device_id then now() else device_changed_at end
        where user_id=target;
    if fresh then perform public.grant_welcome(target); end if;
    return jsonb_build_object('ok',true,'user_id',target,'token',new_token,'registered',fresh);
end $$;
revoke all on function metromax_private.finish_verified_login(text,text,text) from public,anon,authenticated;

-- Step 1 of verification for the caller. Answers: ok + matched, or ok=false with a reason (no_pro, already, invalid,
-- taken = these numbers verify another account, too_many, busy = the day's cap, not_configured, service = no answer).
create or replace function public.kyc_shahkar(p_token text, p_national_code text, p_mobile text) returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare
    me public.app_user := public.app_caller(p_token);
    v_code text := public.latin_digits(p_national_code); v_mobile text := public.latin_digits(p_mobile);
    v_key text := public.kyc_secret('ehrazino_api_key'); v_hmac text := public.kyc_secret('kyc_hmac_key');
    v_seal text := public.kyc_secret('kyc_seal_key');
    v_code_hash bytea; v_mobile_hash bytea; v_response extensions.http_response; v_body jsonb; v_outcome text; v_invite text;
begin
    if me.kyc_level >= 1 then return jsonb_build_object('ok', false, 'reason', 'already'); end if;
    if not public.is_paid_pro(me.user_id) then return jsonb_build_object('ok', false, 'reason', 'no_pro'); end if;
    if v_mobile ~ '^9[0-9]{9}$' then v_mobile := '0' || v_mobile; end if;
    if not public.valid_national_code(v_code) or v_mobile !~ '^09[0-9]{9}$' then return jsonb_build_object('ok', false, 'reason', 'invalid'); end if;
    if v_key is null or v_hmac is null or v_seal is null then return jsonb_build_object('ok', false, 'reason', 'not_configured'); end if;
    v_code_hash := extensions.hmac(v_code, v_hmac, 'sha256');
    v_mobile_hash := extensions.hmac(v_mobile, v_hmac, 'sha256');
    if exists (select 1 from public.app_user u where u.user_id <> me.user_id and u.kyc_level >= 1
               and (u.national_code_hash = v_code_hash or u.mobile_hash = v_mobile_hash)) then
        return jsonb_build_object('ok', false, 'reason', 'taken'); end if;
    if (select count(*) from public.kyc_attempt a where a.user_id = me.user_id and a.created_at > now() - interval '1 day')
       >= public.setting_int('kyc_attempts_per_day', 3) then return jsonb_build_object('ok', false, 'reason', 'too_many'); end if;
    if (select count(*) from public.kyc_attempt a where a.created_at > now() - interval '1 day')
       >= public.setting_int('kyc_calls_per_day_max', 200) then return jsonb_build_object('ok', false, 'reason', 'busy'); end if;
    perform extensions.http_set_curlopt('CURLOPT_TIMEOUT_MS', '20000');
    begin
        v_response := extensions.http(('POST', 'https://ehrazino.com/api/v1/shahkar/',
            array[extensions.http_header('Authorization', 'Bearer ' || v_key)], 'application/json',
            jsonb_build_object('nationalCode', v_code, 'mobile', v_mobile)::text)::extensions.http_request);
        v_body := v_response.content::jsonb;
    exception when others then
        v_body := null;
    end;
    v_outcome := public.shahkar_outcome(v_response.status, v_body);
    insert into public.kyc_attempt(user_id, outcome, http_status, request_id, charged_rial)
        values (me.user_id, v_outcome, v_response.status, v_body->>'requestId', (v_body->'billing'->>'amountRial')::bigint);
    if v_outcome = 'error' then return jsonb_build_object('ok', false, 'reason', 'service'); end if;
    if v_outcome = 'not_matched' then return jsonb_build_object('ok', true, 'matched', false); end if;
    loop   -- an invite code of the app's form (profile/Invites.kt), unique
        select string_agg(substr('ABCDEFGHJKMNPQRSTUVWXYZ23456789', 1 + (get_byte(b, i) % 31), 1), '') into v_invite
        from (select extensions.gen_random_bytes(6) as b) x, generate_series(0, 5) i;
        exit when not exists (select 1 from public.app_user where invite_code = v_invite);
    end loop;
    update public.app_user set kyc_level = 1,
            national_code_encrypted = extensions.pgp_sym_encrypt(v_code, v_seal), national_code_hash = v_code_hash,
            mobile_encrypted = extensions.pgp_sym_encrypt(v_mobile, v_seal), mobile_hash = v_mobile_hash,
            invite_code = coalesce(invite_code, v_invite)
        where user_id = me.user_id;
    return jsonb_build_object('ok', true, 'matched', true);
end $$;
revoke all on function public.kyc_shahkar(text, text, text) from public;
-- Reapplying v2 must never reopen a legacy verification route after the OTP migration.
do $$ begin
    if to_regprocedure('public.login_flow(text,text,text,text,text)') is null then
        grant execute on function public.kyc_shahkar(text, text, text) to anon, authenticated;
    else
        revoke all on function public.kyc_shahkar(text, text, text) from anon, authenticated;
    end if;
end $$;

-- ===================================================================================== free period (owner, Dec 2026)
-- While base_setting Skipping_pro_and_enable_pro_for_all is 1 everyone has the Pro features (is_pro), and the subscriptions people already have
-- do not run down: once a day (Tehran) every running one ends a day later and every one still to come starts a day
-- later. pro_freeze_day records the days done, so a second run on the same day changes nothing.
create table if not exists public.pro_freeze_day (
    day date primary key, extended integer not null default 0, created_at timestamptz not null default now()
);
alter table public.pro_freeze_day enable row level security;
revoke all on table public.pro_freeze_day from anon, authenticated;

create or replace function public.pro_for_all_tick() returns integer
language plpgsql volatile security definer set search_path = '' as $$
declare v_day date := (now() at time zone 'Asia/Tehran')::date; v_count integer;
begin
    if public.setting_int('Skipping_pro_and_enable_pro_for_all', 0) <> 1 then return 0; end if;
    insert into public.pro_freeze_day(day) values (v_day) on conflict do nothing;
    if not found then return 0; end if;
    update public.subscription set starts_at = starts_at + interval '1 day' where starts_at > now();
    update public.subscription set ends_at = ends_at + interval '1 day' where ends_at > now();
    get diagnostics v_count = row_count;
    update public.pro_freeze_day set extended = v_count where day = v_day;
    return v_count;
end $$;
revoke all on function public.pro_for_all_tick() from public, anon, authenticated;

-- Idempotent diagnostic uploads. Store app stack frames only, without exception messages or logs.
alter table public.crash_report add column if not exists event_key uuid;
create unique index if not exists crash_report_user_event on public.crash_report(user_id,event_key);
create or replace function public.submit_recent_crash(p_token text,p_event uuid,p_version integer,
    p_android integer,p_trace text,p_at timestamptz) returns boolean
language plpgsql security definer set search_path = '' as $$
declare me public.app_user := public.app_caller(p_token);
begin
    if public.setting_int('Send_100_Recently_BugApp_to_Server',0) <> 1 then return false; end if;
    if p_event is null or p_version is null or p_trace is null or length(p_trace) not between 1 and 4096
        or p_at is null then raise exception 'invalid_crash'; end if;
    insert into public.crash_report(user_id,event_key,app_version,android_version,stack_trace,created_at)
      values(me.user_id,p_event,p_version,p_android,p_trace,p_at)
      on conflict (user_id,event_key) do nothing;
    return true;
end $$;
revoke all on function public.submit_recent_crash(text,uuid,integer,integer,text,timestamptz) from public;
grant execute on function public.submit_recent_crash(text,uuid,integer,integer,text,timestamptz) to anon,authenticated;

-- Reports expire with their message. Rows disappear from reads at the boundary, independently of cron.
-- Server-authored companions share the same room, sequence and retention as passenger messages.
alter table public.chat_message alter column user_id drop not null;
create or replace function public.chat_companion_reply() returns trigger
language plpgsql security definer set search_path = '' as $$
declare first_turn boolean;
begin
    if new.user_id is null or not public.feature_allowed(new.user_id,'Companions') then return new; end if;
    perform pg_advisory_xact_lock(hashtextextended(new.room_id, 1));
    select not exists(select 1 from public.chat_message where room_id=new.room_id and user_id is null
        and created_at > statement_timestamp()-interval '15 minutes') into first_turn;
    insert into public.chat_message(room_id,alias,body)
    values(new.room_id,case when first_turn or new.message_id%2=0 then 'آوا · ربات' else 'رادین · ربات' end,
        case when new.body like '%سلام%' then 'سلام هم‌سفر! سفرت چطور بوده؟'
             when new.body like '%بازی%' then 'من پایهٔ دوز هستم. حریف را از بازی اتاق انتخاب کن.'
             else 'این مسیر را بیشتر با موسیقی دوست داری یا بازی؟' end);
    if first_turn then
        insert into public.chat_message(room_id,alias,body) values(new.room_id,'رادین · ربات','آوا، من هم برای یک دور بازی آماده‌ام!');
    end if;
    return new;
end $$;
revoke all on function public.chat_companion_reply() from public,anon,authenticated;
create or replace trigger chat_companion_after_send after insert on public.chat_message
    for each row when (new.user_id is not null) execute function public.chat_companion_reply();

alter table public.chat_report drop constraint if exists chat_report_message_id_fkey;
alter table public.chat_report add constraint chat_report_message_id_fkey foreign key(message_id)
    references public.chat_message(message_id) on delete cascade;
create index if not exists chat_message_expiry on public.chat_message(created_at);
create or replace function public.purge_expired_chat() returns void
language sql volatile security definer set search_path = '' as $$
    delete from public.chat_message where created_at <= statement_timestamp() - interval '15 minutes'
$$;
revoke all on function public.purge_expired_chat() from public, anon, authenticated;
select cron.schedule('chat-expiry','5 seconds','select public.purge_expired_chat()');
comment on table public.chat_message is 'پیام‌های گفتگو؛ ۱۵ دقیقه نگه داشته می‌شوند';
-- End chat retention migration

-- Room duels: two passengers share one server-authoritative board.
create table if not exists public.room_duel (
    duel_id bigint generated always as identity primary key,
    room_id text not null, first_player bigint not null references public.app_user,
    second_player bigint references public.app_user, board text not null default '.........',
    updated_at timestamptz not null default now(), finished boolean not null default false
);
create index if not exists room_duel_open on public.room_duel(room_id, updated_at) where not finished;
alter table public.room_duel enable row level security;
revoke all on public.room_duel from public, anon, authenticated;
comment on table public.room_duel is 'بازی دوز دو مسافر در اتاق سفر';

alter table public.room_duel add column if not exists bot_slot smallint;
alter table public.room_duel drop constraint if exists room_duel_check;
alter table public.room_duel drop constraint if exists room_duel_bot_slot_check;
alter table public.room_duel add constraint room_duel_bot_slot_check
    check (bot_slot is null or (bot_slot in (1,2) and second_player is null));
create or replace function public.duel_winner(board text) returns text
language sql immutable strict set search_path='' as $$
    select substr(board,a,1) from (values (1,2,3),(4,5,6),(7,8,9),(1,4,7),(2,5,8),(3,6,9),(1,5,9),(3,5,7)) as lines(a,b,c)
    where substr(board,a,1)<>'.' and substr(board,a,1)=substr(board,b,1) and substr(board,a,1)=substr(board,c,1) limit 1
$$;
revoke all on function public.duel_winner(text) from public,anon,authenticated;

-- Matchmaking serializes joins within a room; a position is changed under a row lock only at the expected revision.
create or replace function public.room_duel_play(p_token text, p_room text, p_action text, p_id bigint,
    p_cell integer, p_revision integer) returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare me public.app_user := public.app_caller(p_token); g public.room_duel; n integer; mine text; winner text; slot smallint; bot_cell integer;
begin
    if not public.feature_allowed(me.user_id,'Game') or length(coalesce(p_room,'')) not between 1 and 200 then
        return jsonb_build_object('error','unavailable'); end if;
    if p_action in ('join','bot1','bot2') then
        slot := case p_action when 'bot1' then 1 when 'bot2' then 2 end;
        if slot is not null and not public.feature_allowed(me.user_id,'Companions') then
            return jsonb_build_object('error','unavailable'); end if;
        perform pg_advisory_xact_lock(hashtextextended(p_room,0));
        select * into g from public.room_duel where room_id=p_room and not finished and updated_at>now()-interval '30 minutes'
            and bot_slot is not distinct from slot and me.user_id in (first_player,second_player) order by duel_id desc limit 1 for update;
        if not found then
            select * into g from public.room_duel where room_id=p_room and slot is null and bot_slot is null and not finished and second_player is null
                and updated_at>now()-interval '30 minutes' order by duel_id limit 1 for update;
            if found then update public.room_duel set second_player=me.user_id,updated_at=now() where duel_id=g.duel_id returning * into g;
            else insert into public.room_duel(room_id,first_player,bot_slot) values(p_room,me.user_id,slot) returning * into g; end if;
        end if;
    else
        select * into g from public.room_duel where duel_id=p_id and room_id=p_room and me.user_id in(first_player,second_player)
            and updated_at>now()-interval '30 minutes' for update;
        if not found then return jsonb_build_object('error','expired'); end if;
    end if;
    mine := case when g.first_player=me.user_id then 'X' else 'O' end;
    n := length(replace(g.board,'.',''));
    if p_action='move' and not g.finished and (g.second_player is not null or g.bot_slot is not null) and p_revision=n and p_cell between 0 and 8
        and substr(g.board,p_cell+1,1)='.' and mine=(case when n%2=0 then 'X' else 'O' end) then
        g.board := overlay(g.board placing mine from p_cell+1 for 1);
        n := n+1;
    end if;
    winner := public.duel_winner(g.board);
    if p_action='move' and g.bot_slot is not null and n%2=1 and n<9 and winner is null then
        select pos into bot_cell from generate_series(1,9) pos where substr(g.board,pos,1)='.'
        order by case when public.duel_winner(overlay(g.board placing 'O' from pos for 1))='O' then 0
                      when public.duel_winner(overlay(g.board placing 'X' from pos for 1))='X' then 1
                      when pos=5 then 2 else 3 end, case when g.bot_slot=1 then pos else -pos end limit 1;
        g.board := overlay(g.board placing 'O' from bot_cell for 1);
        n := n+1;
        winner := public.duel_winner(g.board);
    end if;
    if p_action='move' then
        update public.room_duel set board=g.board,finished=(winner is not null or n=9),updated_at=now()
            where duel_id=g.duel_id and board<>g.board;
    end if;
    return jsonb_build_object('id',g.duel_id,'board',g.board,'mine',mine,'ready',(g.second_player is not null or g.bot_slot is not null),'winner',winner);
end $$;
revoke all on function public.room_duel_play(text,text,text,bigint,integer,integer) from public;
grant execute on function public.room_duel_play(text,text,text,bigint,integer,integer) to anon,authenticated;

-- BEGIN account restore
-- After a new install the phone downloads the account, not the ride list, the travel analysis or favourite trips.
-- The same definitions live in account_restore.sql, which is what is applied on its own.

create or replace function public.save_profile(p_token text, p_first_name text, p_last_name text, p_avatar_id integer)
returns jsonb language plpgsql volatile security definer set search_path = '' as $$
declare me public.app_user := public.app_caller(p_token);
        v_first text := nullif(btrim(coalesce(p_first_name, '')), '');
        v_last text := nullif(btrim(coalesce(p_last_name, '')), '');
begin
    if v_first is null or char_length(v_first) > 40 or char_length(coalesce(v_last, '')) > 40 then
        return jsonb_build_object('ok', false, 'reason', 'bad_name');
    end if;
    if p_avatar_id is null or p_avatar_id not between 1 and 100 then
        return jsonb_build_object('ok', false, 'reason', 'bad_avatar');
    end if;
    update public.app_user
       set first_name = v_first, last_name = v_last, avatar_id = p_avatar_id
     where user_id = me.user_id;
    return jsonb_build_object('ok', true);
end $$;
revoke all on function public.save_profile(text, text, text, integer) from public;
grant execute on function public.save_profile(text, text, text, integer) to anon, authenticated;
comment on function public.save_profile(text, text, text, integer) is 'نام، نام خانوادگی و آواتار همین حساب؛ نام خالی پذیرفته نمی‌شود';

create or replace function public.save_mission_progress(p_token text, p_rows jsonb)
returns jsonb language plpgsql volatile security definer set search_path = '' as $$
declare me public.app_user := public.app_caller(p_token); r jsonb; m public.mission_def;
        v_day date := (now() at time zone 'Asia/Tehran')::date; v_period text; v_progress integer; v_claimed boolean;
begin
    if jsonb_typeof(p_rows) is distinct from 'array' or jsonb_array_length(p_rows) > 20 then
        return jsonb_build_object('ok', false, 'reason', 'bad_request');
    end if;
    for r in select * from jsonb_array_elements(p_rows) loop
        select * into m from public.mission_def where mission_id = r->>'mission_id' and active;
        if not found then continue; end if;
        v_period := case m.period when 'daily' then v_day::text
                                  when 'weekly' then to_char(v_day, 'IYYY') || '-W' || extract(week from v_day)::int
                                  else 'once' end;
        if coalesce(r->>'period_key', '') <> v_period then continue; end if;
        begin
            v_progress := (r->>'progress')::integer;
        exception when data_exception then
            continue;
        end;
        if v_progress is null or v_progress < 0 then continue; end if;
        v_progress := least(v_progress, m.target);
        v_claimed := coalesce((r->>'claimed')::boolean, false) and v_progress >= m.target;
        insert into public.user_mission(user_id, mission_id, period_key, progress, claimed_at)
        values (me.user_id, m.mission_id, v_period, v_progress, case when v_claimed then now() end)
        on conflict (user_id, mission_id, period_key) do update
           set progress = greatest(public.user_mission.progress, excluded.progress),
               claimed_at = coalesce(public.user_mission.claimed_at, excluded.claimed_at);
    end loop;
    return jsonb_build_object('ok', true);
end $$;
revoke all on function public.save_mission_progress(text, jsonb) from public;
grant execute on function public.save_mission_progress(text, jsonb) to anon, authenticated;
comment on function public.save_mission_progress(text, jsonb) is 'پیشرفت ماموریت دورهٔ جاری؛ امتیاز فقط با submit_points داده می‌شود';

create or replace function public.app_restore(p_token text) returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare me public.app_user := public.app_caller(p_token);
        seal text := public.kyc_secret('kyc_seal_key');
        v_mobile text; v_code text; v_day date := (now() at time zone 'Asia/Tehran')::date;
begin
    if seal is not null and me.mobile_encrypted is not null then
        v_mobile := extensions.pgp_sym_decrypt(me.mobile_encrypted, seal);
    end if;
    if seal is not null and me.national_code_encrypted is not null then
        v_code := extensions.pgp_sym_decrypt(me.national_code_encrypted, seal);
    end if;
    return jsonb_build_object(
        'first_name', me.first_name,
        'last_name', me.last_name,
        'avatar_id', me.avatar_id,
        'kyc_level', me.kyc_level,
        'mobile', v_mobile,
        'national_code', v_code,
        'invite_code', case when me.kyc_level >= 1 then me.invite_code end,
        'quiz_points', (select coalesce(sum(e.amount), 0) from public.point_entry e where e.user_id = me.user_id and e.reason = 'quiz'),
        'quiz_correct', (select count(*) from public.point_entry e where e.user_id = me.user_id and e.reason = 'quiz'),
        'mission_points', (select coalesce(sum(e.amount), 0) from public.point_entry e where e.user_id = me.user_id and e.reason = 'mission'),
        'missions', coalesce((
            select jsonb_agg(jsonb_build_object(
                'mission_id', u.mission_id, 'period_key', u.period_key, 'progress', u.progress,
                'claimed', u.claimed_at is not null) order by u.mission_id)
            from public.user_mission u
            join public.mission_def d on d.mission_id = u.mission_id
            where u.user_id = me.user_id
              and u.period_key = case d.period when 'daily' then v_day::text
                                               when 'weekly' then to_char(v_day, 'IYYY') || '-W' || extract(week from v_day)::int
                                               else 'once' end
        ), '[]'::jsonb),
        'stations', coalesce((
            select jsonb_agg(s.station_id order by s.station_id)
            from (select distinct v.station_id
                  from public.ride_visit v join public.ride r on r.ride_id = v.ride_id
                  where r.user_id = me.user_id and r.status = 'accepted') s
        ), '[]'::jsonb),
        'medals', coalesce((select jsonb_agg(m.line_id order by m.line_id) from public.user_medal m where m.user_id = me.user_id), '[]'::jsonb)
    );
end $$;
revoke all on function public.app_restore(text) from public;
grant execute on function public.app_restore(text) to anon, authenticated;
comment on function public.app_restore(text) is 'دادهٔ حساب برای نصب تازه: نام، احراز، معرفی، مسابقه، ماموریت، تمبر و مدال؛ بدون فهرست سفر';
-- END account restore

-- BEGIN announcements
-- Owner: insert into public.announcement(title, body, audience, starts_at, ends_at)
-- audience: all | verified | pro. The phone pulls these into its inbox on every sync.
comment on table public.announcement is 'اطلاعیه‌های همگانی؛ گوشی با app_announcements می‌خواند و در صندوق اعلان‌ها نشان می‌دهد';
comment on column public.announcement.audience is 'مخاطب: all همه، verified احرازشده، pro دارندگان اشتراک';
comment on column public.announcement.starts_at is 'از این زمان نشان داده می‌شود';
comment on column public.announcement.ends_at is 'تا این زمان؛ خالی = بدون پایان';

create or replace function public.app_announcements(p_token text) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare me public.app_user := public.app_caller(p_token);
begin
    return coalesce((
        select jsonb_agg(jsonb_build_object(
            'id', a.announcement_id,
            'title', a.title,
            'body', a.body,
            'audience', a.audience,
            'starts_at', a.starts_at
        ) order by a.starts_at desc, a.announcement_id desc)
        from (
            select * from public.announcement a
            where a.starts_at <= now()
              and (a.ends_at is null or a.ends_at > now())
              and (
                a.audience = 'all'
                or (a.audience = 'verified' and me.kyc_level >= 1)
                or (a.audience = 'pro' and public.is_pro(me.user_id))
              )
            order by a.starts_at desc, a.announcement_id desc
            limit 50
        ) a
    ), '[]'::jsonb);
end $$;
revoke all on function public.app_announcements(text) from public;
grant execute on function public.app_announcements(text) to anon, authenticated;
comment on function public.app_announcements(text) is 'اطلاعیه‌های فعال برای همین حساب؛ بدون پوش اجباری، گوشی در صندوق اعلان می‌گذارد';
-- END announcements

-- BEGIN passenger gaps
-- Live champions board, per-user inbox rows, and the newest installable APK from app_release.

create or replace function public.competition_top(p_token text, p_limit integer default 50) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare
    me public.app_user := public.app_caller(p_token);
    v_limit integer := greatest(1, least(coalesce(p_limit, 50), 100));
begin
    if me.kyc_level < 1 then
        return jsonb_build_object('entries', '[]'::jsonb);
    end if;
    return jsonb_build_object(
        'entries', coalesce((
            select jsonb_agg(jsonb_build_object(
                'place', t.place,
                'name', t.name,
                'avatar_id', t.avatar_id,
                'points', t.points,
                'rank', t.rank,
                'me', t.me
            ) order by t.place)
            from (
                select
                    row_number() over (order by pts.points desc, u.user_id)::integer as place,
                    nullif(trim(both from coalesce(u.first_name, '') || ' ' || coalesce(u.last_name, '')), '') as name,
                    coalesce(u.avatar_id, 1) as avatar_id,
                    pts.points,
                    coalesce((select max(d.level) from public.rank_def d where d.min_points <= pts.points), 1) as rank,
                    (u.user_id = me.user_id) as me
                from public.app_user u
                join lateral (
                    select coalesce(sum(pe.amount), 0)::integer as points
                    from public.point_entry pe where pe.user_id = u.user_id
                ) pts on true
                where u.status = 'active' and u.kyc_level >= 1 and pts.points > 0
                order by pts.points desc, u.user_id
                limit v_limit
            ) t
        ), '[]'::jsonb)
    );
end $$;
revoke all on function public.competition_top(text, integer) from public;
grant execute on function public.competition_top(text, integer) to anon, authenticated;
comment on function public.competition_top(text, integer) is '۵۰ نفر برتر رقابت (احرازشده)؛ نام نمایشی بدون موبایل و کد ملی';

create or replace function public.app_notifications(p_token text) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare me public.app_user := public.app_caller(p_token);
begin
    return coalesce((
        select jsonb_agg(jsonb_build_object(
            'id', n.notification_id,
            'title', n.title,
            'body', n.body,
            'created_at', n.created_at
        ) order by n.created_at desc, n.notification_id desc)
        from (
            select * from public.notification n
            where n.user_id = me.user_id
            order by n.created_at desc, n.notification_id desc
            limit 50
        ) n
    ), '[]'::jsonb);
end $$;
revoke all on function public.app_notifications(text) from public;
grant execute on function public.app_notifications(text) to anon, authenticated;
comment on function public.app_notifications(text) is 'پیام‌های شخصی همین حساب از جدول notification';

create or replace function public.notification_mark_read(p_token text, p_ids bigint[]) returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare me public.app_user := public.app_caller(p_token);
begin
    update public.notification n
       set read_at = coalesce(n.read_at, now())
     where n.user_id = me.user_id
       and n.notification_id = any (p_ids);
    return jsonb_build_object('ok', true);
end $$;
revoke all on function public.notification_mark_read(text, bigint[]) from public;
grant execute on function public.notification_mark_read(text, bigint[]) to anon, authenticated;

create or replace function public.app_latest_release() returns jsonb
language plpgsql stable security definer set search_path = '' as $$
begin
    return (
        select jsonb_build_object(
            'version_code', r.version_code,
            'version_name', r.version_name,
            'url', r.url,
            'sha256', r.checksum_sha256,
            'notes', coalesce(r.notes, ''),
            'required', r.required
        )
        from public.app_release r
        where r.url is not null and length(r.url) > 8
          and r.checksum_sha256 is not null and length(r.checksum_sha256) = 64
        order by r.version_code desc
        limit 1
    );
end $$;
revoke all on function public.app_latest_release() from public;
grant execute on function public.app_latest_release() to anon, authenticated;
comment on function public.app_latest_release() is 'تازه‌ترین ردیف app_release با نشانی و checksum معتبر برای به‌روزرسانی داخل‌برنامه';
-- END passenger gaps
