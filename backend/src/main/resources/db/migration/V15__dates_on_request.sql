-- Tours whose operator prints no date at all (product owner, 2026-11-28). Not for tours whose dates have passed.
ALTER TABLE tour_package ADD COLUMN schedule varchar(12) NOT NULL DEFAULT 'FIXED' CHECK (schedule IN ('FIXED','ON_REQUEST'));
INSERT INTO place (slug, name, type) VALUES ('nagaland','Nagaland','STATE'), ('sundarbans','Sundarbans','REGION'), ('garhwal','Garhwal','REGION');
INSERT INTO place_alias (place_id, normalized_alias, language, kind)
SELECT p.id, a.alias, a.lang, a.kind FROM place p JOIN (VALUES
 ('nagaland','nagaland','en','OFFICIAL'), ('nagaland','নাগাল্যান্ড','bn','BENGALI'), ('sundarbans','sundarban','en','OFFICIAL'),
 ('sundarbans','সুন্দরবন','bn','BENGALI'), ('garhwal','garhwal','en','OFFICIAL'), ('garhwal','গাড়োয়াল','bn','BENGALI')
) AS a(slug, alias, lang, kind) ON a.slug = p.slug
ON CONFLICT DO NOTHING;
