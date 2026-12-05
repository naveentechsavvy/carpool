-- Refer friends: when a friend signs up with your code and completes their first ride (as driver or
-- passenger), both of you get extra free rides (no commission on those rides when driving).

INSERT INTO platform_settings (key, value) VALUES ('driver.referral_bonus_rides', '10');

-- Each user's own share code (created the first time they open "Refer friends").
CREATE TABLE referral_codes (
    user_id    UUID PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    code       VARCHAR(16) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Who invited whom. A person can be referred only once.
CREATE TABLE referrals (
    id             UUID PRIMARY KEY,
    referrer_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    referred_id    UUID        NOT NULL UNIQUE REFERENCES users (id) ON DELETE CASCADE,
    status         VARCHAR(16) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'REWARDED')),
    -- The bonus each side received, fixed at the time of the reward (later setting changes don't alter it).
    referrer_rides INT         NOT NULL DEFAULT 0 CHECK (referrer_rides >= 0),
    referred_rides INT         NOT NULL DEFAULT 0 CHECK (referred_rides >= 0),
    rewarded_at    TIMESTAMPTZ,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (referrer_id <> referred_id)
);
CREATE INDEX ix_referrals_referrer ON referrals (referrer_id, created_at DESC);
