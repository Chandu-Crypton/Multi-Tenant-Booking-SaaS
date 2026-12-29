# Multi-Tenant Booking SaaS

A production-grade multi-tenant scheduling SaaS built with Spring Boot 3, Next.js 14, PostgreSQL 15 Row-Level Security, and Redis—enforcing strict defense-in-depth tenant isolation and double-booking concurrency protection.

> **Live Demo:** _Coming soon — deploy placeholder (`https://demo.slotstack.example.com`)_

## Architecture

```text
                       ┌─────────────────────────────┐
   acme.localhost ───▶ │            Nginx            │
   localhost/api  ───▶ │  Subdomain -> Frontend :3000│
                       │  /api/**   -> Backend  :8080│
                       └──────────────┬──────────────┘
                       ┌──────────────┴──────────────┐
                       ▼                             ▼
           ┌───────────────────────┐     ┌───────────────────────┐
           │   Next.js 14 Client   │     │  Spring Boot 3.3 API  │
           │   - middleware.ts     │────▶│  - TenantResFilter    │
           │     (subdomain parse) │ JWT │  - JwtAuthFilter      │
           │   - TanStack Query    │     │  - Hibernate @Filter  │
           │   - Memory JWT +      │     │  - TenantAwareTxMgr   │
           │     httpOnly refresh  │     │  - @Async Decorator   │
           └───────────────────────┘     └─────┬───────────┬─────┘
                                               │           │
                                      ┌────────▼───┐   ┌───▼────────┐
                                      │ PostgreSQL │   │  Redis 7   │
                                      │   15 RLS   │   │  (Refresh  │
                                      │  (booking_ │   │   token    │
                                      │    app)    │   │  rotation) │
                                      └────────────┘   └────────────┘
```

## Quickstart

### 1. Boot the full stack with Docker Compose

```bash
cp .env.example .env
docker compose up --build
```

Services started:
- **Frontend:** `http://localhost:3000` (subdomain booking at `http://acme.localhost:3000/book`)
- **Backend API:** `http://localhost:8080`
- **Nginx Reverse Proxy:** `http://localhost` (routes `*.localhost` → frontend, `/api` → backend)
- **PostgreSQL 15:** `localhost:5432` (with RLS enabled and forced via `booking_app` role)
- **Redis 7:** `localhost:6379`

### 2. Verify health

```bash
curl http://localhost:8080/actuator/health
# {"status":"UP","groups":["liveness","readiness"]}
```

## API Quick Walkthrough (curl)

### Register a tenant + OWNER user
```bash
curl -s -X POST http://localhost:8080/api/v1/auth/register-tenant \
  -H "Content-Type: application/json" \
  -d '{
    "tenantSlug": "acme",
    "tenantName": "Acme Studios",
    "plan": "PRO",
    "ownerName": "Alex Rivera",
    "ownerEmail": "alex@acme.io",
    "password": "StrongPassword123!"
  }' | jq
```

Save the returned `accessToken` as `TOKEN`.

### Create a bookable resource
```bash
curl -s -X POST http://localhost:8080/api/v1/resources \
  -H "Authorization: Bearer $TOKEN" \
  -H "X-Tenant-Slug: acme" \
  -H "Content-Type: application/json" \
  -d '{
    "name": "Boardroom A",
    "type": "ROOM",
    "capacity": 10,
    "description": "Main meeting room"
  }' | jq
```

### Public booking (no login required)
```bash
curl -s http://localhost:8080/api/v1/public/acme/resources | jq

curl -s -X POST http://localhost:8080/api/v1/public/acme/bookings \
  -H "Content-Type: application/json" \
  -d '{
    "resourceId": "<RESOURCE_UUID>",
    "clientName": "Jane Doe",
    "clientEmail": "jane@client.io",
    "startAt": "2026-12-25T10:00:00Z",
    "endAt": "2026-12-25T11:00:00Z"
  }' | jq
```

Open `http://acme.localhost:3000/book` in your browser to use the public client booking UI without logging in.

## Running Tests

### Backend (JUnit 5 + Testcontainers PostgreSQL & Redis)
Requires Docker running for Testcontainers:
```bash
cd backend
mvn verify
```

Tests included:
- `TenantIsolationTest` — verifies tenant A cannot read tenant B's bookings via REST API, Hibernate `@Filter` (`findById`), or raw SQL under PostgreSQL RLS (including fail-closed when `app.tenant_id` is unset).
- `AsyncTenantContextTest` — proves `@Async` tasks receive the exact `TenantContext` on worker threads via `TenantContextTaskDecorator`.
- `ConcurrentBookingTest` — fires two concurrent `POST /bookings` for the same slot; asserts exactly one `201 Created` and one `409 Conflict`.
- `AuthTest` — tests register, login, refresh token rotation/revocation in Redis, and `403 TENANT_MISMATCH` cross-tenant JWT rejection.

### Frontend (Vitest + Testing Library)
```bash
cd frontend
npm ci
npm run lint
npm run test
npm run build
```

Tests included:
- `src/__tests__/middleware.test.ts` — subdomain parsing, `?tenant=` fallback, reserved subdomain handling, `x-tenant-slug` header injection, `/t/[slug]/...` rewrite.
- `src/__tests__/booking-conflict.test.tsx` — verifies `409 Conflict` API response renders the inline conflict UI alert banner.

## Documentation
- [Architecture & Engineering Decisions](docs/architecture.md)
- [REST API Reference](docs/api.md)
