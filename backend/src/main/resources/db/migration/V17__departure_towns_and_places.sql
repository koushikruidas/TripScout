-- A departure town in a tour's name is not a destination of it.
DELETE FROM package_place pp USING tour_package p, place pl
WHERE pp.package_id = p.id AND pp.place_id = pl.id AND pp.role = 'COVERED_DESTINATION'
  AND p.name ~* '\((from [^)]*|[^)]* to [^)]*)\)'
  AND NOT EXISTS (SELECT 1 FROM place_alias a WHERE a.place_id = pl.id
                  AND position(a.normalized_alias IN lower(regexp_replace(p.name, '\((from [^)]*|[^)]* to [^)]*)\)', ' ', 'gi'))) > 0)
  AND NOT EXISTS (SELECT 1 FROM package_place c JOIN place cp ON cp.id = c.place_id
                  WHERE c.package_id = p.id AND cp.parent_id = pl.id);
INSERT INTO place (slug, name, type) VALUES ('odisha','Odisha','STATE'), ('ujjain','Ujjain','CITY'), ('bhadrachalam','Bhadrachalam','TOWN'),
 ('rishikesh','Rishikesh','TOWN') ON CONFLICT DO NOTHING;
INSERT INTO place_alias (place_id, normalized_alias, language, kind)
SELECT p.id, a.alias, a.lang, a.kind FROM place p JOIN (VALUES
 ('odisha','odisha','en','OFFICIAL'), ('odisha','ওড়িশা','bn','BENGALI'), ('ujjain','ujjain','en','OFFICIAL'), ('ujjain','উজ্জয়িনী','bn','BENGALI'),
 ('bhadrachalam','bhadrachalam','en','OFFICIAL'), ('bhadrachalam','ভদ্রাচলম','bn','BENGALI'),
 ('rishikesh','rishikesh','en','OFFICIAL'), ('rishikesh','হৃষিকেশ','bn','BENGALI'),
 ('dwarka','dwaraka','en','ALTERNATE'), ('guwahati','kamakhya','en','ALTERNATE')
) AS a(slug, alias, lang, kind) ON a.slug = p.slug
ON CONFLICT DO NOTHING;
