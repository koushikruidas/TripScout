INSERT INTO place (slug, name, type) VALUES ('kaushani','Kausani','TOWN'), ('jagdalpur','Jagdalpur','TOWN')
ON CONFLICT DO NOTHING;
INSERT INTO place_alias (place_id, normalized_alias, language, kind)
SELECT p.id, a.alias, a.lang, a.kind FROM place p JOIN (VALUES
 ('kaushani','kaushani','en','ALTERNATE'), ('kaushani','kausani','en','OFFICIAL'), ('kaushani','কৌশানী','bn','BENGALI'),
 ('jagdalpur','jagdalpur','en','OFFICIAL'), ('jagdalpur','জগদলপুর','bn','BENGALI')
) AS a(slug, alias, lang, kind) ON a.slug = p.slug
ON CONFLICT DO NOTHING;
