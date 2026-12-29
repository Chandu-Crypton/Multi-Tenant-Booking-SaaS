-- =============================================================================
-- V1: Core Multi-Tenant Booking Schema + PostgreSQL Row-Level Security (RLS)
--
-- Defense in Depth:
--   Layer 1 (App): Hibernate @Filter(tenantFilter) + TenantResolutionFilter
--   Layer 2 (DB):  PostgreSQL RLS on every tenant-scoped table
--
-- Policy note:
--   Uses NULLIF(current_setting('app.tenant_id', true), '')::uuid so unset or
--   cleared session variables fail CLOSED (0 rows returned / insert rejected)
--   instead of throwing an exception on pooled connections.
-- =============================================================================

-- 1. Tenants (control-plane root table)
CREATE TABLE tenants (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    slug        VARCHAR(63)  NOT NULL UNIQUE,
    name        VARCHAR(200) NOT NULL,
    status      VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE'
                    CHECK (status IN ('ACTIVE', 'SUSPENDED', 'PENDING')),
    plan        VARCHAR(20)  NOT NULL DEFAULT 'FREE'
                    CHECK (plan IN ('FREE', 'PRO', 'ENTERPRISE')),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_tenants_status ON tenants (status);

-- 2. Users (tenant-scoped)
CREATE TABLE users (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id      UUID         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    email          VARCHAR(255) NOT NULL,
    full_name      VARCHAR(200) NOT NULL,
    password_hash  VARCHAR(255) NOT NULL,
    role           VARCHAR(20)  NOT NULL
                       CHECK (role IN ('OWNER', 'MANAGER', 'STAFF', 'CLIENT')),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_users_tenant_email UNIQUE (tenant_id, email)
);

CREATE INDEX idx_users_tenant_id ON users (tenant_id);
CREATE INDEX idx_users_tenant_role ON users (tenant_id, role);

-- 3. Staff (tenant-scoped)
CREATE TABLE staff (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id      UUID         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    user_id        UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    display_name   VARCHAR(200) NOT NULL,
    working_hours  JSONB        NOT NULL DEFAULT '{}'::jsonb,
    active         BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_staff_tenant_user UNIQUE (tenant_id, user_id)
);

CREATE INDEX idx_staff_tenant_id ON staff (tenant_id);

-- 4. Resources (tenant-scoped)
CREATE TABLE resources (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    name         VARCHAR(200) NOT NULL,
    type         VARCHAR(20)  NOT NULL
                     CHECK (type IN ('ROOM', 'DESK', 'MACHINE', 'CHAIR')),
    capacity     INTEGER      NOT NULL DEFAULT 1 CHECK (capacity > 0),
    description  TEXT,
    active       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_resources_tenant_name UNIQUE (tenant_id, name)
);

CREATE INDEX idx_resources_tenant_id ON resources (tenant_id);

-- 5. Resource <-> Staff mapping (tenant-scoped)
CREATE TABLE resource_staff (
    resource_id  UUID NOT NULL REFERENCES resources (id) ON DELETE CASCADE,
    staff_id     UUID NOT NULL REFERENCES staff (id) ON DELETE CASCADE,
    tenant_id    UUID NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    PRIMARY KEY (resource_id, staff_id)
);

CREATE INDEX idx_resource_staff_tenant_id ON resource_staff (tenant_id);

-- 6. Availability Rules (tenant-scoped)
CREATE TABLE availability_rules (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id             UUID     NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    resource_id           UUID     NOT NULL REFERENCES resources (id) ON DELETE CASCADE,
    day_of_week           SMALLINT NOT NULL CHECK (day_of_week BETWEEN 1 AND 7),
    start_time            TIME     NOT NULL,
    end_time              TIME     NOT NULL,
    slot_duration_minutes INTEGER  NOT NULL DEFAULT 60 CHECK (slot_duration_minutes >= 15 AND slot_duration_minutes <= 480),
    created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_availability_time_range CHECK (end_time > start_time)
);

CREATE INDEX idx_availability_rules_tenant_resource_day
    ON availability_rules (tenant_id, resource_id, day_of_week);

-- 7. Bookings (tenant-scoped, optimistic locking + unique conflict guard)
CREATE TABLE bookings (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID        NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    resource_id  UUID        NOT NULL REFERENCES resources (id) ON DELETE CASCADE,
    staff_id     UUID        REFERENCES staff (id) ON DELETE SET NULL,
    client_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    start_at     TIMESTAMPTZ NOT NULL,
    end_at       TIMESTAMPTZ NOT NULL,
    status       VARCHAR(20) NOT NULL DEFAULT 'CONFIRMED'
                     CHECK (status IN ('PENDING', 'CONFIRMED', 'CANCELLED', 'COMPLETED')),
    notes        TEXT,
    version      BIGINT      NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_bookings_time_range CHECK (end_at > start_at),
    -- Primary double-booking conflict guard
    CONSTRAINT uq_bookings_tenant_resource_start UNIQUE (tenant_id, resource_id, start_at)
);

CREATE INDEX idx_bookings_tenant_time_range ON bookings (tenant_id, start_at, end_at);
CREATE INDEX idx_bookings_tenant_resource_time ON bookings (tenant_id, resource_id, start_at, end_at);
CREATE INDEX idx_bookings_tenant_status_end ON bookings (tenant_id, status, end_at);

-- =============================================================================
-- Enable AND Force Row-Level Security on every tenant-scoped table
-- =============================================================================
DO $$
DECLARE
    tbl TEXT;
    tenant_tables TEXT[] := ARRAY[
        'users',
        'staff',
        'resources',
        'resource_staff',
        'availability_rules',
        'bookings'
    ];
BEGIN
    FOREACH tbl IN ARRAY tenant_tables LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', tbl);
        EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', tbl);
        EXECUTE format('DROP POLICY IF EXISTS tenant_isolation_policy ON %I', tbl);
        EXECUTE format(
            'CREATE POLICY tenant_isolation_policy ON %I
                USING (tenant_id = NULLIF(current_setting(''app.tenant_id'', true), '''')::uuid)
                WITH CHECK (tenant_id = NULLIF(current_setting(''app.tenant_id'', true), '''')::uuid)',
            tbl
        );
    END LOOP;
END
$$;

-- =============================================================================
-- Grant least-privilege DML access to runtime role booking_app (if it exists)
-- =============================================================================
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'booking_app') THEN
        GRANT USAGE ON SCHEMA public TO booking_app;
        GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO booking_app;
        GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO booking_app;
    END IF;
END
$$;
