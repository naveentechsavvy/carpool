-- Deleted accounts: personal data is erased and the phone number is freed, but the row stays because
-- trips, bookings, payments, chats and reviews point to it (payment records must be kept by law).
ALTER TABLE users DROP CONSTRAINT IF EXISTS users_status_check;
ALTER TABLE users ADD CONSTRAINT users_status_check
    CHECK (status IN ('ACTIVE', 'DEACTIVATED', 'SUSPENDED', 'DELETED'));
ALTER TABLE users ADD COLUMN deleted_at TIMESTAMPTZ;
