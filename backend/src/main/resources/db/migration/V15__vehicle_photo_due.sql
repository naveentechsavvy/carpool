-- An admin can approve a vehicle before its photo arrives, with a message asking the owner to upload it.
-- photo_due_at is the deadline: if there is still no photo by then, the vehicle goes back to PENDING.
-- Null when no photo is owed.
ALTER TABLE vehicles
    ADD COLUMN photo_due_at TIMESTAMPTZ;

CREATE INDEX ix_vehicles_photo_due ON vehicles (photo_due_at) WHERE photo_due_at IS NOT NULL;
