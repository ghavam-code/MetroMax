# معماری

`mm_ops` جداول عملیاتی خصوصی است: شهر، خط، ایستگاه، مسیر، توقف، سکوی BRT، انتقال، جدول حرکت، تشخیص، راهنما، امکان، داستان، POI خام، اتوبوس عادی برای نگهداری آینده، و فایل نقشه به صورت bytea.

`mm_reference.revision` و `part` تاریخچه، صحت و ساخت بسته آفلاین را نگه می‌دارند.

نقش‌های `anon` و `authenticated` به این دو schema دسترسی USAGE ندارند.

ابزارها: `tools/publish/mm_ops.sql`، `import_ops.py`، `backup_mm_reference.py`، `restore_mm_reference.py`.
