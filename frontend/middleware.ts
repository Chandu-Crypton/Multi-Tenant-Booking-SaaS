import { NextRequest, NextResponse } from "next/server";

const SLUG_PATTERN = /^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/;
const RESERVED_SUBDOMAINS = new Set(["www", "api", "app", "admin"]);
const TENANT_ROUTES = new Set(["dashboard", "staff", "resources", "bookings", "book"]);

export function extractTenantSlug(host: string | null, searchParams: URLSearchParams): string | null {
  const rootDomain = (process.env.NEXT_PUBLIC_ROOT_DOMAIN || "localhost").toLowerCase();

  if (host) {
    const cleanHost = host.split(",")[0].trim().toLowerCase().split(":")[0];
    if (cleanHost !== "localhost" && cleanHost !== "127.0.0.1" && !/^\d+\.\d+\.\d+\.\d+$/.test(cleanHost)) {
      const rootSuffix = `.${rootDomain}`;
      if (cleanHost.endsWith(rootSuffix)) {
        const sub = cleanHost.slice(0, -rootSuffix.length);
        const label = sub.includes(".") ? sub.split(".").pop() || "" : sub;
        if (label && !RESERVED_SUBDOMAINS.has(label) && SLUG_PATTERN.test(label)) {
          return label;
        }
      } else {
        const parts = cleanHost.split(".");
        if (parts.length >= 3 && !RESERVED_SUBDOMAINS.has(parts[0]) && SLUG_PATTERN.test(parts[0])) {
          return parts[0];
        }
      }
    }
  }

  // Localhost fallback: ?tenant=acme
  const queryTenant = searchParams.get("tenant")?.trim().toLowerCase();
  if (queryTenant && SLUG_PATTERN.test(queryTenant)) {
    return queryTenant;
  }

  return null;
}

export function middleware(request: NextRequest) {
  const { pathname, searchParams } = request.nextUrl;

  // Skip internal Next.js assets and API proxy routes
  if (
    pathname.startsWith("/_next") ||
    pathname.startsWith("/api") ||
    pathname === "/favicon.ico" ||
    pathname === "/robots.txt"
  ) {
    return NextResponse.next();
  }

  const host = request.headers.get("x-forwarded-host") || request.headers.get("host");
  const tenantSlug = extractTenantSlug(host, searchParams);

  const requestHeaders = new Headers(request.headers);
  if (tenantSlug) {
    requestHeaders.set("x-tenant-slug", tenantSlug);
  }

  // Rewrite tenant-scoped paths (e.g., acme.localhost:3000/book -> /t/acme/book)
  if (tenantSlug && !pathname.startsWith("/t/") && pathname !== "/login" && pathname !== "/register") {
    const firstSegment = pathname.split("/").filter(Boolean)[0] || "";
    if (pathname === "/") {
      const rewriteUrl = request.nextUrl.clone();
      rewriteUrl.pathname = `/t/${tenantSlug}/book`;
      const res = NextResponse.rewrite(rewriteUrl, { request: { headers: requestHeaders } });
      res.headers.set("x-tenant-slug", tenantSlug);
      return res;
    }
    if (TENANT_ROUTES.has(firstSegment)) {
      const rewriteUrl = request.nextUrl.clone();
      rewriteUrl.pathname = `/t/${tenantSlug}${pathname}`;
      const res = NextResponse.rewrite(rewriteUrl, { request: { headers: requestHeaders } });
      res.headers.set("x-tenant-slug", tenantSlug);
      return res;
    }
  }

  // If already on /t/[slug]/..., ensure x-tenant-slug header matches path segment
  if (pathname.startsWith("/t/")) {
    const pathSlug = pathname.split("/")[2]?.toLowerCase();
    if (pathSlug && SLUG_PATTERN.test(pathSlug)) {
      requestHeaders.set("x-tenant-slug", pathSlug);
      const res = NextResponse.next({ request: { headers: requestHeaders } });
      res.headers.set("x-tenant-slug", pathSlug);
      return res;
    }
  }

  const res = NextResponse.next({ request: { headers: requestHeaders } });
  if (tenantSlug) {
    res.headers.set("x-tenant-slug", tenantSlug);
  }
  return res;
}

export const config = {
  matcher: ["/((?!_next/static|_next/image|favicon.ico).*)"],
};
