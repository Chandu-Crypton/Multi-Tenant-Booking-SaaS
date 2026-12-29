package com.booking.dto;

import com.booking.domain.enums.TenantPlan;
import com.booking.domain.enums.TenantStatus;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class AuthDtos {
    private AuthDtos() {}

    public record RegisterTenantRequest(
            @NotBlank @Size(min = 2, max = 63)
            @Pattern(regexp = "^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$",
                    message = "Slug must be lowercase alphanumeric with optional hyphens")
            String tenantSlug,
            @NotBlank @Size(min = 2, max = 200) String tenantName,
            TenantPlan plan,
            @NotBlank @Size(min = 2, max = 200) String ownerName,
            @NotBlank @Email @Size(max = 255) String ownerEmail,
            @NotBlank @Size(min = 8, max = 128) String password
    ) {}

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password,
            String tenantSlug
    ) {}

    public record RefreshRequest(String refreshToken) {}

    public record UserSummary(
            UUID id,
            UUID tenantId,
            String tenantSlug,
            String email,
            String fullName,
            String role
    ) {}

    public record TenantSummary(
            UUID id,
            String slug,
            String name,
            TenantStatus status,
            TenantPlan plan,
            Instant createdAt
    ) {}

    public record AuthResponse(
            String accessToken,
            long expiresInSeconds,
            UserSummary user,
            TenantSummary tenant
    ) {}
}
