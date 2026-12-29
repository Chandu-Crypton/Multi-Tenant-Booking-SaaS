package com.booking.dto;

import com.booking.domain.enums.ResourceType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public final class ResourceDtos {
    private ResourceDtos() {}

    public record CreateResourceRequest(
            @NotBlank @Size(max = 200) String name,
            @NotNull ResourceType type,
            @Min(1) @Max(500) Integer capacity,
            @Size(max = 2000) String description,
            List<UUID> staffIds
    ) {}

    public record UpdateResourceRequest(
            @Size(min = 1, max = 200) String name,
            ResourceType type,
            @Min(1) @Max(500) Integer capacity,
            @Size(max = 2000) String description,
            Boolean active,
            List<UUID> staffIds
    ) {}

    public record ResourceResponse(
            UUID id,
            String name,
            ResourceType type,
            int capacity,
            String description,
            boolean active,
            List<UUID> staffIds,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record CreateAvailabilityRuleRequest(
            @NotNull @Min(1) @Max(7) Short dayOfWeek,
            @NotNull LocalTime startTime,
            @NotNull LocalTime endTime,
            @Min(15) @Max(480) Integer slotDurationMinutes
    ) {}

    public record AvailabilityRuleResponse(
            UUID id,
            UUID resourceId,
            short dayOfWeek,
            LocalTime startTime,
            LocalTime endTime,
            int slotDurationMinutes,
            Instant createdAt
    ) {}

    public record TimeSlotResponse(
            Instant startAt,
            Instant endAt,
            boolean available
    ) {}
}
