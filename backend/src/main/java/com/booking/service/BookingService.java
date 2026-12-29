package com.booking.service;

import com.booking.domain.entity.Booking;
import com.booking.domain.entity.User;
import com.booking.domain.enums.BookingStatus;
import com.booking.domain.enums.UserRole;
import com.booking.dto.BookingDtos.BookingResponse;
import com.booking.dto.BookingDtos.CreateBookingRequest;
import com.booking.dto.BookingDtos.PublicCreateBookingRequest;
import com.booking.exception.ApiException;
import com.booking.repository.BookingRepository;
import com.booking.repository.ResourceRepository;
import com.booking.repository.StaffRepository;
import com.booking.repository.UserRepository;
import com.booking.tenant.TenantContext;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class BookingService {

    private final BookingRepository bookingRepository;
    private final ResourceRepository resourceRepository;
    private final StaffRepository staffRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final BookingNotificationService notificationService;

    public BookingService(
            BookingRepository bookingRepository,
            ResourceRepository resourceRepository,
            StaffRepository staffRepository,
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            BookingNotificationService notificationService
    ) {
        this.bookingRepository = bookingRepository;
        this.resourceRepository = resourceRepository;
        this.staffRepository = staffRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.notificationService = notificationService;
    }

    @Transactional(readOnly = true)
    public List<BookingResponse> listBookings(Instant from, Instant to) {
        Instant effectiveFrom = from != null ? from : Instant.now().minusSeconds(86400L * 30);
        Instant effectiveTo = to != null ? to : Instant.now().plusSeconds(86400L * 90);
        if (!effectiveTo.isAfter(effectiveFrom)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DATE_RANGE", "'to' must be after 'from'.");
        }
        return bookingRepository.findInRange(effectiveFrom, effectiveTo).stream()
                .map(BookingService::toResponse)
                .toList();
    }

    @Transactional
    public BookingResponse createBooking(CreateBookingRequest req, UUID actorUserId) {
        UUID clientId = req.clientId() != null ? req.clientId() : actorUserId;
        Booking booking = persistBooking(req.resourceId(), req.staffId(), clientId, req.startAt(), req.endAt(), req.notes());
        notificationService.sendBookingConfirmation(booking.getId(), booking.getResourceId());
        return toResponse(booking);
    }

    @Transactional
    public BookingResponse createPublicBooking(PublicCreateBookingRequest req) {
        UUID tenantId = TenantContext.requireTenantId();
        String email = req.clientEmail().trim().toLowerCase(Locale.ROOT);
        User client = userRepository.findByEmailIgnoreCase(email).orElseGet(() -> {
            User u = new User();
            u.setTenantId(tenantId);
            u.setEmail(email);
            u.setFullName(req.clientName().trim());
            // Random unguessable password hash for guest-created client profiles
            u.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
            u.setRole(UserRole.CLIENT);
            return userRepository.saveAndFlush(u);
        });

        Booking booking = persistBooking(req.resourceId(), req.staffId(), client.getId(), req.startAt(), req.endAt(), req.notes());
        notificationService.sendBookingConfirmation(booking.getId(), booking.getResourceId());
        return toResponse(booking);
    }

    @Transactional
    public BookingResponse cancelBooking(UUID bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "BOOKING_NOT_FOUND", "Booking not found."));
        if (booking.getStatus() == BookingStatus.CANCELLED) {
            return toResponse(booking);
        }
        if (booking.getStatus() == BookingStatus.COMPLETED) {
            throw new ApiException(HttpStatus.CONFLICT, "BOOKING_COMPLETED", "Completed bookings cannot be cancelled.");
        }
        booking.setStatus(BookingStatus.CANCELLED);
        return toResponse(bookingRepository.saveAndFlush(booking));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int completePastConfirmedBookings() {
        List<Booking> due = bookingRepository.findByStatusAndEndAtBefore(BookingStatus.CONFIRMED, Instant.now());
        for (Booking booking : due) {
            booking.setStatus(BookingStatus.COMPLETED);
        }
        if (!due.isEmpty()) {
            bookingRepository.saveAllAndFlush(due);
        }
        return due.size();
    }

    private Booking persistBooking(
            UUID resourceId,
            UUID staffId,
            UUID clientId,
            Instant startAt,
            Instant endAt,
            String notes
    ) {
        UUID tenantId = TenantContext.requireTenantId();

        if (!endAt.isAfter(startAt)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TIME_RANGE", "endAt must be after startAt.");
        }

        if (!resourceRepository.existsById(resourceId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Resource not found in this workspace.");
        }
        if (staffId != null && !staffRepository.existsById(staffId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "STAFF_NOT_FOUND", "Staff member not found in this workspace.");
        }
        if (clientId == null || !userRepository.existsById(clientId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "CLIENT_NOT_FOUND", "Client not found in this workspace.");
        }

        // Secondary application-layer overlap check for variable-duration bookings.
        // Note: Primary race-condition guard is DB UNIQUE(tenant_id, resource_id, start_at),
        // mapped to HTTP 409 Conflict by GlobalExceptionHandler.
        List<Booking> overlapping = bookingRepository.findOverlappingActive(resourceId, startAt, endAt);
        if (!overlapping.isEmpty()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "BOOKING_CONFLICT",
                    "This resource is already booked during the requested time window."
            );
        }

        Booking booking = new Booking();
        booking.setTenantId(tenantId);
        booking.setResourceId(resourceId);
        booking.setStaffId(staffId);
        booking.setClientId(clientId);
        booking.setStartAt(startAt);
        booking.setEndAt(endAt);
        booking.setStatus(BookingStatus.CONFIRMED);
        booking.setNotes(notes);
        return bookingRepository.saveAndFlush(booking);
    }

    public static BookingResponse toResponse(Booking b) {
        return new BookingResponse(
                b.getId(),
                b.getResourceId(),
                b.getStaffId(),
                b.getClientId(),
                b.getStartAt(),
                b.getEndAt(),
                b.getStatus(),
                b.getNotes(),
                b.getVersion(),
                b.getCreatedAt(),
                b.getUpdatedAt()
        );
    }
}
