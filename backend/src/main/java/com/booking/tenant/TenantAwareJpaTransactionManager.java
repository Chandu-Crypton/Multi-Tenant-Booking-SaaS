package com.booking.tenant;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.Session;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.SQLException;
import java.util.UUID;

/**
 * Custom {@link JpaTransactionManager} that enforces BOTH tenant isolation layers
 * at the exact start of every database transaction:
 * <ol>
 *   <li>DB layer: {@code SELECT set_config('app.tenant_id', :tenantId, true)} for PostgreSQL RLS.</li>
 *   <li>App layer: enables Hibernate {@code tenantFilter} with {@code tenantId} on the {@link Session}.</li>
 * </ol>
 *
 * <p>Because {@code is_local = true} is used, PostgreSQL automatically clears
 * {@code app.tenant_id} at COMMIT/ROLLBACK before the connection returns to HikariCP.</p>
 */
public class TenantAwareJpaTransactionManager extends JpaTransactionManager {

    public static final String TENANT_FILTER_NAME = "tenantFilter";
    public static final String TENANT_FILTER_PARAM = "tenantId";

    public TenantAwareJpaTransactionManager(EntityManagerFactory entityManagerFactory) {
        super(entityManagerFactory);
    }

    @Override
    protected void doBegin(Object transaction, TransactionDefinition definition) {
        super.doBegin(transaction, definition);

        EntityManagerFactory emf = getEntityManagerFactory();
        if (emf == null) {
            return;
        }
        EntityManagerHolder emHolder = (EntityManagerHolder) TransactionSynchronizationManager.getResource(emf);
        if (emHolder == null) {
            return;
        }
        EntityManager em = emHolder.getEntityManager();
        Session session = em.unwrap(Session.class);

        UUID tenantId = TenantContext.getTenantId();
        session.doWork(connection -> {
            try {
                TenantAwareDataSource.applyTenantSetting(connection);
            } catch (SQLException ex) {
                throw new IllegalStateException("Failed to apply PostgreSQL RLS tenant context", ex);
            }
        });

        if (tenantId != null) {
            session.enableFilter(TENANT_FILTER_NAME)
                    .setParameter(TENANT_FILTER_PARAM, tenantId);
        } else {
            session.disableFilter(TENANT_FILTER_NAME);
        }
    }
}
