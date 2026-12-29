package com.booking.tenant;

import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;

import java.util.Map;

/**
 * Propagates {@link TenantContext} and logging MDC from the submitting thread
 * into @Async worker threads, then clears both when the task completes.
 */
public class TenantContextTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(Runnable runnable) {
        TenantContext.TenantInfo capturedTenant = TenantContext.get().orElse(null);
        Map<String, String> capturedMdc = MDC.getCopyOfContextMap();

        return () -> {
            TenantContext.TenantInfo previousTenant = TenantContext.get().orElse(null);
            Map<String, String> previousMdc = MDC.getCopyOfContextMap();
            try {
                if (capturedTenant != null) {
                    TenantContext.set(capturedTenant);
                } else {
                    TenantContext.clear();
                }

                if (capturedMdc != null) {
                    MDC.setContextMap(capturedMdc);
                } else {
                    MDC.clear();
                }

                runnable.run();
            } finally {
                if (previousTenant != null) {
                    TenantContext.set(previousTenant);
                } else {
                    TenantContext.clear();
                }

                if (previousMdc != null) {
                    MDC.setContextMap(previousMdc);
                } else {
                    MDC.clear();
                }
            }
        };
    }
}
