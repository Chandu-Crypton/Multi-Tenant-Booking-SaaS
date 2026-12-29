package com.booking;

import com.booking.service.BookingNotificationService;
import com.booking.service.BookingNotificationService.AsyncTenantSnapshot;
import com.booking.tenant.TenantContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies that {@link com.booking.tenant.TenantContextTaskDecorator} propagates
 * {@link TenantContext} cleanly into {@code @Async} worker threads without leaking
 * across tenants or leaving context behind on the calling thread.
 */
class AsyncTenantContextTest extends AbstractIntegrationTest {

    @Autowired
    private BookingNotificationService notificationService;

    @Test
    void asyncMethodReceivesCorrectTenantContextOnWorkerThread() throws Exception {
        UUID tenantAId = UUID.randomUUID();
        UUID tenantBId = UUID.randomUUID();
        String callerThread = Thread.currentThread().getName();

        CompletableFuture<AsyncTenantSnapshot> futureA = TenantContext.callWithTenant(
                tenantAId, "alpha", notificationService::captureTenantContextAsync
        );
        CompletableFuture<AsyncTenantSnapshot> futureB = TenantContext.callWithTenant(
                tenantBId, "beta", notificationService::captureTenantContextAsync
        );

        // Caller thread context must be cleared immediately after callWithTenant returns
        assertThat(TenantContext.getTenantId()).isNull();

        AsyncTenantSnapshot snapA = futureA.get(5, TimeUnit.SECONDS);
        AsyncTenantSnapshot snapB = futureB.get(5, TimeUnit.SECONDS);

        assertThat(snapA.tenantId()).isEqualTo(tenantAId);
        assertThat(snapA.tenantSlug()).isEqualTo("alpha");
        assertThat(snapA.threadName()).isNotEqualTo(callerThread).startsWith("booking-async-");

        assertThat(snapB.tenantId()).isEqualTo(tenantBId);
        assertThat(snapB.tenantSlug()).isEqualTo("beta");
        assertThat(snapB.threadName()).isNotEqualTo(callerThread).startsWith("booking-async-");
    }

    @Test
    void asyncMethodSeesNullTenantWhenInvokedWithoutTenantContext() throws Exception {
        TenantContext.clear();
        AsyncTenantSnapshot snapshot = notificationService.captureTenantContextAsync().get(5, TimeUnit.SECONDS);
        assertThat(snapshot.tenantId()).isNull();
        assertThat(snapshot.tenantSlug()).isNull();
    }
}
