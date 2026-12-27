-- Private reference revisions, independent of the public, signed mobile release.
CREATE SCHEMA IF NOT EXISTS mm_reference;
REVOKE ALL ON SCHEMA mm_reference FROM PUBLIC, anon, authenticated;
CREATE TABLE IF NOT EXISTS mm_reference.revision (
  digest text PRIMARY KEY CHECK (digest ~ '^[0-9a-f]{64}$'),
  data_version bigint NOT NULL CHECK (data_version > 0),
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS mm_reference.part (
  revision text NOT NULL REFERENCES mm_reference.revision(digest),
  name text NOT NULL,
  sha256 text NOT NULL CHECK (sha256 ~ '^[0-9a-f]{64}$'),
  payload bytea NOT NULL CHECK (sha256 = encode(sha256(payload),'hex')),
  PRIMARY KEY (revision, name)
);
ALTER TABLE mm_reference.revision ENABLE ROW LEVEL SECURITY;
ALTER TABLE mm_reference.part ENABLE ROW LEVEL SECURITY;
-- The owner can inspect rows in SQL without exporting the source files to a client.
CREATE OR REPLACE VIEW mm_reference.records AS
SELECT revision,name,ordinality AS row_number,item
FROM mm_reference.part
CROSS JOIN LATERAL jsonb_array_elements(
  CASE WHEN name LIKE 'source/%' THEN convert_from(payload,'UTF8')::jsonb ELSE '[]'::jsonb END
) WITH ORDINALITY AS r(item,ordinality);
REVOKE ALL ON ALL TABLES IN SCHEMA mm_reference FROM PUBLIC, anon, authenticated;

-- Network rows exposed to the owner as named JSON fields for SQL audits.
CREATE OR REPLACE VIEW mm_reference.network_records AS
SELECT revision,name,ordinality AS row_number,
       (SELECT jsonb_object_agg(col, r.item->(idx::integer-1))
        FROM jsonb_array_elements_text(doc->'columns') WITH ORDINALITY AS f(col,idx)) AS fields
FROM mm_reference.part
CROSS JOIN LATERAL (
    SELECT CASE WHEN name LIKE 'network/%' THEN convert_from(payload,'UTF8')::jsonb END AS doc
) AS t
CROSS JOIN LATERAL jsonb_array_elements(doc->'rows') WITH ORDINALITY AS r(item,ordinality);
REVOKE ALL ON mm_reference.network_records FROM PUBLIC, anon, authenticated;
