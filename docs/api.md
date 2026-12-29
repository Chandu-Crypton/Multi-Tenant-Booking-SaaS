# REST API Reference

Base URL: `/api/v1`

## Error Format

All errors return a consistent JSON structure:

```json
{
  "code": "BOOKING_CONFLICT",
  "message": "This resource is already booked for the requested start time.",
  "details": {
    "constraint": "uq_bookings_tenant_resource_start"
  }
}
```

## Tenant Resolution Headers

For tenant-scoped endpoints, specify the tenant via either:
- **Subdomain:** `Host: acme.localhost:8080`
- **Header fallback:** `X-Tenant-Slug: acme`

Authenticated endpoints require `Authorization: Bearer <accessToken>`. If the JWT's `tenantId` does not match the resolved tenant, the API returns `403 TENANT_MISMATCH`.

---

## Auth

### `POST /auth/register-tenant`
Creates a new tenant (`ACTIVE`) and its initial `OWNER` user. Sets `refresh_token` httpOnly cookie.

**Request**
```json
{
  "tenantSlug": "acme",
  "tenantName": "Acme Studios",
  "plan": "PRO",
  "ownerName": "Alex Rivera",
  "ownerEmail": "alex@acme.io",
  "password": "StrongPassword123!"
}
```

**Response `201 Created`**
```json
{
  "accessToken": "eyJhbG...",
  "expiresInSeconds": 900,
  "user": {
    "id": "uuid",
    "tenantId": "uuid",
    "tenantSlug": "acme",
    "email": "alex@acme.io",
    "fullName": "Alex Rivera",
    "role": "OWNER"
  },
  "tenant": {
    "id": "uuid",
    "slug": "acme",
    "name": "Acme Studios",
    "status": "ACTIVE",
    "plan": "PRO",
    "createdAt": "2026-12-22T16:00:00Z"
  }
}
```

### `POST /auth/login`
Authenticates a user within a tenant (via subdomain, `X-Tenant-Slug`, or optional body `tenantSlug`).

```json
{
  "email": "alex@acme.io",
  "password": "StrongPassword123!",
  "tenantSlug": "acme"
}
```

Returns `200 OK` with `AuthResponse` and sets `refresh_token` httpOnly cookie.

### `POST /auth/refresh`
Reads `refresh_token` from the httpOnly cookie (or JSON body `{ "refreshToken": "..." }`), validates it in Redis, rotates it (revoking the old JTI), and returns a fresh `AuthResponse`.

Returns `401 REFRESH_TOKEN_REVOKED` if a rotated token is replayed.

### `POST /auth/logout`
Revokes the refresh token in Redis and clears the cookie (`204 No Content`).

---

## Staff (JWT + Tenant Context)

- **`GET /staff`** (`OWNER`, `MANAGER`, `STAFF`) — list tenant staff.
- **`POST /staff`** (`OWNER`, `MANAGER`) — create staff (links existing `userId` or creates user with `email`, `password`, `role`).
- **`PATCH /staff/{id}`** (`OWNER`, `MANAGER`) — update `displayName`, `workingHours` (JSONB), or `active`.

---

## Resources & Availability Rules (JWT + Tenant Context)

- **`GET /resources`** — list tenant resources (with assigned `staffIds`).
- **`POST /resources`** (`OWNER`, `MANAGER`):
  ```json
  {
    "name": "Boardroom A",
    "type": "ROOM",
    "capacity": 8,
    "description": "4K display + whiteboard",
    "staffIds": []
  }
  ```
- **`PATCH /resources/{id}`** (`OWNER`, `MANAGER`) — partial update including `active` and `staffIds`.
- **`GET /resources/{id}/availability-rules`** — list rules ordered by `dayOfWeek`, `startTime`.
- **`POST /resources/{id}/availability-rules`** (`OWNER`, `MANAGER`):
  ```json
  {
    "dayOfWeek": 1,
    "startTime": "09:00:00",
    "endTime": "17:00:00",
    "slotDurationMinutes": 60
  }
  ```

---

## Bookings (JWT + Tenant Context)

- **`GET /bookings?from=2026-12-01T00:00:00Z&to=2026-12-31T23:59:59Z`** — list bookings in time range.
- **`POST /bookings`**:
  ```json
  {
    "resourceId": "uuid",
    "staffId": null,
    "clientId": "uuid",
    "startAt": "2026-12-25T10:00:00Z",
    "endAt": "2026-12-25T11:00:00Z",
    "notes": "Quarterly review"
  }
  ```
  - `201 Created` on success.
  - `409 Conflict` (`BOOKING_CONFLICT`) if slot is already booked or races with another request.
- **`PATCH /bookings/{id}/cancel`** — marks booking `CANCELLED` (returns `409 BOOKING_COMPLETED` if already completed).

---

## Public Endpoints (No Auth Required)

- **`GET /public/{tenantSlug}/resources`** — list active bookable resources.
- **`GET /public/{tenantSlug}/availability?resourceId=<uuid>&date=2026-12-25`** — returns hourly/configured time slots with `available: true|false`.
- **`POST /public/{tenantSlug}/bookings`** — creates booking (and guest `CLIENT` user if email not yet registered in tenant):
  ```json
  {
    "resourceId": "uuid",
    "clientName": "Jane Doe",
    "clientEmail": "jane@client.io",
    "startAt": "2026-12-25T10:00:00Z",
    "endAt": "2026-12-25T11:00:00Z",
    "notes": "Window seat preferred"
  }
  ```

---

## Platform Admin (`X-Platform-Admin-Key` Header)

- **`GET /admin/tenants`** — list all tenants.
- **`PATCH /admin/tenants/{id}/status`**:
  ```json
  {
    "status": "SUSPENDED"
  }
  ```
