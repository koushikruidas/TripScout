INSERT INTO place (slug, name, type) VALUES
 ('darjeeling','Darjeeling','TOWN'), ('andhra-pradesh','Andhra Pradesh','STATE'), ('west-bengal','West Bengal','STATE'),
 ('kumaon','Kumaon','REGION'), ('kinnaur','Kinnaur','REGION'), ('assam','Assam','STATE'), ('northeast-india','Northeast India','REGION');
INSERT INTO place_alias (place_id, normalized_alias, language, kind)
SELECT p.id, a.alias, a.lang, a.kind FROM place p JOIN (VALUES
 ('darjeeling','darjeeling','en','OFFICIAL'), ('darjeeling','দার্জিলিং','bn','BENGALI'),
 ('andhra-pradesh','andhra pradesh','en','OFFICIAL'), ('andhra-pradesh','অন্ধ্রপ্রদেশ','bn','BENGALI'),
 ('west-bengal','west bengal','en','OFFICIAL'), ('west-bengal','পশ্চিমবঙ্গ','bn','BENGALI'),
 ('kumaon','kumaon','en','OFFICIAL'), ('kumaon','kumayun','en','ALTERNATE'), ('kumaon','কুমায়ুন','bn','BENGALI'),
 ('kinnaur','kinnaur','en','OFFICIAL'), ('kinnaur','kinnar','en','ALTERNATE'), ('kinnaur','কিন্নর','bn','BENGALI'),
 ('assam','assam','en','OFFICIAL'), ('assam','আসাম','bn','BENGALI'),
 ('northeast-india','northeast','en','OFFICIAL'), ('northeast-india','north east','en','ALTERNATE'), ('northeast-india','উত্তর পূর্ব ভারত','bn','BENGALI')
) AS a(slug, alias, lang, kind) ON a.slug = p.slug
ON CONFLICT DO NOTHING;
