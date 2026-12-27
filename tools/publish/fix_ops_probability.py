"""Keep detection probabilities as the original catalog text so snapshots stay exact."""
from online_db import connect


def main() -> None:
    with connect() as conn, conn.cursor() as cur:
        cur.execute("alter table mm_ops.cell_station alter column p type text using p::text")
        cur.execute("alter table mm_ops.neighbor_station alter column p type text using p::text")
        conn.commit()
    print("probability columns stored as text")


if __name__ == "__main__":
    main()
