INSERT INTO place (slug, name, type) VALUES
 ('agra','Agra','CITY'), ('delhi','Delhi','CITY'), ('haridwar','Haridwar','CITY'), ('shimla','Shimla','TOWN'), ('manali','Manali','TOWN'),
 ('mumbai','Mumbai','CITY'), ('kedarnath','Kedarnath','ATTRACTION'), ('badrinath','Badrinath','TOWN'), ('ladakh','Ladakh','REGION'),
 ('jaisalmer','Jaisalmer','CITY'), ('araku-valley','Araku Valley','ATTRACTION'), ('pondicherry','Pondicherry','CITY'),
 ('kanyakumari','Kanyakumari','TOWN');
INSERT INTO place_alias (place_id, normalized_alias, language, kind)
SELECT p.id, a.alias, a.lang, a.kind FROM place p JOIN (VALUES
 ('agra','agra','en','OFFICIAL'), ('delhi','delhi','en','OFFICIAL'), ('haridwar','haridwar','en','OFFICIAL'),
 ('shimla','shimla','en','OFFICIAL'), ('shimla','শিমলা','bn','BENGALI'), ('manali','manali','en','OFFICIAL'), ('manali','মানালি','bn','BENGALI'),
 ('mumbai','mumbai','en','OFFICIAL'), ('kedarnath','kedarnath','en','OFFICIAL'), ('kedarnath','kedar','en','ALTERNATE'),
 ('badrinath','badrinath','en','OFFICIAL'), ('badrinath','badri','en','ALTERNATE'), ('ladakh','ladakh','en','OFFICIAL'),
 ('ladakh','leh','en','ALTERNATE'), ('ladakh','লাদাখ','bn','BENGALI'), ('jaisalmer','jaisalmer','en','OFFICIAL'),
 ('araku-valley','araku','en','OFFICIAL'), ('pondicherry','pondicherry','en','OFFICIAL'), ('kanyakumari','kanyakumari','en','OFFICIAL')
) AS a(slug, alias, lang, kind) ON a.slug = p.slug;
