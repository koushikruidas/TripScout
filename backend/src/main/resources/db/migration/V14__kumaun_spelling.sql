INSERT INTO place_alias (place_id, normalized_alias, language, kind)
SELECT id, 'kumaun', 'en', 'ALTERNATE' FROM place WHERE slug = 'kumaon' ON CONFLICT DO NOTHING;
