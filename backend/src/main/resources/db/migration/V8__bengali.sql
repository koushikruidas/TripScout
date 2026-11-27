-- Translation memory: one entry per source text, reused wherever that text appears. Changed text = new entry.
CREATE TABLE translation (
  locale varchar(5) NOT NULL, source_hash char(64) NOT NULL, source_text text NOT NULL, text text,
  status varchar(14) NOT NULL CHECK (status IN ('ACTIVE','FAILED_CHECK')), model_id text NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (locale, source_hash));

INSERT INTO place_alias (place_id, normalized_alias, language, kind)
SELECT p.id, a.alias, 'bn', 'BENGALI' FROM place p JOIN (VALUES
 ('agra','আগ্রা'), ('araku-valley','আরাকু উপত্যকা'), ('aurangabad','ঔরঙ্গাবাদ'), ('badrinath','বদ্রীনাথ'), ('delhi','দিল্লি'),
 ('dwarka','দ্বারকা'), ('guwahati','গুয়াহাটি'), ('haridwar','হরিদ্বার'), ('jaisalmer','জয়সলমের'), ('kanyakumari','কন্যাকুমারী'),
 ('kaziranga','কাজিরাঙা'), ('kedarnath','কেদারনাথ'), ('lakshadweep','লাক্ষাদ্বীপ'), ('mumbai','মুম্বই'), ('nainital','নৈনিতাল'),
 ('pondicherry','পন্ডিচেরি'), ('prayagraj','প্রয়াগরাজ'), ('tamil-nadu','তামিলনাড়ু'), ('visakhapatnam','বিশাখাপত্তনম')
) AS a(slug, alias) ON a.slug = p.slug;
