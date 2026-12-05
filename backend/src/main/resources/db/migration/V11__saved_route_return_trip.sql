-- "I also travel back": a saved route and its return trip share a pair id, so the app shows them as
-- one commute and pauses or deletes them together. Matching still runs per direction.
ALTER TABLE saved_routes ADD COLUMN pair_id UUID;
CREATE INDEX ix_saved_routes_pair ON saved_routes (pair_id) WHERE pair_id IS NOT NULL;
