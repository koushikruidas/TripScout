-- D11 as amended 2026-11-28: only the place ID is stored. Ratings are never saved (Google's terms).
ALTER TABLE operator ADD COLUMN google_place_id text;
