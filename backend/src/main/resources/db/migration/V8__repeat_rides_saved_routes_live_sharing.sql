-- 1. Repeat rides: a driver offers "Mon-Fri 8:00 AM" once; a scheduler creates each day's trip
--    a week ahead from this template. days_mask: bit 0 = Monday ... bit 6 = Sunday.
CREATE TABLE trip_series (
    id              UUID PRIMARY KEY,
    driver_id       UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    template        TEXT         NOT NULL,          -- the trip request as JSON (route, vehicle, seats, price, preferences)
    departure_minute SMALLINT    NOT NULL CHECK (departure_minute BETWEEN 0 AND 1439), -- local time, minutes after midnight
    timezone        VARCHAR(40)  NOT NULL DEFAULT 'Asia/Kolkata',
    days_mask       SMALLINT     NOT NULL CHECK (days_mask BETWEEN 1 AND 127),
    start_date      DATE         NOT NULL,
    end_date        DATE         NOT NULL,
    generated_until DATE,
    active          BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_trip_series_dates CHECK (end_date >= start_date AND end_date <= start_date + 62)
);
CREATE INDEX ix_trip_series_driver ON trip_series (driver_id);
CREATE INDEX ix_trip_series_active ON trip_series (active, generated_until);

ALTER TABLE trips ADD COLUMN series_id UUID REFERENCES trip_series (id) ON DELETE SET NULL;
-- One trip per series per departure time, even if generation runs twice.
CREATE UNIQUE INDEX uq_trips_series_departure ON trips (series_id, departure_at) WHERE series_id IS NOT NULL;

-- 2. Saved routes: a passenger's regular journey. When a matching trip is published, a seat is
--    requested automatically (auto_request) or the passenger is alerted.
CREATE TABLE saved_routes (
    id                  UUID PRIMARY KEY,
    passenger_id        UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    origin_address      VARCHAR(300)  NOT NULL,
    origin_lat          DOUBLE PRECISION NOT NULL CHECK (origin_lat BETWEEN -90 AND 90),
    origin_lng          DOUBLE PRECISION NOT NULL CHECK (origin_lng BETWEEN -180 AND 180),
    origin              geography(Point, 4326)
                        GENERATED ALWAYS AS (ST_SetSRID(ST_MakePoint(origin_lng, origin_lat), 4326)::geography) STORED,
    destination_address VARCHAR(300)  NOT NULL,
    destination_lat     DOUBLE PRECISION NOT NULL CHECK (destination_lat BETWEEN -90 AND 90),
    destination_lng     DOUBLE PRECISION NOT NULL CHECK (destination_lng BETWEEN -180 AND 180),
    destination         geography(Point, 4326)
                        GENERATED ALWAYS AS (ST_SetSRID(ST_MakePoint(destination_lng, destination_lat), 4326)::geography) STORED,
    days_mask           SMALLINT      NOT NULL CHECK (days_mask BETWEEN 1 AND 127),
    -- Local time window as minutes after midnight (09:00 = 540); plain numbers, so no time-zone shifts.
    leave_from          SMALLINT      NOT NULL CHECK (leave_from BETWEEN 0 AND 1439),
    leave_until         SMALLINT      NOT NULL CHECK (leave_until BETWEEN 0 AND 1439),
    timezone            VARCHAR(40)   NOT NULL DEFAULT 'Asia/Kolkata',
    seats               SMALLINT      NOT NULL CHECK (seats BETWEEN 1 AND 6),
    women_only          BOOLEAN       NOT NULL DEFAULT FALSE,
    auto_request        BOOLEAN       NOT NULL DEFAULT TRUE,
    active              BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_saved_routes_window CHECK (leave_until > leave_from AND leave_until - leave_from <= 180)
);
CREATE INDEX ix_saved_routes_passenger ON saved_routes (passenger_id);
CREATE INDEX gx_saved_routes_origin ON saved_routes USING GIST (origin);
CREATE INDEX gx_saved_routes_destination ON saved_routes USING GIST (destination);

-- Each (saved route, trip) pair is handled once: a declined or skipped request is never sent again.
CREATE TABLE saved_route_matches (
    saved_route_id UUID        NOT NULL REFERENCES saved_routes (id) ON DELETE CASCADE,
    trip_id        UUID        NOT NULL REFERENCES trips (id) ON DELETE CASCADE,
    outcome        VARCHAR(16) NOT NULL CHECK (outcome IN ('REQUESTED', 'ALERTED', 'SKIPPED')),
    booking_id     UUID REFERENCES bookings (id) ON DELETE SET NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (saved_route_id, trip_id)
);

-- 3. Live trip sharing: an unguessable link (only its hash is stored) that shows the car's live
--    position to family. The live position itself is kept in Valkey, not in the database.
CREATE TABLE trip_shares (
    token_hash  VARCHAR(64) PRIMARY KEY,
    trip_id     UUID        NOT NULL REFERENCES trips (id) ON DELETE CASCADE,
    created_by  UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    revoked_at  TIMESTAMPTZ
);
CREATE INDEX ix_trip_shares_trip ON trip_shares (trip_id);
