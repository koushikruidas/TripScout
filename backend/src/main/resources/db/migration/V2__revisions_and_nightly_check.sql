-- Brochure revisions (blueprint §7) and the nightly source check.
ALTER TABLE tour_departure ADD COLUMN source_presence varchar(28) NOT NULL DEFAULT 'CONFIRMED_IN_LATEST'
  CHECK (source_presence IN ('CONFIRMED_IN_LATEST','NOT_IN_LATEST_RETAINED','WITHDRAWN_BY_SOURCE'));
ALTER TABLE fare_option ADD COLUMN publication_state varchar(10) NOT NULL DEFAULT 'PUBLISHED'
  CHECK (publication_state IN ('PUBLISHED','WITHHELD','RETIRED'));
-- A brochure can be reverted to earlier bytes, so one version may be processed more than once.
ALTER TABLE extracted_draft DROP CONSTRAINT extracted_draft_document_version_id_prompt_version_schema_v_key;
CREATE INDEX extracted_draft_version ON extracted_draft (document_version_id);

CREATE TABLE change_set (                       -- append-only
  id uuid PRIMARY KEY, package_id uuid NOT NULL REFERENCES tour_package, draft_id uuid NOT NULL REFERENCES extracted_draft,
  coverage varchar(20) NOT NULL CHECK (coverage IN ('FULL_REPLACEMENT','SUPPLEMENTARY_UPDATE','PARTIAL_UPDATE','UNKNOWN')),
  items jsonb NOT NULL, status varchar(16) NOT NULL CHECK (status IN ('APPLIED','NOT_APPLIED')),
  created_at timestamptz NOT NULL DEFAULT now());
CREATE TRIGGER change_set_immutable BEFORE UPDATE OR DELETE ON change_set FOR EACH ROW EXECUTE FUNCTION forbid_change();

CREATE TABLE shedlock (
  name varchar(64) PRIMARY KEY, lock_until timestamp NOT NULL, locked_at timestamp NOT NULL, locked_by varchar(255) NOT NULL);
