package com.booking.domain.entity;

import com.booking.tenant.TenantAwareJpaTransactionManager;
import com.booking.tenant.TenantContext;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.Filter;

import java.util.UUID;

@Entity
@Table(name = "resource_staff")
@Filter(name = TenantAwareJpaTransactionManager.TENANT_FILTER_NAME, condition = "tenant_id = :tenantId")
public class ResourceStaff {

    @EmbeddedId
    private ResourceStaffId id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    public ResourceStaff() {}

    public ResourceStaff(UUID resourceId, UUID staffId, UUID tenantId) {
        this.id = new ResourceStaffId(resourceId, staffId);
        this.tenantId = tenantId;
    }

    @PrePersist
    void assignTenantIfMissing() {
        if (this.tenantId == null) {
            this.tenantId = TenantContext.requireTenantId();
        }
    }

    public ResourceStaffId getId() {
        return id;
    }

    public void setId(ResourceStaffId id) {
        this.id = id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public void setTenantId(UUID tenantId) {
        this.tenantId = tenantId;
    }
}
