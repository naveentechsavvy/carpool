-- Bike pooling: a rider shares the one back seat of a bike or scooter.

-- 1. Vehicles can be bikes (seat_capacity 2 = rider + 1 passenger).
DO $$
DECLARE c text;
BEGIN
    SELECT conname INTO c FROM pg_constraint
     WHERE conrelid = 'vehicles'::regclass AND contype = 'c' AND pg_get_constraintdef(oid) LIKE '%vehicle_type%';
    IF c IS NOT NULL THEN
        EXECUTE format('ALTER TABLE vehicles DROP CONSTRAINT %I', c);
    END IF;
END $$;
ALTER TABLE vehicles ADD CONSTRAINT ck_vehicles_type
    CHECK (vehicle_type IN ('HATCHBACK', 'SEDAN', 'SUV', 'MUV', 'VAN', 'OTHER', 'BIKE'));
ALTER TABLE vehicles ADD CONSTRAINT ck_vehicles_bike_seats CHECK (vehicle_type <> 'BIKE' OR seat_capacity = 2);

-- 2. The licence must cover two-wheelers for bike rides. Approved separately by an admin, so a driver who
--    already drives a car keeps that approval while the bike part is reviewed.
ALTER TABLE driver_verifications
    ADD COLUMN covers_car  BOOLEAN     NOT NULL DEFAULT TRUE,
    ADD COLUMN bike_status VARCHAR(16) NOT NULL DEFAULT 'NONE'
        CHECK (bike_status IN ('NONE', 'PENDING', 'APPROVED', 'REJECTED')),
    ADD COLUMN bike_rejection_reason VARCHAR(500);

-- 3. Trips remember the kind of vehicle (for search filters) and whether a spare helmet is carried.
ALTER TABLE trips
    ADD COLUMN vehicle_kind VARCHAR(8) NOT NULL DEFAULT 'CAR' CHECK (vehicle_kind IN ('CAR', 'BIKE')),
    ADD COLUMN spare_helmet BOOLEAN    NOT NULL DEFAULT FALSE;
UPDATE trips t SET vehicle_kind = 'BIKE' FROM vehicles v WHERE v.id = t.vehicle_id AND v.vehicle_type = 'BIKE';
CREATE INDEX ix_trips_kind ON trips (vehicle_kind, departure_at) WHERE status = 'PUBLISHED';

-- 4. Pickup safety on bike rides: the passenger shows a 4-digit code that the rider enters to start, and
--    can confirm the number plate matches.
ALTER TABLE bookings
    ADD COLUMN pickup_code        VARCHAR(4),
    ADD COLUMN plate_confirmed_at TIMESTAMPTZ;

-- 5. Saved routes can prefer a kind of vehicle.
ALTER TABLE saved_routes
    ADD COLUMN vehicle_pref VARCHAR(8) NOT NULL DEFAULT 'ANY' CHECK (vehicle_pref IN ('ANY', 'CAR', 'BIKE'));

-- 6. Admin settings: cheaper bike plan, longest bike trip, price cap (keeps it cost-sharing, not a bike taxi).
INSERT INTO platform_settings (key, value) VALUES
    ('driver.bike_price_monthly', '49'),
    ('driver.bike_price_yearly', '499'),
    ('driver.bike_max_km', '60'),
    ('driver.bike_max_price_per_km', '3');
