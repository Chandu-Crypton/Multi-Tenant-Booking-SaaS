package com.booking.security;

import com.booking.domain.enums.UserRole;

import java.util.UUID;

public record AuthPrincipal(
        UUID userId,
        UUID tenantId,
        String tenantSlug,
        String email,
        UserRole role
) {}
