# Architecture & Engineering Decisions

## 1. Multi-Tenant Isolation: Defense in Depth

This platform isolates tenants in **shared database, shared schema** mode using **two independent enforcement layers**:

### Layer 1 — Application Layer
1. **`TenantResolutionFilter` (`OncePerRequestFilter`)**
   - Resolves the tenant slug in strict priority order:
     1. Explicit public route path (`/api/v1/public/{tenantSlug}/...`)
     2. Subdomain from `X-Forwarded-Host` or `Host` (e.g., `acme.localhost:3000` → `acme`)
     3. `X-Tenant-Slug` header (fallback for localhost and CLI clients)
   - Validates slug format, checks the tenant exists and is `ACTIVE`, populates `TenantContext` (`ThreadLocal`) + SLF4J `MDC`, and always clears both in a `finally` block.
2. **`JwtAuthenticationFilter`**
   - Verifies that `jwt.tenantId == TenantContext.getTenantId()`. Any mismatch is rejected immediately with `403 Forbidden` (`TENANT_MISMATCH`), blocking cross-tenant token replay.
3. **Hibernate `@Filter` (`tenantFilter`)**
   - Defined once on `BaseTenantEntity` and applied to every tenant-scoped entity (`users`, `staff`, `resources`, `resource_staff`, `availability_rules`, `bookings`).
   - Automatically enabled by `TenantAwareJpaTransactionManager` and reinforced by `TenantHibernateFilterAspect`.
   - Note: In Hibernate 6.5, `@Filter` applies to JPQL/HQL queries while `EntityManager.find()` / `findById()` relies on Layer 2 (PostgreSQL RLS) to enforce `tenant_id` on primary-key lookups—another reason both layers are essential.

### Layer 2 — Database Layer (PostgreSQL Row-Level Security)
1. **Least-Privilege Runtime Role (`booking_app`)**
   - PostgreSQL `SUPERUSER` and `BYPASSRLS` roles silently bypass RLS even when `FORCE ROW LEVEL SECURITY` is enabled.
   - `docker/postgres/init.sql` (and `test-init.sql`) creates a dedicated `booking_app` role with `NOSUPERUSER NOBYPASSRLS`. Flyway migrations run as `booking_owner`, while the Spring Boot runtime `DataSource` connects as `booking_app`.
2. **Forced RLS Policy on Every Tenant-Scoped Table**
   ```sql
   ALTER TABLE <table> ENABLE ROW LEVEL SECURITY;
   ALTER TABLE <table> FORCE ROW LEVEL SECURITY;

   CREATE POLICY tenant_isolation_policy ON <table>
       USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
       WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
   ```
   - Using `NULLIF(current_setting('app.tenant_id', true), '')::uuid` instead of bare `current_setting('app.tenant_id')::uuid` makes missing or cleared context **fail closed** (zero rows returned, inserts rejected) rather than throwing `unrecognized configuration parameter` errors.
3. **Per-Transaction Binding (`TenantAwareDataSource` + `TenantAwareJpaTransactionManager`)**
   - Executes `SELECT set_config('app.tenant_id', ?, true)` (exact prepared-statement equivalent of `SET LOCAL app.tenant_id = ...`).

### Why Both Layers Exist & Trade-offs

| Concern | App Layer Alone | DB Layer (RLS) Alone | Both Layers (Our Design) |
|---|---|---|---|
| Developer forgets a `WHERE tenant_id = ?` or writes a native SQL query | **Data leak** | Protected | Protected |
| Bug in Hibernate/ORM query cache or `findById` | Possible leak | Protected | Protected |
| Early rejection & clear diagnostics | Strong (`403` / `404`) | Generic 0-row/policy error | Best of both |
| Extra cost | Negligible | ~2–10% query overhead (mitigated by leading `tenant_id` indexes) | Small predictable overhead |
| Connection pool safety | ThreadLocal must be cleared in `finally` | Must use `SET LOCAL`, never session `SET` | Both enforced strictly |

**Critical Connection Pool + `SET LOCAL` Gotcha:**
- Session-scoped `SET app.tenant_id = '...'` persists on a pooled HikariCP connection after a request finishes, leaking Tenant A's rows to Tenant B's next request.
- `SET LOCAL` (or `set_config(..., is_local=true)`) only lasts for the active transaction (`BEGIN ... COMMIT/ROLLBACK`) and **requires `auto-commit = false`**! If called with `autoCommit = true`, PostgreSQL commits it immediately as a 1-statement transaction and the next query sees no tenant ID.
- We set `spring.datasource.hikari.auto-commit=false` + `hibernate.connection.provider_disables_autocommit=true` and bind `app.tenant_id` inside `TenantAwareJpaTransactionManager.doBegin(...)` (and in `TenantAwareDataSource.getConnection()`).
- When `TenantContext` is empty (e.g., before tenant creation or on control-plane queries), we pass `""`, ensuring pooled connections fail closed.

## 2. Tenant Context Propagation

| Execution Path | Mechanism |
|---|---|
| HTTP Requests | `TenantResolutionFilter` populates `TenantContext` + MDC and clears in `finally` |
| `@Async` Methods | `AsyncConfig` attaches `TenantContextTaskDecorator` to `ThreadPoolTaskExecutor`, capturing and restoring both `TenantContext` and MDC |
| `@Scheduled` Jobs | `BookingCompletionScheduler` queries `ACTIVE` tenants, then loops with `TenantContext.runWithTenant(...)` invoking `REQUIRES_NEW` transactions |
| Tenant Onboarding (`register-tenant`) | Persists `Tenant` in txn 1, then calls `TenantContext.callWithTenant(...)` with `PROPAGATION_REQUIRES_NEW` so the `OWNER` user insert satisfies RLS `WITH CHECK` |

## 3. Concurrency & Double-Booking Prevention

1. **Primary Guard (Hard DB Invariant):** `CONSTRAINT uq_bookings_tenant_resource_start UNIQUE (tenant_id, resource_id, start_at)`.
   - Two concurrent transactions racing for the exact same slot serialize on PostgreSQL's unique index; the loser raises a constraint violation mapped by `GlobalExceptionHandler` to HTTP `409 Conflict` (`BOOKING_CONFLICT`).
2. **Secondary Guard (Variable-Duration Overlaps):** Application-layer interval overlap query (`startAt < endAt AND endAt > startAt AND status <> 'CANCELLED'`) inside the transaction.
   - Trade-off: On the exact same `start_at`, the DB unique constraint is infallible. For overlapping intervals with *different* `start_at` values under extreme concurrency, a PostgreSQL `EXCLUDE USING gist (tenant_id WITH =, resource_id WITH =, tstzrange(start_at, end_at) WITH &&)` constraint (using `btree_gist`) can be added in a follow-up migration.
   - Also note: keeping the exact `UNIQUE (tenant_id, resource_id, start_at)` constraint prevents re-booking a cancelled slot at the exact same timestamp; switching to a partial unique index (`WHERE status <> 'CANCELLED'`) is a clean future option if re-booking cancelled timestamps is desired.
3. **Optimistic Locking (`@Version`):** `Booking.version` prevents lost updates when two managers modify or cancel the same booking concurrently, returning HTTP `409 Conflict` (`CONCURRENT_MODIFICATION`).

## 4. Key Engineering Decisions

- **Platform Admin Auth:** Kept `users.role` strictly to `OWNER | MANAGER | STAFF | CLIENT` as specified. Control-plane `/api/v1/admin/**` routes authenticate via `X-Platform-Admin-Key` (constant-time `MessageDigest.isEqual`) mapped to `ROLE_PLATFORM_ADMIN`.
- **Auth Token Storage (Frontend):** Access tokens (15 min) live **strictly in memory** (module variable + React context). Refresh tokens (7 days) are stored in an `httpOnly`, `SameSite=Lax` cookie backed by a Redis JTI whitelist for rotation and replay protection.
- **Public Route Tenant Resolution:** `/api/v1/public/{tenantSlug}/...` resolves tenant directly from the path segment so `http://acme.localhost:3000/book` and `http://localhost:3000/book?tenant=acme` work seamlessly even without custom cookie/header setup.
- **Next.js API Proxy Rewrite:** `next.config.mjs` rewrites `/api/:path*` → `BACKEND_INTERNAL_URL`, allowing the same relative `/api/v1` base URL to work identically behind Nginx (`:80`) and direct Next.js (`:3000`).

## 5. Scaling Notes

- **Noisy Neighbor Mitigation:**
  - Add per-tenant rate limiting in Redis (sliding window / token bucket keyed by `rl:{tenantId}:{bucket}`) inside a Spring filter or API gateway (Nginx/Envoy).
  - Enforce per-tenant quotas by plan (`FREE`, `PRO`, `ENTERPRISE`) on resource count, staff seats, and booking rate.
  - Bound background job queues per tenant so one large tenant's notification burst cannot starve other tenants.
- **Indexing & Vacuuming:**
  - Every B-tree index leads with `tenant_id` (`(tenant_id, start_at, end_at)`, `(tenant_id, resource_id, start_at, end_at)`), keeping RLS predicates index-only or tight range scans.
- **Horizontal Sharding Path:**
  - Because every table includes `tenant_id` and every transaction is scoped to a single tenant, the schema is already shard-key ready (e.g., Citus distribution by `tenant_id` or cell-based regional PostgreSQL clusters with a routing directory in the control plane).
