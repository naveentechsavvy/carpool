-- Driver verification, vehicles, vehicle documents, trips and stops.
-- Coordinates are stored as plain lat/lng columns (what the API reads and writes) and the
-- PostGIS geography columns are GENERATED from them, so the two can never disagree.

CREATE TABLE driver_verifications (
    id              UUID PRIMARY KEY,
    user_id         UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    licence_number  VARCHAR(32) NOT NULL,
    licence_expiry  DATE        NOT NULL,
    document_key    VARCHAR(200) NOT NULL,
    document_type   VARCHAR(64) NOT NULL,
    status          VARCHAR(16) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    rejection_reason VARCHAR(500),
    reviewed_by     UUID REFERENCES users (id),
    reviewed_at     TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_driver_verification_user UNIQUE (user_id)
);
CREATE INDEX ix_driver_verifications_status ON driver_verifications (status);

CREATE TABLE vehicles (
    id                  UUID PRIMARY KEY,
    owner_id            UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    vehicle_type        VARCHAR(16) NOT NULL CHECK (vehicle_type IN ('HATCHBACK', 'SEDAN', 'SUV', 'MUV', 'VAN', 'OTHER')),
    make                VARCHAR(50) NOT NULL,
    model               VARCHAR(50) NOT NULL,
    color               VARCHAR(30) NOT NULL,
    manufacture_year    SMALLINT CHECK (manufacture_year BETWEEN 1980 AND 2100),
    registration_number VARCHAR(16) NOT NULL,
    seat_capacity       SMALLINT    NOT NULL CHECK (seat_capacity BETWEEN 2 AND 12),
    verification_status VARCHAR(16) NOT NULL DEFAULT 'PENDING'
                        CHECK (verification_status IN ('PENDING', 'APPROVED', 'REJECTED')),
    rejection_reason    VARCHAR(500),
    reviewed_by         UUID REFERENCES users (id),
    reviewed_at         TIMESTAMPTZ,
    active              BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_vehicles_registration UNIQUE (registration_number)
);
CREATE INDEX ix_vehicles_owner ON vehicles (owner_id);
CREATE INDEX ix_vehicles_status ON vehicles (verification_status);

CREATE TABLE vehicle_documents (
    id            UUID PRIMARY KEY,
    vehicle_id    UUID         NOT NULL REFERENCES vehicles (id) ON DELETE CASCADE,
    document_type VARCHAR(16)  NOT NULL CHECK (document_type IN ('REGISTRATION', 'INSURANCE', 'POLLUTION', 'PHOTO')),
    object_key    VARCHAR(200) NOT NULL,
    content_type  VARCHAR(64)  NOT NULL,
    size_bytes    BIGINT       NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_vehicle_documents_vehicle ON vehicle_documents (vehicle_id);

CREATE TABLE trips (
    id                  UUID PRIMARY KEY,
    driver_id           UUID          NOT NULL REFERENCES users (id),
    vehicle_id          UUID          NOT NULL REFERENCES vehicles (id),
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
    -- Route line (road route from the routing provider, or straight segments through the stops
    -- when no provider answered; see route_source). Written by the application with PostGIS.
    route               geography(LineString, 4326),
    route_source        VARCHAR(16)   CHECK (route_source IN ('OSRM', 'STRAIGHT_LINE')),
    route_distance_m    INTEGER,
    route_duration_s    INTEGER,
    departure_at        TIMESTAMPTZ   NOT NULL,
    seats_total         SMALLINT      NOT NULL CHECK (seats_total BETWEEN 1 AND 11),
    seats_available     SMALLINT      NOT NULL,
    price_per_seat      NUMERIC(10, 2) NOT NULL CHECK (price_per_seat >= 0),
    currency            VARCHAR(3)    NOT NULL DEFAULT 'INR',
    description         VARCHAR(1000),
    smoking_allowed     BOOLEAN       NOT NULL DEFAULT FALSE,
    pets_allowed        BOOLEAN       NOT NULL DEFAULT FALSE,
    music_allowed       BOOLEAN       NOT NULL DEFAULT TRUE,
    luggage_allowed     BOOLEAN       NOT NULL DEFAULT TRUE,
    women_only          BOOLEAN       NOT NULL DEFAULT FALSE,
    status              VARCHAR(16)   NOT NULL DEFAULT 'PUBLISHED'
                        CHECK (status IN ('DRAFT', 'PUBLISHED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED')),
    cancellation_reason VARCHAR(500),
    reminder_sent_at    TIMESTAMPTZ,
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version             BIGINT        NOT NULL DEFAULT 0,
    -- Last line of defence against overbooking.
    CONSTRAINT ck_trips_seats CHECK (seats_available >= 0 AND seats_available <= seats_total)
);
CREATE INDEX ix_trips_driver ON trips (driver_id, departure_at DESC);
CREATE INDEX ix_trips_status_departure ON trips (status, departure_at);
CREATE INDEX gx_trips_origin ON trips USING GIST (origin);
CREATE INDEX gx_trips_destination ON trips USING GIST (destination);
CREATE INDEX gx_trips_route ON trips USING GIST (route);

CREATE TABLE trip_stops (
    id         UUID PRIMARY KEY,
    trip_id    UUID         NOT NULL REFERENCES trips (id) ON DELETE CASCADE,
    seq        SMALLINT     NOT NULL CHECK (seq >= 1),
    address    VARCHAR(300) NOT NULL,
    lat        DOUBLE PRECISION NOT NULL CHECK (lat BETWEEN -90 AND 90),
    lng        DOUBLE PRECISION NOT NULL CHECK (lng BETWEEN -180 AND 180),
    location   geography(Point, 4326)
               GENERATED ALWAYS AS (ST_SetSRID(ST_MakePoint(lng, lat), 4326)::geography) STORED,
    CONSTRAINT uq_trip_stops_seq UNIQUE (trip_id, seq)
);
CREATE INDEX gx_trip_stops_location ON trip_stops USING GIST (location);
