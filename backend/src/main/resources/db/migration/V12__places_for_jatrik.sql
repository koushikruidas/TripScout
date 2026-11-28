INSERT INTO place_alias (place_id, normalized_alias, language, kind)
SELECT id, 'maharastra', 'en', 'ALTERNATE' FROM place WHERE slug = 'maharashtra';
