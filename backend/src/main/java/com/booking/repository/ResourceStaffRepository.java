package com.booking.repository;

import com.booking.domain.entity.ResourceStaff;
import com.booking.domain.entity.ResourceStaffId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ResourceStaffRepository extends JpaRepository<ResourceStaff, ResourceStaffId> {
    List<ResourceStaff> findByIdResourceId(UUID resourceId);
    List<ResourceStaff> findByIdStaffId(UUID staffId);
    void deleteByIdResourceId(UUID resourceId);
}
