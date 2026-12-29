package com.booking.service;

import com.booking.domain.entity.Tenant;
import com.booking.domain.enums.TenantStatus;
import com.booking.repository.TenantRepository;
import com.booking.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Scheduled job demonstrating explicit per-tenant context propagation:
 * iterates ACTIVE tenants and sets {@link TenantContext} per iteration before
 * calling a transactional service method bound to {@code REQUIRES_NEW}.
 */
@Component
public class BookingCompletionScheduler {

    private static final Logger log = LoggerFactory.getLogger(BookingCompletionScheduler.class);

    private final TenantRepository tenantRepository;
    private final BookingService bookingService;

    public BookingCompletionScheduler(TenantRepository tenantRepository, BookingService bookingService) {
        this.tenantRepository = tenantRepository;
        this.bookingService = bookingService;
    }

    @Scheduled(fixedDelayString = "${app.scheduler.booking-completion-interval-ms:60000}", initialDelay = 30000)
    public void autoCompleteExpiredBookings() {
        List<Tenant> activeTenants = tenantRepository.findByStatus(TenantStatus.ACTIVE);
        for (Tenant tenant : activeTenants) {
            try {
                TenantContext.runWithTenant(tenant.getId(), tenant.getSlug(), () -> {
                    int completed = bookingService.completePastConfirmedBookings();
                    if (completed > 0) {
                        log.info("Marked {} bookings COMPLETED for tenant={}", completed, tenant.getSlug());
                    }
                });
            } catch (Exception ex) {
                log.error("Failed scheduled booking completion for tenant={}", tenant.getSlug(), ex);
            }
        }
    }
}
