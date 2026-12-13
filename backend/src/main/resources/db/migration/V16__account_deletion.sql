-- Self-service account deletion (required by Google Play).
-- A deleted user keeps an anonymous row so other people's trips, bookings, payments and reviews stay
-- intact; their personal data (phone, email, name, photo, documents, contacts, payout details) is erased.
ALTER TABLE users DROP CONSTRAINT IF EXISTS users_status_check;
ALTER TABLE users ADD CONSTRAINT users_status_check
    CHECK (status IN ('ACTIVE', 'DEACTIVATED', 'SUSPENDED', 'DELETED'));

ALTER TABLE users ADD COLUMN deleted_at TIMESTAMPTZ;
