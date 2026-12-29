package com.booking.tenant;

import com.booking.exception.ApiException;
import org.springframework.http.HttpStatus;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;

/**
 * ThreadLocal holder for the currently active tenant.
 *
 * <p>Always clear in a finally block (or prefer {@link #runWithTenant} / {@link #callWithTenant})
 * to prevent tenant context leakage across pooled servlet, async, or scheduler threads.</p>
 */
public final class TenantContext {

    public record TenantInfo(UUID tenantId, String tenantSlug) {}

    private static final ThreadLocal<TenantInfo> CURRENT = new ThreadLocal<>();

    private TenantContext() {}

    public static void set(UUID tenantId, String tenantSlug) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenantId must not be null");
        }
        CURRENT.set(new TenantInfo(tenantId, tenantSlug));
    }

    public static void set(TenantInfo info) {
        if (info == null) {
            CURRENT.remove();
            return;
        }
        CURRENT.set(info);
    }

    public static Optional<TenantInfo> get() {
        return Optional.ofNullable(CURRENT.get());
    }

    public static UUID getTenantId() {
        TenantInfo info = CURRENT.get();
        return info != null ? info.tenantId() : null;
    }

    public static String getTenantSlug() {
        TenantInfo info = CURRENT.get();
        return info != null ? info.tenantSlug() : null;
    }

    public static boolean isSet() {
        return CURRENT.get() != null;
    }

    public static UUID requireTenantId() {
        UUID tenantId = getTenantId();
        if (tenantId == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "TENANT_CONTEXT_MISSING",
                    "Tenant context is required for this operation"
            );
        }
        return tenantId;
    }

    public static String requireTenantSlug() {
        String slug = getTenantSlug();
        if (slug == null || slug.isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "TENANT_CONTEXT_MISSING",
                    "Tenant slug is required for this operation"
            );
        }
        return slug;
    }

    public static void clear() {
        CURRENT.remove();
    }

    public static void runWithTenant(UUID tenantId, String slug, Runnable action) {
        TenantInfo previous = CURRENT.get();
        set(tenantId, slug);
        try {
            action.run();
        } finally {
            if (previous != null) {
                CURRENT.set(previous);
            } else {
                CURRENT.remove();
            }
        }
    }

    public static <T> T callWithTenant(UUID tenantId, String slug, Callable<T> action) throws Exception {
        TenantInfo previous = CURRENT.get();
        set(tenantId, slug);
        try {
            return action.call();
        } finally {
            if (previous != null) {
                CURRENT.set(previous);
            } else {
                CURRENT.remove();
            }
        }
    }
}
