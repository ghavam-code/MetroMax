"""Apply just the active-account route RPC. Default is a rolled-back rehearsal on the existing schema."""
import sys
import uuid
from pathlib import Path

from online_db import connect


def require(condition, label):
    if not condition:
        raise RuntimeError(label)
    print("OK", label)


def main():
    schema = Path(__file__).with_name("schema_v2.sql").read_text(encoding="utf-8")
    start = schema.index("create or replace function public.verified_reference(")
    sql = schema[start:schema.index("end $$;", start) + len("end $$;")]
    with connect() as db, db.cursor() as cur:
        def scalar(query, args=()):
            cur.execute(query, args)
            return cur.fetchone()[0]

        cur.execute("set local lock_timeout='3s'")
        cur.execute("set local statement_timeout='15s'")
        proc = "public.verified_reference(text,bigint,integer)"
        old = scalar("select prosrc from pg_proc where oid = %s::regprocedure", (proc,))
        expected = sql.split("as $$")[1].split("$$;")[0]
        prior = expected.replace("    -- app_caller authenticates active guests as well as verified accounts.\n", "").replace(
            "caller.status is distinct from", "caller.kyc_level < 1 or caller.status <>")
        require(old.strip() in (prior.strip(), expected.strip()), "known RPC definition")
        if old.strip() != expected.strip():
            cur.execute(sql)
        cur.execute("savepoint route_test")
        try:
            cur.execute("set local role anon")
            guest = scalar("select public.app_register(%s,138,'ir.metromax')", ("test-" + uuid.uuid4().hex,))
            token = guest["token"]
            require(scalar("select public.app_me(%s)->>'kyc_level'", (token,)) == "0", "guest account")
            rpc = "select public.verified_reference(%s,%s,%s)"
            result = scalar(rpc, (token, 0, 138))
            require(result and result["dataset"] == "network_rows_v1" and result["data"], "guest download")
            require(scalar(rpc, (token, result["version"], 139)) is None, "no duplicate download")
            require(scalar(rpc, (token, 0, -1)) is None, "version gate")
            require(not scalar("select has_table_privilege(current_user,'public.reference_bundle','SELECT')"),
                    "no direct bundle access")
            require(not scalar("select has_function_privilege(current_user,'public.reference_bundle_newer(text,bigint,integer)','EXECUTE')"),
                    "no underlying RPC access")
            cur.execute("reset role")
            cur.execute("update public.app_user set kyc_level=1 where user_id=%s", (guest["user_id"],))
            cur.execute("set local role anon")
            require(scalar(rpc, (token, 0, 139)) == result, "verified account")
            cur.execute("savepoint bad_token")
            try:
                scalar(rpc, (uuid.uuid4().hex, 0, 139))
            except Exception as error:
                cur.execute("rollback to savepoint bad_token")
                require("session_ended" in str(error), "invalid session rejected")
            else:
                raise RuntimeError("invalid session accepted")
        finally:
            cur.execute("rollback to savepoint route_test")
        require(not scalar("select exists(select 1 from public.app_user where user_id=%s)", (guest["user_id"],)),
                "test registration rolled back")
        if sys.argv[1:] == ["--yes"]:
            db.commit()
            print("RPC committed")
        else:
            db.rollback()
            print("Rehearsal rolled back")


if __name__ == "__main__":
    main()
