-- What an admin needs to act on an item, e.g. the new fare behind a MATERIAL_CHANGE.
ALTER TABLE review_item ADD COLUMN payload jsonb;
