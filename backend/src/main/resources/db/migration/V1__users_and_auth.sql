-- Users, profiles, refresh tokens, emergency contacts.
-- PostGIS is installed in carpooling_db by infrastructure/db/01-create-carpooling-db.sql
-- (it needs a superuser). This only fails fast if it is missing.
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'postgis') THEN
        RAISE EXCEPTION 'PostGIS extension is missing in this database. Run infrastructure/db/create-carpooling-db.ps1 first.';
    END IF;
END $$;

CREATE TABLE users (
    id                UUID PRIMARY KEY,
    phone             VARCHAR(16)  NOT NULL,
    email             VARCHAR(254),
    password_hash     VARCHAR(100) NOT NULL,
    role              VARCHAR(16)  NOT NULL DEFAULT 'USER' CHECK (role IN ('USER', 'ADMIN')),
    status            VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE'
                      CHECK (status IN ('ACTIVE', 'DEACTIVATED', 'SUSPENDED')),
    phone_verified_at TIMESTAMPTZ,
    last_login_at     TIMESTAMPTZ,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version           BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uq_users_phone UNIQUE (phone)
);
CREATE UNIQUE INDEX uq_users_email_lower ON users (lower(email)) WHERE email IS NOT NULL;
CREATE INDEX ix_users_created_at ON users (created_at);

CREATE TABLE user_profiles (
    user_id       UUID PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    full_name     VARCHAR(100) NOT NULL,
    photo_key     VARCHAR(200),
    gender        VARCHAR(16) CHECK (gender IN ('MALE', 'FEMALE', 'OTHER', 'UNDISCLOSED')),
    date_of_birth DATE,
    bio           VARCHAR(500),
    rating_avg    NUMERIC(3, 2) NOT NULL DEFAULT 0,
    rating_count  INTEGER       NOT NULL DEFAULT 0,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ   NOT NULL DEFAULT now()
);

CREATE TABLE refresh_tokens (
    id          UUID PRIMARY KEY,
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash  VARCHAR(64) NOT NULL,
    expires_at  TIMESTAMPTZ NOT NULL,
    revoked_at  TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_refresh_tokens_hash UNIQUE (token_hash)
);
CREATE INDEX ix_refresh_tokens_user ON refresh_tokens (user_id);

CREATE TABLE emergency_contacts (
    id           UUID PRIMARY KEY,
    user_id      UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name         VARCHAR(100) NOT NULL,
    phone        VARCHAR(16)  NOT NULL,
    relationship VARCHAR(50),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_emergency_contact UNIQUE (user_id, phone)
);
