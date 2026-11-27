-- Slice subset of blueprint §3. Money = amount_minor + currency. Enums = varchar + CHECK.
CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE TABLE operator (
  id uuid PRIMARY KEY, slug text NOT NULL UNIQUE, name text NOT NULL,
  contact_status varchar(24) NOT NULL DEFAULT 'NO_VERIFIED_CHANNEL' CHECK (contact_status IN ('HAS_VERIFIED_CHANNEL','NO_VERIFIED_CHANNEL')),
  created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now());

CREATE TABLE operator_contact (
  id uuid PRIMARY KEY, operator_id uuid NOT NULL REFERENCES operator, type varchar(10) NOT NULL CHECK (type IN ('PHONE','WHATSAPP','EMAIL','WEBSITE')),
  value text NOT NULL, created_at timestamptz NOT NULL DEFAULT now(), UNIQUE (operator_id, type, value));

CREATE TABLE place (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(), slug text NOT NULL UNIQUE, name text NOT NULL,
  type varchar(12) NOT NULL CHECK (type IN ('COUNTRY','STATE','REGION','CITY','TOWN','ATTRACTION','STATION')),
  parent_id uuid REFERENCES place);

CREATE TABLE place_alias (
  place_id uuid NOT NULL REFERENCES place, normalized_alias text NOT NULL,
  language varchar(8) NOT NULL, kind varchar(12) NOT NULL, PRIMARY KEY (place_id, normalized_alias));
CREATE INDEX place_alias_trgm ON place_alias USING gin (normalized_alias gin_trgm_ops);

CREATE TABLE source (
  id uuid PRIMARY KEY, operator_id uuid NOT NULL REFERENCES operator,
  type varchar(24) NOT NULL CHECK (type IN ('GOOGLE_DRIVE_FOLDER','GOOGLE_DRIVE_FILE','MANUAL_UPLOAD')),
  locator text NOT NULL, trust_mode varchar(10) NOT NULL DEFAULT 'PROBATION' CHECK (trust_mode IN ('PROBATION','ON','OFF','TAKEDOWN')),
  probation_remaining int NOT NULL, created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (type, locator));

CREATE TABLE source_document (
  id uuid PRIMARY KEY, source_id uuid NOT NULL REFERENCES source, external_id text NOT NULL, name text NOT NULL, url text,
  first_seen_at timestamptz NOT NULL DEFAULT now(), last_seen_at timestamptz NOT NULL DEFAULT now(), UNIQUE (source_id, external_id));

CREATE TABLE source_document_version (          -- append-only
  id uuid PRIMARY KEY, document_id uuid NOT NULL REFERENCES source_document, sha256 char(64) NOT NULL,
  size_bytes bigint NOT NULL, page_count int NOT NULL, storage_path text NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(), UNIQUE (document_id, sha256));

CREATE TABLE extracted_draft (                  -- append-only
  id uuid PRIMARY KEY, document_version_id uuid NOT NULL REFERENCES source_document_version,
  raw_output jsonb NOT NULL, model_id text NOT NULL, prompt_version text NOT NULL, schema_version text NOT NULL,
  decision varchar(24) NOT NULL, decision_reasons jsonb NOT NULL, created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (document_version_id, prompt_version, schema_version));

CREATE TABLE tour_package (
  id uuid PRIMARY KEY, operator_id uuid NOT NULL REFERENCES operator, slug text NOT NULL UNIQUE, name text NOT NULL,
  duration_days int NOT NULL CHECK (duration_days BETWEEN 1 AND 90), duration_nights int,
  duration_note varchar(32) NOT NULL,
  publication_status varchar(12) NOT NULL CHECK (publication_status IN ('DRAFT','PUBLISHED','UNPUBLISHED','ARCHIVED')),
  verification_status varchar(14) NOT NULL CHECK (verification_status IN ('UNVERIFIED','NEEDS_REVIEW','VERIFIED','CONFLICTED')),
  itinerary_status varchar(12) NOT NULL CHECK (itinerary_status IN ('COMPLETE','PARTIAL','UNAVAILABLE')),
  itinerary jsonb NOT NULL, inclusions jsonb NOT NULL, exclusions jsonb NOT NULL,
  source_document_id uuid NOT NULL REFERENCES source_document,
  created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now());

CREATE TABLE package_place (
  package_id uuid NOT NULL REFERENCES tour_package, place_id uuid NOT NULL REFERENCES place,
  role varchar(24) NOT NULL, PRIMARY KEY (package_id, place_id, role));

CREATE TABLE package_variant (
  id uuid PRIMARY KEY, package_id uuid NOT NULL REFERENCES tour_package, variant_key text NOT NULL, UNIQUE (package_id, variant_key));

CREATE TABLE tour_departure (
  id uuid PRIMARY KEY, variant_id uuid NOT NULL REFERENCES package_variant, departure_date date NOT NULL,
  departure_status varchar(16) NOT NULL DEFAULT 'SCHEDULED'
    CHECK (departure_status IN ('SCHEDULED','SEATS_AVAILABLE','SOLD_OUT','CANCELLED','POSTPONED','UNKNOWN')),
  last_verified_at timestamptz NOT NULL, UNIQUE (variant_id, departure_date));

CREATE TABLE fare_option (
  id uuid PRIMARY KEY, variant_id uuid NOT NULL REFERENCES package_variant,
  passenger_type varchar(8) NOT NULL CHECK (passenger_type IN ('ADULT','CHILD','INFANT','SENIOR','OTHER')),
  age_min int, age_max int,
  occupancy varchar(8) NOT NULL CHECK (occupancy IN ('SINGLE','DOUBLE','TRIPLE','QUAD','SHARING','NO_BED','CUSTOM','UNKNOWN')),
  seat_basis text, pricing_basis varchar(12) NOT NULL CHECK (pricing_basis IN ('PER_PERSON','PER_ROOM','PER_GROUP','FIXED','CUSTOM')),
  amount_minor bigint NOT NULL CHECK (amount_minor > 0), currency char(3) NOT NULL,
  tax_status varchar(24) NOT NULL, transport_fare_status varchar(20) NOT NULL,
  comparable boolean NOT NULL, source_text text NOT NULL);

CREATE TABLE field_evidence (                   -- append-only
  id uuid PRIMARY KEY, draft_id uuid NOT NULL REFERENCES extracted_draft,
  document_version_id uuid NOT NULL REFERENCES source_document_version,
  field_path text NOT NULL, field_class varchar(10) NOT NULL CHECK (field_class IN ('CRITICAL','IMPORTANT','OPTIONAL')),
  normalized_value text, normalisation_note text, page int, quote text,
  quote_verified boolean NOT NULL, binding_verified boolean NOT NULL, computed_confidence numeric(3,2) NOT NULL,
  status varchar(10) NOT NULL CHECK (status IN ('ACCEPTED','WITHHELD')), created_at timestamptz NOT NULL DEFAULT now());
CREATE INDEX field_evidence_draft ON field_evidence (draft_id);

CREATE TABLE package_revision (                 -- append-only
  id uuid PRIMARY KEY, package_id uuid NOT NULL REFERENCES tour_package, revision_no int NOT NULL, draft_id uuid REFERENCES extracted_draft,
  snapshot jsonb NOT NULL, cause varchar(16) NOT NULL, actor text NOT NULL, created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (package_id, revision_no));

CREATE TABLE revision_evidence (                -- append-only
  revision_id uuid NOT NULL REFERENCES package_revision, evidence_id uuid NOT NULL REFERENCES field_evidence,
  PRIMARY KEY (revision_id, evidence_id));

CREATE TABLE review_item (
  id uuid PRIMARY KEY, kind varchar(32) NOT NULL, severity varchar(2) NOT NULL, package_id uuid REFERENCES tour_package,
  draft_id uuid REFERENCES extracted_draft, fingerprint text NOT NULL, detail text NOT NULL,
  status varchar(10) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','RESOLVED','DISMISSED','SUPERSEDED')),
  created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now());
CREATE UNIQUE INDEX review_item_open_fingerprint ON review_item (fingerprint) WHERE status = 'OPEN';

CREATE TABLE search_offer (                     -- one row per departure x published fare
  package_id uuid NOT NULL REFERENCES tour_package, departure_id uuid NOT NULL REFERENCES tour_departure,
  departure_date date NOT NULL, fare_id uuid REFERENCES fare_option, amount_minor bigint, currency char(3),
  comparable boolean NOT NULL, basis_code text);
CREATE INDEX search_offer_pkg ON search_offer (package_id, departure_date);

CREATE TABLE audit_log (                        -- append-only; ids are values, not FKs
  id uuid PRIMARY KEY, actor text NOT NULL, action text NOT NULL, entity_type text NOT NULL, entity_id uuid NOT NULL,
  detail jsonb, created_at timestamptz NOT NULL DEFAULT now());

CREATE FUNCTION forbid_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION '% is append-only', TG_TABLE_NAME; END $$;
CREATE TRIGGER field_evidence_immutable    BEFORE UPDATE OR DELETE ON field_evidence    FOR EACH ROW EXECUTE FUNCTION forbid_change();
CREATE TRIGGER package_revision_immutable  BEFORE UPDATE OR DELETE ON package_revision  FOR EACH ROW EXECUTE FUNCTION forbid_change();
CREATE TRIGGER revision_evidence_immutable BEFORE UPDATE OR DELETE ON revision_evidence FOR EACH ROW EXECUTE FUNCTION forbid_change();
CREATE TRIGGER audit_log_immutable         BEFORE UPDATE OR DELETE ON audit_log         FOR EACH ROW EXECUTE FUNCTION forbid_change();
CREATE TRIGGER extracted_draft_immutable   BEFORE UPDATE OR DELETE ON extracted_draft   FOR EACH ROW EXECUTE FUNCTION forbid_change();

-- Seed: only the places needed by the first brochures. normalized_alias = NFC, lower-case, single-spaced.
INSERT INTO place (slug, name, type) VALUES
 ('arunachal-pradesh','Arunachal Pradesh','STATE'), ('dooars','Dooars','REGION'), ('east-sikkim','East Sikkim','REGION'),
 ('gujarat','Gujarat','STATE'), ('kashmir','Kashmir','REGION');
INSERT INTO place_alias (place_id, normalized_alias, language, kind)
SELECT p.id, a.alias, a.lang, a.kind FROM place p JOIN (VALUES
 ('arunachal-pradesh','arunachal pradesh','en','OFFICIAL'), ('arunachal-pradesh','arunachal','en','ALTERNATE'), ('arunachal-pradesh','অরুণাচল','bn','BENGALI'),
 ('dooars','dooars','en','OFFICIAL'), ('dooars','duars','en','ALTERNATE'), ('dooars','ডুয়ার্স','bn','BENGALI'),
 ('east-sikkim','east sikkim','en','OFFICIAL'), ('east-sikkim','silk route','en','ALTERNATE'), ('east-sikkim','পূর্ব সিকিম','bn','BENGALI'),
 ('gujarat','gujarat','en','OFFICIAL'), ('gujarat','গুজরাট','bn','BENGALI'),
 ('kashmir','kashmir','en','OFFICIAL'), ('kashmir','kasmir','en','MISSPELLING'), ('kashmir','kashmeer','latn-bn','BANGLISH'), ('kashmir','কাশ্মীর','bn','BENGALI')
) AS a(slug, alias, lang, kind) ON a.slug = p.slug;
