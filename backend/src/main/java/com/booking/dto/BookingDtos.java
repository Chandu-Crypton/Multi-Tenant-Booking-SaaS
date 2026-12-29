package com.booking.dto;

import com.booking.domain.enums.BookingStatus;
import com.booking.domain.enums.TenantStatus;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class BookingDtos {
    private BookingDtos() {}

    public record CreateBookingRequest(
            @NotNull UUID resourceId,
            UUID staffId,
            UUID clientId,
            @NotNull Instant startAt,
            @NotNull Instant endAt,
            @Size(max = 1000) String notes
    ) {}

    public record PublicCreateBookingRequest(
            @NotNull UUID resourceId,
            UUID staffId,
            @NotBlank @Size(max = 200) String clientName,
            @NotBlank @Email @Size(max = 255) String clientEmail,
            @NotNull Instant startAt,
            @NotNull Instant endAt,
            @Size(max = 1000) String notes
    ) {}

    public record BookingResponse(
            UUID id,
            UUID resourceId,
            UUID staffId,
            UUID clientId,
            Instant startAt,
            Instant endAt,
            BookingStatus status,
            String notes,
            Long version,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record UpdateTenantStatusRequest(
            @NotNull TenantStatus status
    ) {}
}
