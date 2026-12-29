import { describe, expect, it } from "vitest";
import { NextRequest } from "next/server";
import { extractTenantSlug, middleware } from "../../middleware";

describe("middleware tenant resolution", () => {
  it("extracts subdomain from acme.localhost:3000", () => {
    const slug = extractTenantSlug("acme.localhost:3000", new URLSearchParams());
    expect(slug).toBe("acme");
  });

  it("extracts subdomain from production multi-label host", () => {
    const slug = extractTenantSlug("beta-studio.booking.example.com", new URLSearchParams());
    expect(slug).toBe("beta-studio");
  });

  it("ignores bare localhost and falls back to ?tenant= query param", () => {
    expect(extractTenantSlug("localhost:3000", new URLSearchParams())).toBeNull();
    expect(extractTenantSlug("localhost:3000", new URLSearchParams("tenant=gamma"))).toBe("gamma");
  });

  it("ignores reserved subdomains like www and api", () => {
    expect(extractTenantSlug("www.localhost:3000", new URLSearchParams())).toBeNull();
    expect(extractTenantSlug("api.booking.example.com", new URLSearchParams())).toBeNull();
  });

  it("rewrites subdomain /book requests to /t/[slug]/book and sets x-tenant-slug header", () => {
    const req = new NextRequest("http://acme.localhost:3000/book", {
      headers: { host: "acme.localhost:3000" },
    });

    const res = middleware(req);
    expect(res.headers.get("x-tenant-slug")).toBe("acme");
    expect(res.headers.get("x-middleware-rewrite")).toContain("/t/acme/book");
  });

  it("rewrites localhost ?tenant=acme /dashboard to /t/acme/dashboard and sets header", () => {
    const req = new NextRequest("http://localhost:3000/dashboard?tenant=acme", {
      headers: { host: "localhost:3000" },
    });

    const res = middleware(req);
    expect(res.headers.get("x-tenant-slug")).toBe("acme");
    expect(res.headers.get("x-middleware-rewrite")).toContain("/t/acme/dashboard");
  });

  it("bypasses /api and _next routes without rewriting", () => {
    const req = new NextRequest("http://acme.localhost:3000/api/v1/bookings", {
      headers: { host: "acme.localhost:3000" },
    });

    const res = middleware(req);
    expect(res.headers.get("x-middleware-rewrite")).toBeNull();
  });
});
