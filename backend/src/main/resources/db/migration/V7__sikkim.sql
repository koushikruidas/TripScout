-- East Sikkim is part of Sikkim: tours there must be findable under both.
INSERT INTO place (slug, name, type) VALUES ('sikkim','Sikkim','STATE');
INSERT INTO place_alias (place_id, normalized_alias, language, kind)
SELECT p.id, a.alias, a.lang, a.kind FROM place p JOIN (VALUES
 ('sikkim','sikkim','en','OFFICIAL'), ('sikkim','সিকিম','bn','BENGALI')) AS a(slug, alias, lang, kind) ON a.slug = p.slug;
UPDATE place SET parent_id = (SELECT id FROM place WHERE slug = 'sikkim') WHERE slug = 'east-sikkim';
INSERT INTO package_place (package_id, place_id, role)
SELECT DISTINCT pp.package_id, c.parent_id, 'COVERED_DESTINATION' FROM package_place pp JOIN place c ON c.id = pp.place_id
WHERE c.parent_id IS NOT NULL
ON CONFLICT DO NOTHING;
