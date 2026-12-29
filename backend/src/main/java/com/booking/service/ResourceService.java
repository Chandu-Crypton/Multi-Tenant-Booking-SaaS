package com.booking.service;

import com.booking.domain.entity.AvailabilityRule;
import com.booking.domain.entity.Booking;
import com.booking.domain.entity.Resource;
import com.booking.domain.entity.ResourceStaff;
import com.booking.dto.ResourceDtos.AvailabilityRuleResponse;
import com.booking.dto.ResourceDtos.CreateAvailabilityRuleRequest;
import com.booking.dto.ResourceDtos.CreateResourceRequest;
import com.booking.dto.ResourceDtos.ResourceResponse;
import com.booking.dto.ResourceDtos.TimeSlotResponse;
import com.booking.dto.ResourceDtos.UpdateResourceRequest;
import com.booking.exception.ApiException;
import com.booking.repository.AvailabilityRuleRepository;
import com.booking.repository.BookingRepository;
import com.booking.repository.ResourceRepository;
import com.booking.repository.ResourceStaffRepository;
import com.booking.repository.StaffRepository;
import com.booking.tenant.TenantContext;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class ResourceService {

    private final ResourceRepository resourceRepository;
    private final ResourceStaffRepository resourceStaffRepository;
    private final StaffRepository staffRepository;
    private final AvailabilityRuleRepository availabilityRuleRepository;
    private final BookingRepository bookingRepository;

    public ResourceService(
            ResourceRepository resourceRepository,
            ResourceStaffRepository resourceStaffRepository,
            StaffRepository staffRepository,
            AvailabilityRuleRepository availabilityRuleRepository,
            BookingRepository bookingRepository
    ) {
        this.resourceRepository = resourceRepository;
        this.resourceStaffRepository = resourceStaffRepository;
        this.staffRepository = staffRepository;
        this.availabilityRuleRepository = availabilityRuleRepository;
        this.bookingRepository = bookingRepository;
    }

    @Transactional(readOnly = true)
    public List<ResourceResponse> listResources(boolean activeOnly) {
        List<Resource> resources = activeOnly
                ? resourceRepository.findByActiveTrueOrderByNameAsc()
                : resourceRepository.findAllByOrderByNameAsc();
        return resources.stream().map(this::toResponse).toList();
    }

    @Transactional
    public ResourceResponse createResource(CreateResourceRequest req) {
        UUID tenantId = TenantContext.requireTenantId();
        Resource resource = new Resource();
        resource.setTenantId(tenantId);
        resource.setName(req.name().trim());
        resource.setType(req.type());
        resource.setCapacity(req.capacity() != null ? req.capacity() : 1);
        resource.setDescription(req.description());
        resource.setActive(true);
        resource = resourceRepository.saveAndFlush(resource);

        if (req.staffIds() != null && !req.staffIds().isEmpty()) {
            assignStaff(resource.getId(), tenantId, req.staffIds());
        }
        return toResponse(resource);
    }

    @Transactional
    public ResourceResponse updateResource(UUID id, UpdateResourceRequest req) {
        UUID tenantId = TenantContext.requireTenantId();
        Resource resource = resourceRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Resource not found."));

        if (StringUtils.hasText(req.name())) {
            resource.setName(req.name().trim());
        }
        if (req.type() != null) {
            resource.setType(req.type());
        }
        if (req.capacity() != null) {
            resource.setCapacity(req.capacity());
        }
        if (req.description() != null) {
            resource.setDescription(req.description());
        }
        if (req.active() != null) {
            resource.setActive(req.active());
        }
        resource = resourceRepository.saveAndFlush(resource);

        if (req.staffIds() != null) {
            resourceStaffRepository.deleteByIdResourceId(resource.getId());
            if (!req.staffIds().isEmpty()) {
                assignStaff(resource.getId(), tenantId, req.staffIds());
            }
        }
        return toResponse(resource);
    }

    @Transactional(readOnly = true)
    public List<AvailabilityRuleResponse> listAvailabilityRules(UUID resourceId) {
        ensureResourceExists(resourceId);
        return availabilityRuleRepository.findByResourceIdOrderByDayOfWeekAscStartTimeAsc(resourceId)
                .stream()
                .map(ResourceService::toRuleResponse)
                .toList();
    }

    @Transactional
    public AvailabilityRuleResponse createAvailabilityRule(UUID resourceId, CreateAvailabilityRuleRequest req) {
        UUID tenantId = TenantContext.requireTenantId();
        ensureResourceExists(resourceId);

        if (!req.endTime().isAfter(req.startTime())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TIME_RANGE", "endTime must be after startTime.");
        }

        AvailabilityRule rule = new AvailabilityRule();
        rule.setTenantId(tenantId);
        rule.setResourceId(resourceId);
        rule.setDayOfWeek(req.dayOfWeek());
        rule.setStartTime(req.startTime());
        rule.setEndTime(req.endTime());
        rule.setSlotDurationMinutes(req.slotDurationMinutes() != null ? req.slotDurationMinutes() : 60);
        return toRuleResponse(availabilityRuleRepository.saveAndFlush(rule));
    }

    @Transactional(readOnly = true)
    public List<TimeSlotResponse> computeAvailableSlots(UUID resourceId, LocalDate date) {
        ensureResourceExists(resourceId);
        short isoDay = (short) date.getDayOfWeek().getValue();
        List<AvailabilityRule> rules = availabilityRuleRepository
                .findByResourceIdAndDayOfWeekOrderByStartTimeAsc(resourceId, isoDay);

        Instant dayStart = date.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant dayEnd = date.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        List<Booking> existing = bookingRepository.findActiveForResourceInWindow(resourceId, dayStart, dayEnd);

        List<TimeSlotResponse> slots = new ArrayList<>();
        if (rules.isEmpty()) {
            // Sensible default schedule (09:00-17:00 UTC, 60-min slots) when no custom rules exist yet
            generateSlots(slots, date, LocalTime.of(9, 0), LocalTime.of(17, 0), 60, existing);
        } else {
            for (AvailabilityRule rule : rules) {
                generateSlots(slots, date, rule.getStartTime(), rule.getEndTime(), rule.getSlotDurationMinutes(), existing);
            }
        }
        return slots;
    }

    private void generateSlots(
            List<TimeSlotResponse> target,
            LocalDate date,
            LocalTime startTime,
            LocalTime endTime,
            int slotMinutes,
            List<Booking> existingBookings
    ) {
        Instant cursor = date.atTime(startTime).toInstant(ZoneOffset.UTC);
        Instant windowEnd = date.atTime(endTime).toInstant(ZoneOffset.UTC);
        while (!cursor.plusSeconds(slotMinutes * 60L).isAfter(windowEnd)) {
            Instant slotEnd = cursor.plusSeconds(slotMinutes * 60L);
            Instant slotStart = cursor;
            boolean occupied = existingBookings.stream()
                    .anyMatch(b -> b.getStartAt().isBefore(slotEnd) && b.getEndAt().isAfter(slotStart));
            target.add(new TimeSlotResponse(slotStart, slotEnd, !occupied));
            cursor = slotEnd;
        }
    }

    private void assignStaff(UUID resourceId, UUID tenantId, List<UUID> staffIds) {
        for (UUID staffId : staffIds) {
            staffRepository.findById(staffId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "STAFF_NOT_FOUND", "Staff member not found: " + staffId));
            resourceStaffRepository.save(new ResourceStaff(resourceId, staffId, tenantId));
        }
    }

    private void ensureResourceExists(UUID resourceId) {
        if (!resourceRepository.existsById(resourceId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Resource not found.");
        }
    }

    private ResourceResponse toResponse(Resource resource) {
        List<UUID> staffIds = resourceStaffRepository.findByIdResourceId(resource.getId())
                .stream()
                .map(rs -> rs.getId().getStaffId())
                .toList();
        return new ResourceResponse(
                resource.getId(),
                resource.getName(),
                resource.getType(),
                resource.getCapacity(),
                resource.getDescription(),
                resource.isActive(),
                staffIds,
                resource.getCreatedAt(),
                resource.getUpdatedAt()
        );
    }

    private static AvailabilityRuleResponse toRuleResponse(AvailabilityRule rule) {
        return new AvailabilityRuleResponse(
                rule.getId(),
                rule.getResourceId(),
                rule.getDayOfWeek(),
                rule.getStartTime(),
                rule.getEndTime(),
                rule.getSlotDurationMinutes(),
                rule.getCreatedAt()
        );
    }
}
