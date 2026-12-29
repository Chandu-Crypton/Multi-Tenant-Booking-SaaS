package com.booking.repository;

import com.booking.domain.entity.Staff;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StaffRepository extends JpaRepository<Staff, UUID> {
    List<Staff> findAllByOrderByDisplayNameAsc();
    Optional<Staff> findByUserId(UUID userId);
}
