-- Private operational reference tables. Snapshot/revision history stays in mm_reference.revision/part.
-- Not exposed to anon/authenticated. Public tables used by current app versions are not changed here.
CREATE SCHEMA IF NOT EXISTS mm_ops;
REVOKE ALL ON SCHEMA mm_ops FROM PUBLIC, anon, authenticated;

CREATE TABLE IF NOT EXISTS mm_ops.meta (
  key text PRIMARY KEY,
  value text NOT NULL
);
CREATE TABLE IF NOT EXISTS mm_ops.city (
  id text PRIMARY KEY,
  name_fa text NOT NULL,
  network text NOT NULL
);
CREATE TABLE IF NOT EXISTS mm_ops.line (
  id text PRIMARY KEY,
  ref text,
  name_fa text,
  name_en text,
  color text,
  network text,
  active integer
);
CREATE TABLE IF NOT EXISTS mm_ops.station (
  id integer PRIMARY KEY,
  name_fa text,
  name_en text,
  lat double precision,
  lon double precision,
  underground integer,
  map_x double precision,
  map_y double precision,
  surface integer,
  active integer
);
CREATE TABLE IF NOT EXISTS mm_ops.route (
  id text PRIMARY KEY,
  line_id text NOT NULL REFERENCES mm_ops.line(id),
  name_fa text,
  name_en text
);
CREATE TABLE IF NOT EXISTS mm_ops.route_stop (
  route_id text NOT NULL REFERENCES mm_ops.route(id),
  seq integer NOT NULL,
  station_id integer NOT NULL REFERENCES mm_ops.station(id),
  service integer,
  surface integer,
  PRIMARY KEY (route_id, seq)
);
CREATE INDEX IF NOT EXISTS mm_ops_route_stop_station ON mm_ops.route_stop(station_id);
CREATE TABLE IF NOT EXISTS mm_ops.brt_platform (
  platform_id integer PRIMARY KEY REFERENCES mm_ops.station(id),
  logical_id integer NOT NULL
);
CREATE TABLE IF NOT EXISTS mm_ops.brt_legacy (
  old_id integer PRIMARY KEY,
  old_name text,
  new_id integer,
  status text,
  candidates text
);
CREATE TABLE IF NOT EXISTS mm_ops.transfer (
  metro_id integer NOT NULL REFERENCES mm_ops.station(id),
  platform_id integer NOT NULL REFERENCES mm_ops.station(id),
  line_id text NOT NULL,
  direction text NOT NULL CHECK (direction IN ('B', 'R')),
  walk_m double precision NOT NULL,
  walk_s integer NOT NULL,
  enter integer NOT NULL,
  exit integer NOT NULL,
  valid integer NOT NULL,
  note text,
  PRIMARY KEY (metro_id, platform_id, line_id, direction)
);
CREATE TABLE IF NOT EXISTS mm_ops.cell_station (
  mcc text, mnc text, rat text, cid bigint, station_id integer REFERENCES mm_ops.station(id),
  p double precision, samples integer, line_id text, route_id text,
  PRIMARY KEY (mcc, mnc, rat, cid, station_id)
);
CREATE TABLE IF NOT EXISTS mm_ops.neighbor_station (
  mcc text, mnc text, rat text, arfcn integer, pci integer, station_id integer REFERENCES mm_ops.station(id),
  p double precision, samples integer,
  PRIMARY KEY (mcc, mnc, rat, arfcn, pci, station_id)
);
CREATE TABLE IF NOT EXISTS mm_ops.geo_track (
  line_id text, station_a integer, station_b integer, seq integer,
  lat double precision, lon double precision,
  PRIMARY KEY (line_id, station_a, station_b, seq)
);
CREATE TABLE IF NOT EXISTS mm_ops.track_bend (
  line_id text, station_a integer, station_b integer, seq integer,
  x double precision, y double precision,
  PRIMARY KEY (line_id, station_a, station_b, seq)
);
CREATE TABLE IF NOT EXISTS mm_ops.line_time (
  line_id text PRIMARY KEY REFERENCES mm_ops.line(id),
  hop_s integer, headway_day_s integer, headway_night_s integer, first_s integer, last_s integer
);
CREATE TABLE IF NOT EXISTS mm_ops.tt_pattern (
  id integer PRIMARY KEY,
  route_id text REFERENCES mm_ops.route(id),
  day_type text,
  express integer
);
CREATE TABLE IF NOT EXISTS mm_ops.tt_pattern_stop (
  pattern_id integer REFERENCES mm_ops.tt_pattern(id),
  seq integer,
  station_id integer REFERENCES mm_ops.station(id),
  offset_s integer,
  PRIMARY KEY (pattern_id, seq)
);
CREATE TABLE IF NOT EXISTS mm_ops.tt_trip (
  pattern_id integer REFERENCES mm_ops.tt_pattern(id),
  trip_no integer,
  start_s integer,
  PRIMARY KEY (pattern_id, trip_no)
);
CREATE TABLE IF NOT EXISTS mm_ops.search_alias (
  station_id integer NOT NULL,
  alias text NOT NULL,
  PRIMARY KEY (station_id, alias)
);
ALTER TABLE mm_ops.search_alias ADD COLUMN IF NOT EXISTS note text;
CREATE TABLE IF NOT EXISTS mm_ops.guide_header (
  name text PRIMARY KEY,
  payload jsonb NOT NULL
);
CREATE TABLE IF NOT EXISTS mm_ops.poi_source (
  id integer PRIMARY KEY,
  name text, category text, type text, latitude double precision, longitude double precision
);
CREATE TABLE IF NOT EXISTS mm_ops.guide_place (
  station_id integer NOT NULL,
  name text NOT NULL,
  category text,
  poi integer,
  closer_platform integer,
  lat double precision,
  lon double precision,
  payload jsonb NOT NULL,
  PRIMARY KEY (station_id, name, category)
);
CREATE TABLE IF NOT EXISTS mm_ops.facility (
  station_id integer NOT NULL,
  kind text NOT NULL,
  note text NOT NULL DEFAULT '',
  payload jsonb NOT NULL,
  PRIMARY KEY (station_id, kind, note)
);
CREATE TABLE IF NOT EXISTS mm_ops.story (
  station_id integer PRIMARY KEY,
  payload jsonb NOT NULL
);
CREATE TABLE IF NOT EXISTS mm_ops.bus_stop (
  id text PRIMARY KEY,
  payload jsonb NOT NULL
);
CREATE TABLE IF NOT EXISTS mm_ops.bus_route (
  id text PRIMARY KEY,
  payload jsonb NOT NULL
);
CREATE TABLE IF NOT EXISTS mm_ops.bus_stop_route (
  id text PRIMARY KEY,
  stop_id text NOT NULL,
  route_id text NOT NULL,
  payload jsonb NOT NULL
);
CREATE TABLE IF NOT EXISTS mm_ops.source_map (
  station_id integer PRIMARY KEY,
  payload jsonb NOT NULL
);
CREATE TABLE IF NOT EXISTS mm_ops.brt_pattern (
  route_id text PRIMARY KEY,
  payload jsonb NOT NULL
);
CREATE TABLE IF NOT EXISTS mm_ops.interchange_review (
  metro_id integer, platform_id integer, line_id text, direction text,
  payload jsonb NOT NULL,
  PRIMARY KEY (metro_id, platform_id, line_id, direction)
);
CREATE TABLE IF NOT EXISTS mm_ops.map_asset (
  name text PRIMARY KEY,
  sha256 text NOT NULL,
  payload bytea NOT NULL
);
CREATE TABLE IF NOT EXISTS mm_ops.import_log (
  source text PRIMARY KEY,
  imported_at timestamptz NOT NULL DEFAULT now(),
  row_count integer NOT NULL,
  sha256 text NOT NULL
);

CREATE TABLE IF NOT EXISTS mm_ops.sync_history (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  revision text NOT NULL,
  parent text NOT NULL,
  applied_at timestamptz NOT NULL DEFAULT now(),
  changes jsonb NOT NULL
);

DO $$
DECLARE r record;
BEGIN
  FOR r IN SELECT tablename FROM pg_tables WHERE schemaname = 'mm_ops'
  LOOP
    EXECUTE format('ALTER TABLE mm_ops.%I ENABLE ROW LEVEL SECURITY', r.tablename);
    EXECUTE format('REVOKE ALL ON mm_ops.%I FROM PUBLIC, anon, authenticated', r.tablename);
  END LOOP;
END $$;
