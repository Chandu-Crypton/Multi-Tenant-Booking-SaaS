package com.booking.service;

import com.booking.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Handles asynchronous post-booking side effects (emails, webhooks, audit logs).
 * Because {@link com.booking.config.AsyncConfig} wires {@link com.booking.tenant.TenantContextTaskDecorator},
 * {@link TenantContext} is guaranteed to be propagated into the async worker thread.
 */
@Service
public class BookingNotificationService {

    private static final Logger log = LoggerFactory.getLogger(BookingNotificationService.class);

    public record AsyncTenantSnapshot(UUID tenantId, String tenantSlug, String threadName) {}

    @Async("taskExecutor")
    public CompletableFuture<AsyncTenantSnapshot> captureTenantContextAsync() {
        AsyncTenantSnapshot snapshot = new AsyncTenantSnapshot(
                TenantContext.getTenantId(),
                TenantContext.getTenantSlug(),
                Thread.currentThread().getName()
        );
        return CompletableFuture.completedFuture(snapshot);
    }

    @Async("taskExecutor")
    public void sendBookingConfirmation(UUID bookingId, UUID resourceId) {
        UUID tenantId = TenantContext.getTenantId();
        String tenantSlug = TenantContext.getTenantSlug();
        log.info(
                "Dispatching booking confirmation async [tenantId={}, tenantSlug={}, bookingId={}, resourceId={}, thread={}]",
                tenantId,
                tenantSlug,
                bookingId,
                resourceId,
                Thread.currentThread().getName()
        );
    }
}
