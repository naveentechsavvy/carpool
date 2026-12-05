-- Email is optional. When a user adds one, they confirm it with a code sent to that inbox; only a
-- verified email can be used to log in or to reset the password.
ALTER TABLE users ADD COLUMN email_verified_at TIMESTAMPTZ;
