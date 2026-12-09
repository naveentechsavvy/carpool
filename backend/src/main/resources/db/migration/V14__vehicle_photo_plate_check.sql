-- Vehicle photo with number plate: the app reads the plate on the phone (ML Kit) and sends what it read.
-- The server compares it with the vehicle's registration number and stores the result for the admin.
--   plate_read  : plate text the app read from the photo (null when the app could not check, e.g. in a browser)
--   plate_check : MATCHED | MISMATCH | NOT_CHECKED (only set for PHOTO documents)
ALTER TABLE vehicle_documents
    ADD COLUMN plate_read  VARCHAR(32),
    ADD COLUMN plate_check VARCHAR(12) CHECK (plate_check IN ('MATCHED', 'MISMATCH', 'NOT_CHECKED'));

-- How the vehicle is powered: ELECTRIC or FUEL (petrol, diesel, CNG). Existing vehicles count as FUEL.
-- Two-wheeler vs four-wheeler is already given by vehicle_type (BIKE = two-wheeler).
ALTER TABLE vehicles
    ADD COLUMN power_type VARCHAR(10) NOT NULL DEFAULT 'FUEL' CHECK (power_type IN ('ELECTRIC', 'FUEL'));
