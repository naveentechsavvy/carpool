-- Runs once, the first time the optional carpool-postgres container starts (profile "local-db").
-- The container already created carpooling_db and its owner (carpool_app); this adds PostGIS and
-- the schema that Flyway fills with tables when the backend starts.
CREATE EXTENSION IF NOT EXISTS postgis;
CREATE SCHEMA IF NOT EXISTS carpool AUTHORIZATION CURRENT_USER;
ALTER ROLE CURRENT_USER SET search_path = carpool, public;
