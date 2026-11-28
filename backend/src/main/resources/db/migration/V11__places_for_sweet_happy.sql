INSERT INTO place (slug, name, type) VALUES
 ('ooty','Ooty','TOWN'), ('coorg','Coorg','REGION'), ('daringbadi','Daringbadi','TOWN'), ('deoghar','Deoghar','TOWN'),
 ('koraput','Koraput','TOWN'), ('lonavala','Lonavala','TOWN'), ('shirdi','Shirdi','TOWN'), ('meghalaya','Meghalaya','STATE'),
 ('purulia','Purulia','REGION'), ('ranchi','Ranchi','CITY'), ('spiti-valley','Spiti Valley','REGION'), ('rajahmundry','Rajahmundry','CITY'),
 ('north-india','North India','REGION'), ('south-india','South India','REGION');
INSERT INTO place_alias (place_id, normalized_alias, language, kind)
SELECT p.id, a.alias, a.lang, a.kind FROM place p JOIN (VALUES
 ('ooty','ooty','en','OFFICIAL'), ('ooty','উটি','bn','BENGALI'), ('coorg','coorg','en','OFFICIAL'), ('coorg','কুর্গ','bn','BENGALI'),
 ('daringbadi','daringbadi','en','OFFICIAL'), ('daringbadi','দারিংবাড়ি','bn','BENGALI'), ('deoghar','deoghar','en','OFFICIAL'), ('deoghar','দেওঘর','bn','BENGALI'),
 ('koraput','koraput','en','OFFICIAL'), ('koraput','কোরাপুট','bn','BENGALI'), ('lonavala','lonavala','en','OFFICIAL'), ('lonavala','লোনাভালা','bn','BENGALI'),
 ('shirdi','shirdi','en','OFFICIAL'), ('shirdi','শিরডি','bn','BENGALI'), ('meghalaya','meghalaya','en','OFFICIAL'), ('meghalaya','মেঘালয়','bn','BENGALI'),
 ('purulia','purulia','en','OFFICIAL'), ('purulia','পুরুলিয়া','bn','BENGALI'), ('ranchi','ranchi','en','OFFICIAL'), ('ranchi','রাঁচি','bn','BENGALI'),
 ('spiti-valley','spiti','en','OFFICIAL'), ('spiti-valley','স্পিতি','bn','BENGALI'), ('rajahmundry','rajahmundry','en','OFFICIAL'), ('rajahmundry','রাজামুন্দ্রি','bn','BENGALI'),
 ('north-india','north india','en','OFFICIAL'), ('north-india','উত্তর ভারত','bn','BENGALI'), ('south-india','south india','en','OFFICIAL'), ('south-india','দক্ষিণ ভারত','bn','BENGALI'),
 ('gujarat','gujrat','en','ALTERNATE'), ('madhya-pradesh','madhyapradesh','en','ALTERNATE')
) AS a(slug, alias, lang, kind) ON a.slug = p.slug;
