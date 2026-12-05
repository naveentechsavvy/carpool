-- Test database setup (mirrors infrastructure/db/01-create-carpooling-db.sql).
CREATE EXTENSION IF NOT EXISTS postgis;
CREATE SCHEMA IF NOT EXISTS carpool;
ALTER ROLE CURRENT_USER SET search_path = carpool, public;
