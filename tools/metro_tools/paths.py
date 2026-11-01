"""Well-known locations inside the repository."""

from pathlib import Path

REPO = Path(__file__).resolve().parents[2]

DATA = REPO / "data"
SEED = DATA / "seed"
OSM_RAW = DATA / "osm" / "raw"
INCOMING = DATA / "incoming"        # exported files copied from phones
PROCESSED = DATA / "processed"      # incoming files move here after import
MASTER_DB = DATA / "metro_master.db"

ANDROID_APP = REPO / "android" / "app"
# Room writes one JSON per database version here (see room { schemaDirectory } in build.gradle.kts).
ROOM_SCHEMAS = ANDROID_APP / "schemas" / "ir.metroyab.data.reference.ReferenceDatabase"
APP_ASSET_DIR = ANDROID_APP / "src" / "main" / "assets" / "database"
APP_DB = APP_ASSET_DIR / "metro.db"
APP_DB_META = APP_ASSET_DIR / "metro.meta.json"
