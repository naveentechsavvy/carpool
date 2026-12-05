-- Bookings, payments, reviews.

CREATE TABLE bookings (
    id                  UUID PRIMARY KEY,
    trip_id             UUID          NOT NULL REFERENCES trips (id),
    passenger_id        UUID          NOT NULL REFERENCES users (id),
    seats               SMALLINT      NOT NULL CHECK (seats BETWEEN 1 AND 11),
    pickup_address      VARCHAR(300)  NOT NULL,
    pickup_lat          DOUBLE PRECISION NOT NULL CHECK (pickup_lat BETWEEN -90 AND 90),
    pickup_lng          DOUBLE PRECISION NOT NULL CHECK (pickup_lng BETWEEN -180 AND 180),
    dropoff_address     VARCHAR(300)  NOT NULL,
    dropoff_lat         DOUBLE PRECISION NOT NULL CHECK (dropoff_lat BETWEEN -90 AND 90),
    dropoff_lng         DOUBLE PRECISION NOT NULL CHECK (dropoff_lng BETWEEN -180 AND 180),
    price_per_seat      NUMERIC(10, 2) NOT NULL CHECK (price_per_seat >= 0),
    total_amount        NUMERIC(10, 2) NOT NULL CHECK (total_amount >= 0),
    message             VARCHAR(500),
    status              VARCHAR(16)   NOT NULL DEFAULT 'PENDING'
                        CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED', 'CANCELLED', 'COMPLETED')),
    cancelled_by        UUID REFERENCES users (id),
    cancellation_reason VARCHAR(500),
    decided_at          TIMESTAMPTZ,
    cancelled_at        TIMESTAMPTZ,
    completed_at        TIMESTAMPTZ,
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version             BIGINT        NOT NULL DEFAULT 0
);
-- One active request per passenger per trip (prevents duplicate booking requests).
CREATE UNIQUE INDEX uq_bookings_active_per_trip
    ON bookings (trip_id, passenger_id) WHERE status IN ('PENDING', 'ACCEPTED');
CREATE INDEX ix_bookings_trip_status ON bookings (trip_id, status);
CREATE INDEX ix_bookings_passenger ON bookings (passenger_id, created_at DESC);

CREATE TABLE payments (
    id                  UUID PRIMARY KEY,
    booking_id          UUID          NOT NULL REFERENCES bookings (id),
    payer_id            UUID          NOT NULL REFERENCES users (id),
    amount              NUMERIC(10, 2) NOT NULL CHECK (amount > 0),
    currency            VARCHAR(3)    NOT NULL DEFAULT 'INR',
    provider            VARCHAR(16)   NOT NULL DEFAULT 'RAZORPAY',
    provider_order_id   VARCHAR(64)   NOT NULL,
    provider_payment_id VARCHAR(64),
    status              VARCHAR(16)   NOT NULL DEFAULT 'CREATED'
                        CHECK (status IN ('CREATED', 'PAID', 'FAILED', 'REFUND_PENDING', 'REFUNDED')),
    failure_reason      VARCHAR(500),
    refund_id           VARCHAR(64),
    refund_amount       NUMERIC(10, 2),
    refunded_at         TIMESTAMPTZ,
    paid_at             TIMESTAMPTZ,
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version             BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT uq_payments_order UNIQUE (provider_order_id),
    CONSTRAINT uq_payments_payment UNIQUE (provider_payment_id)
);
-- At most one successful (or being-refunded) payment per booking.
CREATE UNIQUE INDEX uq_payments_paid_per_booking
    ON payments (booking_id) WHERE status IN ('PAID', 'REFUND_PENDING', 'REFUNDED');
CREATE INDEX ix_payments_booking ON payments (booking_id);
CREATE INDEX ix_payments_payer ON payments (payer_id, created_at DESC);

CREATE TABLE reviews (
    id          UUID PRIMARY KEY,
    booking_id  UUID        NOT NULL REFERENCES bookings (id),
    trip_id     UUID        NOT NULL REFERENCES trips (id),
    reviewer_id UUID        NOT NULL REFERENCES users (id),
    reviewee_id UUID        NOT NULL REFERENCES users (id),
    rating      SMALLINT    NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment     VARCHAR(1000),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_reviews_once UNIQUE (booking_id, reviewer_id),
    CONSTRAINT ck_reviews_not_self CHECK (reviewer_id <> reviewee_id)
);
CREATE INDEX ix_reviews_reviewee ON reviews (reviewee_id, created_at DESC);
