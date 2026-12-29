package com.booking.dto;

import com.booking.domain.enums.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public final class StaffDtos {
    private StaffDtos() {}

    public record CreateStaffRequest(
            UUID userId,
            @Email @Size(max = 255) String email,
            @Size(min = 8, max = 128) String password,
            UserRole role,
            @NotBlank @Size(max = 200) String displayName,
            Map<String, Object> workingHours
    ) {}

    public record UpdateStaffRequest(
            @Size(min = 1, max = 200) String displayName,
            Map<String, Object> workingHours,
            Boolean active
    ) {}

    public record StaffResponse(
            UUID id,
            UUID userId,
            String displayName,
            Map<String, Object> workingHours,
            boolean active,
            Instant createdAt,
            Instant updatedAt
    ) {}
}
