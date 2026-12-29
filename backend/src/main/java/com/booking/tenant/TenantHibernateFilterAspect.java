package com.booking.tenant;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.hibernate.Session;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Defense-in-depth safeguard that ensures the Hibernate {@code tenantFilter}
 * is enabled (with the current {@link TenantContext} tenantId) right before
 * any Spring Data repository or tenant-scoped service method runs.
 */
@Aspect
@Component
public class TenantHibernateFilterAspect {

    @PersistenceContext
    private EntityManager entityManager;

    @Before("execution(* com.booking.repository..*(..)) && !target(com.booking.repository.TenantRepository)")
    public void ensureTenantFilter() {
        UUID tenantId = TenantContext.getTenantId();
        if (entityManager == null || !entityManager.isOpen()) {
            return;
        }
        Session session = entityManager.unwrap(Session.class);
        if (tenantId != null) {
            session.enableFilter(TenantAwareJpaTransactionManager.TENANT_FILTER_NAME)
                    .setParameter(TenantAwareJpaTransactionManager.TENANT_FILTER_PARAM, tenantId);
        }
    }
}
