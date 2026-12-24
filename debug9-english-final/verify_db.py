import sqlite3
from pathlib import Path

root = Path(__file__).resolve().parents[2]
app = sqlite3.connect(root / "android/app/src/main/assets/database/metro.db")
print("stations", app.execute("select count(*) from station").fetchone()[0])
print("tt_pattern", app.execute("select count(*) from tt_pattern").fetchone()[0])
print("columns", [r[1] for r in app.execute("pragma table_info(tt_pattern)")])
for row in app.execute(
    "select id, name_fa, name_en from station where id in (5,15,5149,5150,5202,5239,5240,1002,1025,2013)"
):
    print(row)
app.close()

master = sqlite3.connect(root / "data/metro_master.db")
cols = [r[1] for r in master.execute("pragma table_info(tt_pattern)")]
print("master cols", cols)
print("master patterns", master.execute("select count(*) from tt_pattern").fetchone()[0])
if "source" in cols:
    print(
        "official",
        master.execute(
            "select count(*) from tt_pattern where ifnull(source,'') not like 'estimate:%'"
        ).fetchone()[0],
    )
master.close()
