-- "Kailash" alone names places in India too (Adi Kailash, Kinnaur Kailash); only Mansarovar means abroad.
DELETE FROM place_alias WHERE normalized_alias = 'kailash' AND place_id = (SELECT id FROM place WHERE slug = 'tibet');
