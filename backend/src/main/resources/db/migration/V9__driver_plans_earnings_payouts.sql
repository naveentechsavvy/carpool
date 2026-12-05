-- Driver plans: the first N completed rides are free (driver keeps 100%); after that, drivers without
-- an active subscription pay a commission on each paid booking; subscribed drivers keep 100%.
-- Passengers never pay a subscription. All numbers live in platform_settings so admins can change them.

CREATE TABLE platform_settings (
    key        VARCHAR(64)  PRIMARY KEY,
    value      VARCHAR(200) NOT NULL,
    updated_by UUID REFERENCES users (id) ON DELETE SET NULL,
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
INSERT INTO platform_settings (key, value) VALUES
    ('driver.free_rides', '25'),
    ('driver.commission_percent', '10'),
    ('driver.price_monthly', '99'),
    ('driver.price_yearly', '999');

-- A paid (or gifted) subscription period. Prepaid: no auto-debit; a renewal starts when the current one ends.
CREATE TABLE driver_subscriptions (
    id                  UUID PRIMARY KEY,
    driver_id           UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    plan                VARCHAR(16)   NOT NULL CHECK (plan IN ('MONTHLY', 'YEARLY', 'GIFT')),
    amount              NUMERIC(10, 2) NOT NULL CHECK (amount >= 0),
    status              VARCHAR(16)   NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'ACTIVE', 'FAILED', 'CANCELLED')),
    starts_at           TIMESTAMPTZ,
    ends_at             TIMESTAMPTZ,
    provider_order_id   VARCHAR(64) UNIQUE,
    provider_payment_id VARCHAR(64),
    granted_by          UUID REFERENCES users (id) ON DELETE SET NULL,
    note                VARCHAR(300),
    reminder_sent_at    TIMESTAMPTZ,
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX ix_driver_subscriptions_driver ON driver_subscriptions (driver_id, ends_at DESC);
CREATE INDEX ix_driver_subscriptions_active ON driver_subscriptions (status, ends_at);

-- Where the platform sends the driver's money (UPI only; no bank or card numbers are stored).
CREATE TABLE driver_payout_details (
    driver_id    UUID PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    upi_id       VARCHAR(100) NOT NULL,
    account_name VARCHAR(100) NOT NULL,
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- A payout the admin made (weekly, by UPI), covering a set of earnings.
CREATE TABLE driver_payouts (
    id         UUID PRIMARY KEY,
    driver_id  UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    amount     NUMERIC(10, 2) NOT NULL CHECK (amount > 0),
    upi_id     VARCHAR(100),
    reference  VARCHAR(100)  NOT NULL,
    note       VARCHAR(300),
    paid_by    UUID REFERENCES users (id) ON DELETE SET NULL,
    paid_at    TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX ix_driver_payouts_driver ON driver_payouts (driver_id, paid_at DESC);

-- What the driver earned from one paid, completed booking, worked out when the trip completed.
CREATE TABLE driver_earnings (
    id                 UUID PRIMARY KEY,
    booking_id         UUID          NOT NULL UNIQUE REFERENCES bookings (id) ON DELETE CASCADE,
    trip_id            UUID          NOT NULL REFERENCES trips (id) ON DELETE CASCADE,
    driver_id          UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    gross              NUMERIC(10, 2) NOT NULL CHECK (gross >= 0),
    commission_percent NUMERIC(5, 2) NOT NULL CHECK (commission_percent BETWEEN 0 AND 100),
    commission         NUMERIC(10, 2) NOT NULL CHECK (commission >= 0),
    net                NUMERIC(10, 2) NOT NULL CHECK (net >= 0),
    -- Why the commission is what it is: FREE_RIDE (within the first N), SUBSCRIBED, or COMMISSION.
    reason             VARCHAR(16)   NOT NULL CHECK (reason IN ('FREE_RIDE', 'SUBSCRIBED', 'COMMISSION')),
    status             VARCHAR(16)   NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'PAID_OUT')),
    payout_id          UUID REFERENCES driver_payouts (id) ON DELETE SET NULL,
    created_at         TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX ix_driver_earnings_driver ON driver_earnings (driver_id, status, created_at DESC);
