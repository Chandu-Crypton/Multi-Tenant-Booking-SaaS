package com.booking.service;

import com.booking.domain.entity.Staff;
import com.booking.domain.entity.User;
import com.booking.domain.enums.UserRole;
import com.booking.dto.StaffDtos.CreateStaffRequest;
import com.booking.dto.StaffDtos.StaffResponse;
import com.booking.dto.StaffDtos.UpdateStaffRequest;
import com.booking.exception.ApiException;
import com.booking.repository.StaffRepository;
import com.booking.repository.UserRepository;
import com.booking.tenant.TenantContext;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class StaffService {

    private final StaffRepository staffRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public StaffService(
            StaffRepository staffRepository,
            UserRepository userRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.staffRepository = staffRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public List<StaffResponse> listStaff() {
        return staffRepository.findAllByOrderByDisplayNameAsc().stream()
                .map(StaffService::toResponse)
                .toList();
    }

    @Transactional
    public StaffResponse createStaff(CreateStaffRequest req) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId;

        if (req.userId() != null) {
            User existing = userRepository.findById(req.userId())
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found in this workspace."));
            userId = existing.getId();
        } else {
            if (!StringUtils.hasText(req.email()) || !StringUtils.hasText(req.password())) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "USER_DETAILS_REQUIRED",
                        "Provide either an existing userId or both email and password to create a staff member."
                );
            }
            UserRole role = req.role() != null ? req.role() : UserRole.STAFF;
            if (role == UserRole.CLIENT) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ROLE", "Staff members cannot have the CLIENT role.");
            }
            User user = new User();
            user.setTenantId(tenantId);
            user.setEmail(req.email().trim().toLowerCase(Locale.ROOT));
            user.setFullName(req.displayName().trim());
            user.setPasswordHash(passwordEncoder.encode(req.password()));
            user.setRole(role);
            user = userRepository.saveAndFlush(user);
            userId = user.getId();
        }

        Staff staff = new Staff();
        staff.setTenantId(tenantId);
        staff.setUserId(userId);
        staff.setDisplayName(req.displayName().trim());
        staff.setWorkingHours(req.workingHours() != null ? req.workingHours() : Map.of());
        staff.setActive(true);
        return toResponse(staffRepository.saveAndFlush(staff));
    }

    @Transactional
    public StaffResponse updateStaff(UUID id, UpdateStaffRequest req) {
        Staff staff = staffRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "STAFF_NOT_FOUND", "Staff member not found."));
        if (StringUtils.hasText(req.displayName())) {
            staff.setDisplayName(req.displayName().trim());
        }
        if (req.workingHours() != null) {
            staff.setWorkingHours(req.workingHours());
        }
        if (req.active() != null) {
            staff.setActive(req.active());
        }
        return toResponse(staffRepository.saveAndFlush(staff));
    }

    private static StaffResponse toResponse(Staff staff) {
        return new StaffResponse(
                staff.getId(),
                staff.getUserId(),
                staff.getDisplayName(),
                staff.getWorkingHours(),
                staff.isActive(),
                staff.getCreatedAt(),
                staff.getUpdatedAt()
        );
    }
}
