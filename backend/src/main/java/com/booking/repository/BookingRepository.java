package com.booking.repository;

import com.booking.domain.entity.Booking;
import com.booking.domain.enums.BookingStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface BookingRepository extends JpaRepository<Booking, UUID> {

    @Query("""
            SELECT b FROM Booking b
            WHERE b.startAt >= :from AND b.startAt < :to
            ORDER BY b.startAt ASC
            """)
    List<Booking> findInRange(@Param("from") Instant from, @Param("to") Instant to);

    @Query("""
            SELECT b FROM Booking b
            WHERE b.resourceId = :resourceId
              AND b.status <> com.booking.domain.enums.BookingStatus.CANCELLED
              AND b.startAt < :endAt
              AND b.endAt > :startAt
            """)
    List<Booking> findOverlappingActive(
            @Param("resourceId") UUID resourceId,
            @Param("startAt") Instant startAt,
            @Param("endAt") Instant endAt
    );

    @Query("""
            SELECT b FROM Booking b
            WHERE b.resourceId = :resourceId
              AND b.startAt >= :dayStart
              AND b.startAt < :dayEnd
              AND b.status <> com.booking.domain.enums.BookingStatus.CANCELLED
            ORDER BY b.startAt ASC
            """)
    List<Booking> findActiveForResourceInWindow(
            @Param("resourceId") UUID resourceId,
            @Param("dayStart") Instant dayStart,
            @Param("dayEnd") Instant dayEnd
    );

    List<Booking> findByStatusAndEndAtBefore(BookingStatus status, Instant cutoff);
}
