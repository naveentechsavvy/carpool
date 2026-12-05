-- Two-way matching. A passenger posts a "ride needed" (from, to, a departure window of up to
-- 3 hours, seats). Drivers see matching requests along their route and invite the passenger;
-- accepting an invite books the seat. Passengers are also alerted when a matching trip is published.

CREATE TABLE ride_requests (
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
    earliest_departure  TIMESTAMPTZ   NOT NULL,
    latest_departure    TIMESTAMPTZ   NOT NULL,
    seats               SMALLINT      NOT NULL CHECK (seats BETWEEN 1 AND 6),
    women_only          BOOLEAN       NOT NULL DEFAULT FALSE,
    note                VARCHAR(300),
    status              VARCHAR(16)   NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'MATCHED', 'CANCELLED')),
    booking_id          UUID REFERENCES bookings (id),
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_ride_requests_window CHECK (latest_departure > earliest_departure
        AND latest_departure <= earliest_departure + INTERVAL '3 hours')
);
CREATE INDEX ix_ride_requests_passenger ON ride_requests (passenger_id, created_at DESC);
CREATE INDEX ix_ride_requests_active ON ride_requests (status, latest_departure);
CREATE INDEX gx_ride_requests_origin ON ride_requests USING GIST (origin);
CREATE INDEX gx_ride_requests_destination ON ride_requests USING GIST (destination);

CREATE TABLE trip_invites (
    id              UUID PRIMARY KEY,
    trip_id         UUID         NOT NULL REFERENCES trips (id) ON DELETE CASCADE,
    ride_request_id UUID         NOT NULL REFERENCES ride_requests (id) ON DELETE CASCADE,
    driver_id       UUID         NOT NULL REFERENCES users (id),
    passenger_id    UUID         NOT NULL REFERENCES users (id),
    message         VARCHAR(300),
    status          VARCHAR(16)  NOT NULL DEFAULT 'PENDING'
                    CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'CANCELLED')),
    booking_id      UUID REFERENCES bookings (id),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    responded_at    TIMESTAMPTZ,
    -- A driver can invite a given request to a given trip once (no repeated invites after a "no").
    CONSTRAINT uq_trip_invites_pair UNIQUE (trip_id, ride_request_id)
);
CREATE INDEX ix_trip_invites_passenger ON trip_invites (passenger_id, status);
CREATE INDEX ix_trip_invites_request ON trip_invites (ride_request_id);
