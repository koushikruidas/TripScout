INSERT INTO place (slug, name, type) VALUES
 ('maharashtra','Maharashtra','STATE'), ('goa','Goa','STATE'), ('himachal-pradesh','Himachal Pradesh','STATE'),
 ('andaman','Andaman','REGION'), ('karnataka','Karnataka','STATE'), ('hyderabad','Hyderabad','CITY'),
 ('visakhapatnam','Visakhapatnam','CITY'), ('guwahati','Guwahati','CITY'), ('shillong','Shillong','CITY'),
 ('kaziranga','Kaziranga','ATTRACTION'), ('varanasi','Varanasi','CITY'), ('ayodhya','Ayodhya','CITY'),
 ('prayagraj','Prayagraj','CITY'), ('amarnath','Amarnath','ATTRACTION'), ('vaishno-devi','Vaishno Devi','ATTRACTION');
INSERT INTO place_alias (place_id, normalized_alias, language, kind)
SELECT p.id, a.alias, a.lang, a.kind FROM place p JOIN (VALUES
 ('maharashtra','maharashtra','en','OFFICIAL'), ('maharashtra','মহারাষ্ট্র','bn','BENGALI'),
 ('goa','goa','en','OFFICIAL'), ('goa','গোয়া','bn','BENGALI'),
 ('himachal-pradesh','himachal pradesh','en','OFFICIAL'), ('himachal-pradesh','himachal','en','ALTERNATE'), ('himachal-pradesh','হিমাচল','bn','BENGALI'),
 ('andaman','andaman','en','OFFICIAL'), ('andaman','আন্দামান','bn','BENGALI'),
 ('karnataka','karnataka','en','OFFICIAL'), ('karnataka','কর্ণাটক','bn','BENGALI'),
 ('hyderabad','hyderabad','en','OFFICIAL'), ('hyderabad','হায়দ্রাবাদ','bn','BENGALI'),
 ('visakhapatnam','visakhapatnam','en','OFFICIAL'), ('visakhapatnam','vizag','en','ALTERNATE'),
 ('guwahati','guwahati','en','OFFICIAL'), ('shillong','shillong','en','OFFICIAL'), ('shillong','শিলং','bn','BENGALI'),
 ('kaziranga','kaziranga','en','OFFICIAL'),
 ('varanasi','varanasi','en','OFFICIAL'), ('varanasi','benaras','en','ALTERNATE'), ('varanasi','বারাণসী','bn','BENGALI'),
 ('ayodhya','ayodhya','en','OFFICIAL'), ('ayodhya','অযোধ্যা','bn','BENGALI'),
 ('prayagraj','prayagraj','en','OFFICIAL'), ('prayagraj','allahabad','en','ALTERNATE'),
 ('amarnath','amarnath','en','OFFICIAL'), ('amarnath','অমরনাথ','bn','BENGALI'),
 ('vaishno-devi','vaishnodevi','en','OFFICIAL'), ('vaishno-devi','vaishno devi','en','ALTERNATE'), ('vaishno-devi','বৈষ্ণোদেবী','bn','BENGALI')
) AS a(slug, alias, lang, kind) ON a.slug = p.slug;

-- Already-ingested tours: record every other place named in their title.
INSERT INTO package_place (package_id, place_id, role)
SELECT DISTINCT t.id, a.place_id, 'COVERED_DESTINATION' FROM tour_package t
JOIN place_alias a ON position(a.normalized_alias IN lower(t.name)) > 0
WHERE NOT EXISTS (SELECT 1 FROM package_place x WHERE x.package_id = t.id AND x.place_id = a.place_id);
