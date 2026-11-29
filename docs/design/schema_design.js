/*
 * The app's own database design, one table at a time. Edit this file (or ask Claude to); the viewer
 * docs/design/schema_design.html reads it on every reload. Status: "proposed" | "agreed" | "built".
 * Column: [name, type, note]. "pk" primary key, "fk" = "table.column" reference, "nn" not null, "unique".
 */
window.SCHEMA_DESIGN = {
  updated: "2026-11-17",
  naming: "snake_case English names; Persian meaning in every note; the same names are used in Supabase and the app.",
  tables: [
    {
      name: "accounts",
      group: "حساب و کاربر",
      status: "proposed",
      purpose: "هر کاربر مترومکس یک ردیف. دادهٔ شخصی حداقلی است: هیچ شماره موبایل یا کد ملی ساده ذخیره نمی‌شود.",
      columns: [
        { name: "account_id", type: "bigint identity", pk: true, nn: true, note: "شناسهٔ حساب" },
        { name: "auth_user_id", type: "uuid", unique: true, fk: "auth.users.id", note: "حساب ورود (ناشناس یا با ایمیل) از Supabase Auth" },
        { name: "display_name", type: "text", note: "نامی که دیگران می‌بینند (اختیاری)" },
        { name: "avatar_id", type: "smallint", note: "آواتار انتخابی (1 تا 100)" },
        { name: "device_id", type: "text", note: "شناسهٔ نصب برنامه روی گوشی (تصادفی، بدون اطلاعات شخصی)" },
        { name: "invite_code", type: "text", unique: true, nn: true, note: "کد دعوت این کاربر" },
        { name: "invited_by_account_id", type: "bigint", fk: "accounts.account_id", note: "چه کسی دعوتش کرده (اختیاری)" },
        { name: "is_active", type: "boolean", nn: true, note: "حساب فعال است؛ false یعنی مسدود یا حذف‌شده" },
        { name: "created_at", type: "timestamptz", nn: true, note: "زمان ساخت حساب" },
      ],
      open_questions: [
        "آیا کاربرِ بدون ورود (ناشناس) هم حساب دارد یا فقط بعد از ورود با ایمیل/شماره؟",
        "آیا display_name یکتا باشد؟",
      ],
    },
  ],
  // Tables the app needs that are not designed yet, in the order to take them.
  next: [
    "subscriptions: اشتراک پرو (شروع، پایان، منبع پرداخت، ناشی از دعوت یا خرید)",
    "kyc_submissions: مدارک احراز هویت (وضعیت، زمان بارگذاری، تأییدکننده؛ تصویر در فضای خصوصی)",
    "devices: گوشی‌های ثبت‌کننده (جایگزین recording_phones)",
    "rank_scores: امتیاز و رتبهٔ هر حساب در هر روز",
    "shops / shop_products: فروشگاه‌ها و کالاها",
    "shop_reviews / shop_reports: نظر و گزارش فروشگاه",
    "feedback: پیشنهادات و انتقادات",
    "chat_rooms / chat_messages: گفتگو",
    "missions / mission_progress: ماموریت‌ها و پیشرفت هر حساب",
    "inbox_messages: اعلان‌های صندوق ورودی هر حساب",
    "wallet_accounts / wallet_transactions: کیف پول و تراکنش‌ها",
    "transit_cards: کارت‌های حمل‌ونقل (بسته به خدمت شاهکار)",
    "invites: دعوت‌ها و پاداش آن‌ها",
    "quiz_questions / quiz_answers: پرسش‌های مسابقه و پاسخ‌ها",
  ],
};
