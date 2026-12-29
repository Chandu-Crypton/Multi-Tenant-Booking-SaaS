package com.booking.domain.entity;

import com.booking.tenant.TenantAwareJpaTransactionManager;
import jakarta.persistence.Column;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import org.hibernate.annotations.FilterDef;
import org.hibernate.annotations.ParamDef;

import com.booking.tenant.TenantContext;

import java.util.UUID;

/**
 * Base class for every tenant-scoped entity with a surrogate UUID primary key.
 *
 * <p>Defines the global Hibernate {@code tenantFilter} applied to JPQL/HQL queries,
 * while PostgreSQL Row-Level Security (RLS) enforces {@code tenant_id} on all SQL
 * statements including primary-key lookups ({@code findById}).</p>
 */
@MappedSuperclass
@FilterDef(
        name = TenantAwareJpaTransactionManager.TENANT_FILTER_NAME,
        parameters = @ParamDef(name = TenantAwareJpaTransactionManager.TENANT_FILTER_PARAM, type = UUID.class)
)
public abstract class BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @PrePersist
    void assignTenantIfMissing() {
        if (this.tenantId == null) {
            this.tenantId = TenantContext.requireTenantId();
        }
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public void setTenantId(UUID tenantId) {
        this.tenantId = tenantId;
    }
}
