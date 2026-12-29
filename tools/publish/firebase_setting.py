"""Read-only by default. Explicit creation only for the reporting switch. Never print connection errors or unrelated rows."""
from online_db import connect

LABEL = "ارسال گزارش خرابی و عملکرد به Firebase (۰ یا ۱)"


def inspect(create=False):
    with connect() as db, db.cursor() as cur:
        if not create:
            cur.execute("SET TRANSACTION READ ONLY")
        else:
            cur.execute("SET LOCAL lock_timeout = '2s'")
            cur.execute("LOCK TABLE public.base_setting IN SHARE ROW EXCLUSIVE MODE")
        cur.execute("SET LOCAL statement_timeout = '8s'")
        cur.execute("""select column_name, data_type from information_schema.columns
                       where table_schema='public' and table_name='base_setting' order by ordinal_position""")
        print("columns", cur.fetchall())
        cur.execute("select setting_id,int_value,text_value is null from public.base_setting where name='firebase_reports'")
        rows = cur.fetchall()
        print("id/value/text_null", rows)
        cur.execute("select exists(select from public.base_setting where setting_id=24)")
        used = cur.fetchone()[0]
        print("slot24_used", used)
        if create:
            if not rows and not used:
                cur.execute("""insert into public.base_setting(setting_id,name,description,int_value,text_value)
                               values(24,'firebase_reports',%s,1,null)""",
                            (LABEL,))
            elif rows != [(24, 1, True)]:
                raise ValueError("unexpected state")
            cur.execute("select setting_id,int_value,text_value is null from public.base_setting where name='firebase_reports'")
            if cur.fetchall() != [(24, 1, True)]:
                raise ValueError("verification failed")
        cur.execute("select description=%s from public.base_setting where name='firebase_reports'", (LABEL,))
        print("label_matches", cur.fetchall() == [(True,)])
        cur.execute("""select item->>'int_value' from jsonb_array_elements(
                       public.app_settings_snapshot()::jsonb->'settings') item
                       where item->>'name'='firebase_reports'""")
        values = cur.fetchall()
        if create and values != [('1',)]:
            raise ValueError("snapshot mismatch")
        print("snapshot_matches", values == [('1',)])


if __name__ == "__main__":
    try:
        import argparse
        parser = argparse.ArgumentParser()
        parser.add_argument("--create-24", action="store_true")
        inspect(parser.parse_args().create_24)
    except (Exception, SystemExit) as exc:
        raise SystemExit("Preflight failed: " + type(exc).__name__) from None
