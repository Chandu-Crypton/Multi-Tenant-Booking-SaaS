package com.booking.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Embeddable
public class ResourceStaffId implements Serializable {

    @Column(name = "resource_id", nullable = false)
    private UUID resourceId;

    @Column(name = "staff_id", nullable = false)
    private UUID staffId;

    public ResourceStaffId() {}

    public ResourceStaffId(UUID resourceId, UUID staffId) {
        this.resourceId = resourceId;
        this.staffId = staffId;
    }

    public UUID getResourceId() {
        return resourceId;
    }

    public void setResourceId(UUID resourceId) {
        this.resourceId = resourceId;
    }

    public UUID getStaffId() {
        return staffId;
    }

    public void setStaffId(UUID staffId) {
        this.staffId = staffId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ResourceStaffId that)) return false;
        return Objects.equals(resourceId, that.resourceId) && Objects.equals(staffId, that.staffId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(resourceId, staffId);
    }
}
