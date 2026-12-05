-- Offers: promo codes the team creates in the admin portal. A passenger applies one to an accepted
-- booking before paying and pays less. The platform covers the discount: the driver's earnings are
-- worked out on the full fare (payments.amount + payments.discount_amount).

CREATE TABLE promo_codes (
    id              UUID PRIMARY KEY,
    code            VARCHAR(20)   NOT NULL UNIQUE CHECK (code ~ '^[A-Z0-9]{3,20}$'),
    title           VARCHAR(80)   NOT NULL,
    description     VARCHAR(300),
    discount_type   VARCHAR(8)    NOT NULL CHECK (discount_type IN ('PERCENT', 'FLAT')),
    discount_value  NUMERIC(10, 2) NOT NULL CHECK (discount_value > 0),
    -- PERCENT codes: the most a single booking can save (null = no cap).
    max_discount    NUMERIC(10, 2) CHECK (max_discount IS NULL OR max_discount > 0),
    min_fare        NUMERIC(10, 2) NOT NULL DEFAULT 0 CHECK (min_fare >= 0),
    -- Only for people who have never completed or paid for a ride as a passenger.
    first_ride_only BOOLEAN       NOT NULL DEFAULT false,
    -- ANY, CAR or BIKE: which rides the code works on.
    vehicle_kind    VARCHAR(8)    NOT NULL DEFAULT 'ANY' CHECK (vehicle_kind IN ('ANY', 'CAR', 'BIKE')),
    -- Listed on the Offers screen; when false the code works only for people who know it.
    show_in_app     BOOLEAN       NOT NULL DEFAULT true,
    starts_at       TIMESTAMPTZ,
    ends_at         TIMESTAMPTZ,
    max_uses        INT CHECK (max_uses IS NULL OR max_uses > 0),
    per_user_limit  INT           NOT NULL DEFAULT 1 CHECK (per_user_limit > 0),
    active          BOOLEAN       NOT NULL DEFAULT true,
    created_by      UUID REFERENCES users (id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CHECK (discount_type <> 'PERCENT' OR discount_value <= 100),
    CHECK (starts_at IS NULL OR ends_at IS NULL OR starts_at < ends_at)
);

-- A code applied to a booking. RESERVED until the payment succeeds, then USED.
-- Only USED rows count towards the limits.
CREATE TABLE promo_redemptions (
    id         UUID PRIMARY KEY,
    promo_id   UUID          NOT NULL REFERENCES promo_codes (id) ON DELETE CASCADE,
    user_id    UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    booking_id UUID          NOT NULL UNIQUE REFERENCES bookings (id) ON DELETE CASCADE,
    discount   NUMERIC(10, 2) NOT NULL CHECK (discount > 0),
    status     VARCHAR(16)   NOT NULL DEFAULT 'RESERVED' CHECK (status IN ('RESERVED', 'USED')),
    payment_id UUID REFERENCES payments (id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    used_at    TIMESTAMPTZ
);
CREATE INDEX ix_promo_redemptions_promo ON promo_redemptions (promo_id, status);
CREATE INDEX ix_promo_redemptions_user ON promo_redemptions (user_id, promo_id, status);

-- What the offer took off this payment (the passenger paid `amount`; the ride was worth amount + discount).
ALTER TABLE payments ADD COLUMN discount_amount NUMERIC(10, 2) NOT NULL DEFAULT 0 CHECK (discount_amount >= 0);
