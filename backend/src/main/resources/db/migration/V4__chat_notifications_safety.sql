-- Chat, notifications, device tokens, reports, blocks, SOS, audit log.

-- A conversation is a booking: only the trip's driver and that booking's passenger take part.
CREATE TABLE chat_messages (
    id         UUID PRIMARY KEY,
    booking_id UUID          NOT NULL REFERENCES bookings (id) ON DELETE CASCADE,
    sender_id  UUID          NOT NULL REFERENCES users (id),
    body       VARCHAR(2000) NOT NULL CHECK (length(trim(body)) > 0),
    read_at    TIMESTAMPTZ,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX ix_chat_messages_booking ON chat_messages (booking_id, created_at);

CREATE TABLE notifications (
    id         UUID PRIMARY KEY,
    user_id    UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    type       VARCHAR(40)  NOT NULL,
    title      VARCHAR(150) NOT NULL,
    body       VARCHAR(500) NOT NULL,
    -- Small JSON object with ids the app needs to open the right screen.
    data       VARCHAR(1000),
    read_at    TIMESTAMPTZ,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_notifications_user ON notifications (user_id, created_at DESC);
CREATE INDEX ix_notifications_unread ON notifications (user_id) WHERE read_at IS NULL;

CREATE TABLE device_tokens (
    id         UUID PRIMARY KEY,
    user_id    UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token      VARCHAR(512) NOT NULL,
    platform   VARCHAR(16)  NOT NULL CHECK (platform IN ('ANDROID', 'IOS', 'WEB')),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_device_tokens_token UNIQUE (token)
);
CREATE INDEX ix_device_tokens_user ON device_tokens (user_id);

CREATE TABLE reports (
    id               UUID PRIMARY KEY,
    reporter_id      UUID         NOT NULL REFERENCES users (id),
    reported_user_id UUID         NOT NULL REFERENCES users (id),
    trip_id          UUID REFERENCES trips (id),
    category         VARCHAR(32)  NOT NULL CHECK (category IN
                     ('UNSAFE_DRIVING', 'HARASSMENT', 'FRAUD', 'NO_SHOW', 'FAKE_PROFILE', 'INAPPROPRIATE_CONTENT', 'OTHER')),
    description      VARCHAR(2000) NOT NULL,
    status           VARCHAR(16)  NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'IN_REVIEW', 'RESOLVED', 'DISMISSED')),
    admin_notes      VARCHAR(2000),
    resolved_by      UUID REFERENCES users (id),
    resolved_at      TIMESTAMPTZ,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_reports_not_self CHECK (reporter_id <> reported_user_id)
);
CREATE INDEX ix_reports_status ON reports (status, created_at DESC);

CREATE TABLE user_blocks (
    blocker_id UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    blocked_id UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (blocker_id, blocked_id),
    CONSTRAINT ck_user_blocks_not_self CHECK (blocker_id <> blocked_id)
);
CREATE INDEX ix_user_blocks_blocked ON user_blocks (blocked_id);

CREATE TABLE sos_events (
    id          UUID PRIMARY KEY,
    user_id     UUID        NOT NULL REFERENCES users (id),
    trip_id     UUID REFERENCES trips (id),
    lat         DOUBLE PRECISION CHECK (lat BETWEEN -90 AND 90),
    lng         DOUBLE PRECISION CHECK (lng BETWEEN -180 AND 180),
    message     VARCHAR(500),
    status      VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'RESOLVED')),
    resolved_by UUID REFERENCES users (id),
    resolved_at TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_sos_events_status ON sos_events (status, created_at DESC);

CREATE TABLE audit_logs (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_id    UUID REFERENCES users (id),
    action      VARCHAR(64)  NOT NULL,
    target_type VARCHAR(32),
    target_id   VARCHAR(64),
    details     VARCHAR(1000),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_audit_logs_created ON audit_logs (created_at DESC);
