-- =====================================================================
-- Carpooling App: create a SEPARATE database and login role on the
-- existing dating-postgres server.
--
-- Safety guarantees of this script:
--   * It never connects to, alters or drops the dating_app database.
--   * It never drops anything at all.
--   * It is idempotent: running it twice does nothing the second time.
--   * The new role is NOT a superuser and cannot create roles/databases.
--
-- It is run by infrastructure/db/create-carpooling-db.ps1, which passes
-- the password as the psql variable :carpool_pw (via stdin, not on the
-- command line). Do not hardcode a password in this file.
-- =====================================================================
\set ON_ERROR_STOP on

-- 1. Login role for the application (only if it does not exist yet).
SELECT format(
         'CREATE ROLE carpool_app LOGIN PASSWORD %L NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION',
         :'carpool_pw')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'carpool_app')
\gexec

-- 2. The database, owned by the application role (only if missing).
SELECT 'CREATE DATABASE carpooling_db OWNER carpool_app ENCODING ''UTF8'' TEMPLATE template0'
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'carpooling_db')
\gexec

-- 3. Only the owner (and superusers) may connect to carpooling_db.
REVOKE CONNECT, TEMPORARY ON DATABASE carpooling_db FROM PUBLIC;
GRANT  CONNECT, TEMPORARY ON DATABASE carpooling_db TO carpool_app;

-- 4. Switch into the NEW database only.
\connect carpooling_db

-- PostGIS is not a "trusted" extension, so the superuser installs it once
-- here. Flyway (running as carpool_app) then just uses it.
CREATE EXTENSION IF NOT EXISTS postgis;

-- Dedicated schema owned by the app role; Flyway will manage its tables.
CREATE SCHEMA IF NOT EXISTS carpool AUTHORIZATION carpool_app;
ALTER ROLE carpool_app IN DATABASE carpooling_db SET search_path = carpool, public;

-- 5. Show the result.
SELECT current_database() AS database,
       postgis_full_version() AS postgis;
