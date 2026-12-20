-- Which version of the Terms of Service and Privacy Policy each user accepted, and when.
-- Null for accounts made before acceptance was recorded: the app asks them to accept before going on.
-- When the documents change, the server's terms version changes and everyone is asked again.
ALTER TABLE users
    ADD COLUMN terms_version     VARCHAR(32),
    ADD COLUMN terms_accepted_at TIMESTAMPTZ;
