-- =============================================================================
-- PostgreSQL bootstrap script for Multi-Tenant Booking SaaS
-- Runs once when the postgres volume is initialized.
--
-- CRITICAL: PostgreSQL superusers and roles with BYPASSRLS ignore Row-Level
-- Security policies. We therefore create a dedicated runtime application role
-- (booking_app) with NOSUPERUSER and NOBYPASSRLS. Flyway runs migrations as
-- the owner role (booking_owner) and enables + forces RLS on every tenant table.
-- =============================================================================

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'booking_app') THEN
        CREATE ROLE booking_app WITH LOGIN PASSWORD 'booking_app_secret_change_me'
            NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOREPLICATION NOBYPASSRLS;
    END IF;
END
$$;

-- Allow booking_app to connect and use the public schema
GRANT CONNECT ON DATABASE booking_saas TO booking_app;
GRANT USAGE ON SCHEMA public TO booking_app;

-- Default privileges so tables/sequences created later by Flyway (booking_owner)
-- are automatically usable by booking_app without superuser access.
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO booking_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT USAGE, SELECT ON SEQUENCES TO booking_app;

-- Pre-register the custom GUC namespace comment for clarity
COMMENT ON SCHEMA public IS 'Multi-tenant booking schema protected by PostgreSQL RLS using app.tenant_id';
