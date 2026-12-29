package com.booking.controller;

import com.booking.dto.BookingDtos.BookingResponse;
import com.booking.dto.BookingDtos.PublicCreateBookingRequest;
import com.booking.dto.ResourceDtos.ResourceResponse;
import com.booking.dto.ResourceDtos.TimeSlotResponse;
import com.booking.service.BookingService;
import com.booking.service.ResourceService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Unauthenticated client-facing booking endpoints.
 * {@link com.booking.tenant.TenantResolutionFilter} resolves {@code {tenantSlug}}
 * and populates {@link com.booking.tenant.TenantContext} before these handlers run.
 */
@RestController
@RequestMapping("/api/v1/public/{tenantSlug}")
public class PublicController {

    private final ResourceService resourceService;
    private final BookingService bookingService;

    public PublicController(ResourceService resourceService, BookingService bookingService) {
        this.resourceService = resourceService;
        this.bookingService = bookingService;
    }

    @GetMapping("/resources")
    public ResponseEntity<List<ResourceResponse>> listResources(@PathVariable String tenantSlug) {
        return ResponseEntity.ok(resourceService.listResources(true));
    }

    @GetMapping("/availability")
    public ResponseEntity<List<TimeSlotResponse>> getAvailability(
            @PathVariable String tenantSlug,
            @RequestParam UUID resourceId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        return ResponseEntity.ok(resourceService.computeAvailableSlots(resourceId, date));
    }

    @PostMapping("/bookings")
    public ResponseEntity<BookingResponse> createBooking(
            @PathVariable String tenantSlug,
            @Valid @RequestBody PublicCreateBookingRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(bookingService.createPublicBooking(request));
    }
}
