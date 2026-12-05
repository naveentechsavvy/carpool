-- Women-only section: admin-verified women.
-- A woman uploads an ID; an admin approves it. Only verified women can see, offer or book
-- women-only rides. Profile gender alone is self-declared and is no longer enough.

CREATE TABLE women_verifications (
    id               UUID PRIMARY KEY,
    user_id          UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    document_key     VARCHAR(200) NOT NULL,
    document_type    VARCHAR(64)  NOT NULL,
    status           VARCHAR(16)  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    rejection_reason VARCHAR(500),
    reviewed_by      UUID REFERENCES users (id),
    reviewed_at      TIMESTAMPTZ,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_women_verification_user UNIQUE (user_id)
);
CREATE INDEX ix_women_verifications_status ON women_verifications (status);

-- Verified female drivers can choose to take only female passengers on all their trips.
ALTER TABLE user_profiles ADD COLUMN female_passengers_only BOOLEAN NOT NULL DEFAULT FALSE;
