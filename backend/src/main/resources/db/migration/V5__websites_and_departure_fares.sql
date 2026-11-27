-- Website sources, fares that belong to one departure, and operator-wide policies.
ALTER TABLE source DROP CONSTRAINT source_type_check;
ALTER TABLE source ADD CONSTRAINT source_type_check CHECK (type IN ('GOOGLE_DRIVE_FOLDER','GOOGLE_DRIVE_FILE','MANUAL_UPLOAD','WEBSITE'));
ALTER TABLE fare_option ADD COLUMN departure_id uuid REFERENCES tour_departure;

CREATE TABLE operator_policy (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(), operator_id uuid NOT NULL REFERENCES operator, policy_type varchar(24) NOT NULL,
  source_text text NOT NULL, source_url text NOT NULL, created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (operator_id, policy_type, source_text));

INSERT INTO place (slug, name, type) VALUES
 ('rajasthan','Rajasthan','STATE'), ('kerala','Kerala','STATE'), ('madhya-pradesh','Madhya Pradesh','STATE'),
 ('tamil-nadu','Tamil Nadu','STATE'), ('lakshadweep','Lakshadweep','REGION'), ('nainital','Nainital','TOWN'),
 ('dwarka','Dwarka','CITY'), ('aurangabad','Aurangabad','CITY');
INSERT INTO place_alias (place_id, normalized_alias, language, kind)
SELECT p.id, a.alias, a.lang, a.kind FROM place p JOIN (VALUES
 ('rajasthan','rajasthan','en','OFFICIAL'), ('rajasthan','রাজস্থান','bn','BENGALI'),
 ('kerala','kerala','en','OFFICIAL'), ('kerala','কেরালা','bn','BENGALI'),
 ('madhya-pradesh','madhya pradesh','en','OFFICIAL'), ('madhya-pradesh','মধ্যপ্রদেশ','bn','BENGALI'),
 ('tamil-nadu','tamil nadu','en','OFFICIAL'), ('tamil-nadu','tamilnadu','en','ALTERNATE'),
 ('lakshadweep','lakshadweep','en','OFFICIAL'), ('nainital','nainital','en','OFFICIAL'),
 ('dwarka','dwarka','en','OFFICIAL'), ('aurangabad','aurangabad','en','OFFICIAL')
) AS a(slug, alias, lang, kind) ON a.slug = p.slug;
