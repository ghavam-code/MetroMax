# MetroMax data design v2 (agreed with the owner, Dec 2026)

## 1.1.164 delivery and storage

Only User Release is eligible for public distribution. Admin is a private collection tool.
Release imports the verified network and six structured supplements into separate SQLCipher databases.
The same generation selects both databases and ten encrypted map files. OfflineSet pins the reader,
verifies encrypted receipts and retains the rollback generation. Personal stores are independent.
Admin recording files contain authenticated blocks. Only the Admin worker, explicit document export
and a read-only URI grant stream JSON to their recipients. The recipient controls its own copy.

> **مرجع فنی مصوب** · آخرین تغییر پیش از سامان‌دهی 2026-12-13 · [نمایهٔ مستندات](DOCUMENTATION_INDEX.md)
> طرح دادهٔ v2 و سطوح دسترسی. برای وضعیت اجرا، کد و مهاجرت را بررسی کنید.

The binding description of what lives online, what lives on the phone, and the rules between them. Persian copy
for the owner: `docs/database-design.html` (offline page; keep both in step). Server DDL: `tools/publish/schema_v2.sql`
(additive; applied with `tools/publish/apply_schema_v2.py`, which also seeds and self-checks inside a rolled-back
transaction). Persian table/column descriptions: `tools/publish/schema_v2_names.py`.

## 1. Categories of data
| # | Category | Rule |
|---|---|---|
| 1 | Online only | Never stored on the phone; seen only while online (wallet, sellers, chat, KYC, leaderboards). |
| 2 | Phone first | Written on the phone at once, shown at once as "pending"; the phone sends **events** through the outbox; the **server computes** points, medals and missions and its numbers are the final ones. |
| 3 | Reference | The server is the source; the phone keeps a copy and refreshes it (version per dataset, checked every 24 h). |
| 4 | Phone only | Settings (theme, alarms, city, pins), the live tracking log. |
| 5 | Send only | Feedback, crash reports, admin survey files: sent, never pulled back. |

Exception: the subscription's end date is server-made but kept on the phone (to be signed later) so Pro works
underground; offline more than `entitlement_recheck_days` (30) days → ask the server again.

## 2. Security
- Transport: HTTPS (TLS) only, no cleartext anywhere; only the phone's own certificate authorities are trusted (never a
  user-installed one); the online database's keys are pinned (`res/xml/network_security_config.xml`, pins lapse with
  the version). A second layer of encryption inside TLS would add nothing: its key would ship inside the APK. Integrity
  of what the server hands out is by Ed25519 signatures (subscription, metro data bundles). PC tools connect with
  `sslmode=verify-full` against Supabase's root (`tools/publish/supabase-root-2021.crt`): encrypted and the server
  proven. The phone keeps the numbers of `app_me` it shows, plus station ids, quiz and mission totals and the invite code from `app_restore`. The name, mobile and national code go into the sealed profile, not into plain storage. The ride list, travel analysis and favourite trips are not downloaded.
- Phone DBs encrypted with SQLCipher, key sealed by the Android Keystore (see §12); `metro.db` (public) stays plain.
- Server: every v2 table has RLS on, no anon/authenticated grants; only reference tables are public-read. Every action
  is a `SECURITY DEFINER` function (`set search_path = ''`) that finds the caller from the app token.
- Sensitive columns are stored encrypted (`*_encrypted`) with a SHA-256 `*_hash` for uniqueness/lookup. Hash is
  only for things never read back (tokens, lookups). The app token is random 32 bytes; only its hash is on the server.
- Cell data (`signal_station_map`, `neighbour_signal_station_map`) is no longer anon-readable (owner, Dec 2026); it
  ships inside the app.

## 3. Identity and login
- First start: `app_register(device_id, version, app_id)` makes a **guest** `app_user` and returns a token. Installing
  again on the same phone **rejoins that phone's guest** (same points and rides; owner, Dec 2026) with a new token (the
  old one ends). Matched by device id and edition (`app_id`: the user and admin editions on one phone share the device
  id but keep separate guests); only an unverified guest is rejoined this way, a verified account needs a login. Only a
  broad limit remains (300 registrations a minute in all).
- `app_user.device_id` = the user's **last** phone; **not unique** (several accounts may live on one phone).
- Logging in on a new phone (SMS code, when a provider exists) replaces the token and bumps `session_version`; the old
  phone gets `session_ended` on its next call and logs out **that user only**.
- Verification (KYC) levels: 1 = Shahkar alone (mobile and national code belong together; Ehrazino, `kyc_shahkar`,
  owner Dec 2026: no SMS step), 2 + national card, 3 + business licence. Doing step 1 needs Pro; the result stays when
  Pro ends. Mobile and national code are stored sealed (`pgp_sym_encrypt`) with an HMAC for lookups (keys in Vault);
  numbers already verified on another account are refused (no merging: Shahkar proves the pair, not who holds the SIM).
- Local 1.1.137 migration, pending deployment. Installation no longer grants a trial. A trusted backend must
  consume an SMS challenge and match the mobile owner before calling `metromax_private.finish_verified_login`.
  This separate path does not require a purchase. The client cannot call it. The legacy paid verification
  endpoint above remains unchanged. Production SMS and account switching are not enabled in the preview.
- The identity ledger keys a single 30-day welcome subscription by the server HMAC of the national ID.
  Existing welcome subscriptions stay intact. The old device ledger is historical only. A matching pair on
  another phone rotates the session without merging guests. Conflicting pairs require separate recovery.
- Subscription works for guests too (tied to the guest on that phone; lost with the phone unless verified). Rides from
  before verification earn points once verified; until then the person is told they are **not in the real competition**.
- Logout: send the outbox, then wipe that user's phone data; a fresh guest follows.

## 4. Access (two independent conditions: Pro, verification)
| Free | Pro | Verification only | Pro **and** verification |
|---|---|---|---|
| simple routing, station guide and stories, shops view, profile, inbox, missions view, chat/game viewing, duel games, feedback, settings | live map and station detection, tracking and alarm, live trains, my-trips analysis, Pro avatars, favourite trips | wallet and pay (1), invites (1, both sides), points/competition/medals ranking (1), report a new shop (1), vendor (2), shop (3) | chat send, online game/quiz, chat and game missions |

Each section's live switch, Pro need and verification level is the row in `all_section_isactive_subscription_account`.

Admin = its own edition (as today); each admin to sign in personally with a role (roles/permissions tables ready).

## 5. Invites (`redeem_invite`)
Both verified; not one's own code; **different phones** (else "phones must differ"); once per person; **once per phone**
(`invite_one_per_device`). No yearly cap. Both sides get `invite_reward_days` (7) days of Pro and `invite_reward_points`
(500) points.

## 6. Wallet
- Double entry in **rials** (bigint): `wallet_transaction` + two `ledger_entry` rows that sum to zero; `request_key`
  unique (no double charge); corrections only by reversal. `wallet.balance_rial` is a cached sum.
- Transfers between people allowed (both verified, receiver's name shown before sending); contacts list
  (`wallet_contact`). Buying from a seller = `purchase`. No fee.
- Daily limits (`limit_rule`, per user type, override per user, null = unlimited): normal withdraw 100k toman,
  transfer/purchase 20M toman; sellers withdraw unlimited. Subscription purchasable from the wallet.
- SMS, Shahkar, gateway, settlement: their functions are written when a provider is connected (nothing is faked meanwhile).
- Release only after the legal permits (owner).
- App: one top-up service, «شارژ کارت بلیت (مترو و BRT)»; phone credit and internet packages removed.

## 7. Sellers
`seller` (shop or vendor; many per user, each approved by an admin; one person may be both) + `shop_detail` /
`vendor_detail` / `vendor_line` / `vendor_station`; `product`; `seller_review` only after a purchase
(`transaction_id`), one per person; `place_report`.

## 8. Chat and games
Rooms per train/station and day; **everyone reads** (guests only read and watch, owner Dec 2026), writing and
reporting need Pro + verification; message ≤ 50 chars, one per `chat_message_gap_sec` (10) s, kept 15 minutes
(`chat_messages` hides older rows at once; `purge_expired_chat` deletes them, cron `chat-expiry` every 5 seconds), hidden
after `chat_hide_reports` (3) reports from different people, banned-word filter, alias shown (admin sees the account).
Quiz answers never reach the phone before the round's deadline; server time decides.

## 9. Rides, points, medals, missions
- Phone sends rides (`submit_rides`, ≤ 50 per batch; ids made on the phone → de-duplicated). Odd rides are **not
  refused** (owner, Dec 2026: they show the app's faults): kept with `ride.status = 'suspicious'` and the reason in
  `ride.doubt` (in Persian: out of order, outside the ride's time, older than 45 days, from the future, faster than
  150 km/h over > 3 km). Such a ride **earns nothing until an administrator decides** (owner, Dec 2026):
  `rides_in_review` / `ride_decide` (admin edition, online-data viewer); approved → points now, rejected → kept
  without points. Only accepted rides count for later points and medals; `app_me.rides_in_review` tells the person. Only what cannot be stored is refused (malformed, no visits,
  > 200 visits, a station that does not exist). Cells of normal users are never sent.
- Points (`point_rule`): station 10, new station 30, trip 20, complete line 300 (+ medal); daily cap
  `daily_trip_points_max` (1500). The 5-point "data" mark no longer counts for normal users. Ranks: `rank_def` (100,
  same formula as `Ranks.kt`). The phone counts ride points the same way (`profile/RidePoints.kt`, daily cap included)
  and survey marks only in the admin edition. Points → Pro: `points_to_pro` from the server's points, spent ones in
  `points_spend` (rank unchanged). Missions and quiz answers go to the server as events (`submit_points`, outbox type `points`): a mission is paid by
  `mission_def` once per period (Tehran day, ISO week, once) and only to who may do it; a right answer at most
  `quiz_points_each` (4), a day's quiz points at most `daily_quiz_points_max` (200). Unfinished mission progress is saved with `save_mission_progress` and paid only when `submit_points` claims it. After a new install, `app_restore` returns the name, verification numbers, invite code, quiz and mission totals, current mission progress, visited station ids and medals. The headline points and rank are the server's; unsent rides and points stay on a waiting line. Review and shop points: phone only
  until shops move to the server.
  Leaderboard and prizes: verified users only; winners checked by an admin.
- Raw rides kept 2 years; aggregates forever.

## 10. Reference data
Existing tables stay (design name → table): Line → `metro_lines`, Station → `stations`, Route → `line_directions`,
RouteStop → `direction_stops`, TrackShape → `track_points` / `map_track_bends`, timetable → `timetable_patterns` /
`timetable_pattern_stops` / `timetable_trips` / `line_timings`, cells → `signal_station_map` /
`neighbour_signal_station_map`, survey uploads → `phone_uploads`. New: `city`, `station_facility`, `place`,
`station_story`, `holiday`, `service_notice`, `base_setting`, `all_section_isactive_subscription_account`,
`app_release`, `announcement`, `data_version`.
- `base_setting`: one row per setting (`setting_id`, `name`, `description`, `int_value`, `text_value`, `updated_at`);
  the app ignores unknown names and uses its own default for a missing row.
- Section access lives only in `all_section_isactive_subscription_account` (`section_key`, `is_active`, `subscription`,
  `account`). `app_settings_snapshot` sends those rows as `sections`; `feature_allowed` reads the same table.
  Copies named `IsActive_*` / `Subscription_*` / `Account_*` are not kept in `base_setting`.
- Datasets `network`, `timetable`, `cells`, `content`, `settings`; each replaced whole, only when its version changed,
  signed bundle checked before swapping (bundle download **deferred**); all cities ship inside the app; updates on
  mobile data without asking.

## 11. Phone databases (target)
| File | Holds |
|---|---|
| `reference.db` (today `metro.db` asset) | category 3 |
| `user.db` (today `history.db`; to absorb medals, missions, favourites) | category 2 for the signed-in user |
| `outbox.db` | queued events (client UUID, type, payload, attempts); deleted only after the server's ack |
| `survey.db` (today `journal.db`) | admin edition only |
Not on the phone: wallet, transactions, documents, full mobile/national code, sellers, chat, leaderboards.

## 12. Status in the app (1.1.90)

> **وضعیت تاریخی نسخهٔ ۱.۱.۹۰** · توقف پس از ده شکست مربوط به [صف قدیمی](REVIEW_legacy_queue.md) بود. برای نسخهٔ ۱.۱.۱۴۸ [قرارداد v2](REVIEW_13_FIXES.md) و [تفاوت مرجع Debug و Release](../obsidian-vault/MetroMax.md) را ببینید. بررسی پیشین سرور تأیید نصب مهاجرت‌های بعدی نیست.

Done: server v2 applied and self-checked (`apply_schema_v2.py --check`, 55 checks); access model of §4
(`profile/AccessPolicy.kt`); wallet top-up merged; `base_setting` client (min version, maintenance,
`chat_online`/`shops_online`/`firebase_reports`) and section switches from the snapshot's `sections`; outbox with rides sent to `submit_rides` (each ride on its own: a bad one is
refused alone, an item failing 10 times is parked); app lock (reuses rememberDeviceAuth).
- **Server:** one guest per phone and edition (§3), idle guests removed nightly (pg_cron `remove-idle-guests`), odd rides
  kept with their doubt (§9), points exchanged on the server (`points_to_pro`). The first design's 20 functions and
  its 2 cron jobs were removed (`drop_old_objects.py`, Dec 2026); its metro-data tables stay (pipeline, admin uploads).
- **Kept in sync without the person doing anything:** every sync (start, app to the front, after a ride, every 6 h)
  fetches `app_settings_snapshot` (`base_setting` and `sections` from `all_section_isactive_subscription_account`), sends the outbox, reads `app_me` and `app_restore` (points, medals, rank, verification, name, stamps, missions), writes the name and avatar with `save_profile`, and the signed subscription, and stages newer metro data, which takes effect at the next start.
- **Phone encryption:** `journal`, `history` (= the design's `user.db`), `outbox` and `shops` databases are SQLCipher
  (`data/crypto/EncryptedDatabases.kt`, key sealed by `SecretBox`); an existing plain file is converted at first open,
  and if conversion fails the plain file stays usable. `metro.db` (reference, public) stays plain.
- **user.db:** saved trips and mission progress moved from DataStore into `history.db` v2 (`UserState.kt`), taken over
  once and the old stores emptied.
- **Signatures (Ed25519, `tools/publish/signing.py`; private key only in `signing-key.txt` + Vault):** the server signs
  the subscription end (`app_entitlement`, pgsodium), the app believes it only with a valid signature, for its own user,
  for 30 days (`online/Entitlement.kt`). Reference bundles: `publish_reference.py [--yes]` signs and uploads `metro.db`;
  the app checks signature, checksum, minimum version and layout and takes it at the next start
  (`online/ReferenceUpdates.kt`). A signed `network_rows_v1` bundle is live; phones pull it with `verified_reference`.
  Invites use `redeem_invite`; the champions board uses `competition_top`; personal inbox rows use `app_notifications`;
  in-app APK updates use `app_latest_release` when `UPDATE_MANIFEST_URL` is empty.
- **Chat on the server:** `chat_send` / `chat_messages` / `chat_report_message` (Pro + verified, gap, banned words,
  reports count only from people who may chat, 3 hide); messages older than 15 minutes are omitted from reads and
  deleted by `purge_expired_chat`; app `online/ServerChatTransport` (reads the room only while the
  chat is on screen), used only with `chat_online = 1` and the real access. Off (0) until verification exists.
- **Sellers on the server:** `seller_register` / `seller_public` / `seller_products` / `product_save` /
  `seller_review_add` (only after paying that seller, once) / `seller_decide` (administrators, audit log). The app keeps
  its local shops until verification of levels 2-3 exists; then a server repository goes behind `ShopRepository`.
- **Announcements:** table `announcement` (`title`, `body`, `audience` = all|verified|pro, `starts_at`, `ends_at`). The phone
  calls `app_announcements` on every sync and puts new rows into the in-app inbox (and one phone notice). Insert a row
  in SQL to publish; no push service is required.
Waiting for providers: real login (SMS), KYC (Shahkar, ID card), payment gateway and settlement.
