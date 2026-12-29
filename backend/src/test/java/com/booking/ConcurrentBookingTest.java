package com.booking;

import com.booking.domain.enums.ResourceType;
import com.booking.domain.enums.TenantPlan;
import com.booking.dto.AuthDtos.AuthResponse;
import com.booking.dto.AuthDtos.RegisterTenantRequest;
import com.booking.dto.BookingDtos.CreateBookingRequest;
import com.booking.dto.ResourceDtos.CreateResourceRequest;
import com.booking.dto.ResourceDtos.ResourceResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Fires two concurrent HTTP POST /api/v1/bookings requests for the exact same
 * (tenant, resource, start_at) slot against real PostgreSQL 15.
 * Exactly one must succeed (201 Created) and the other must receive 409 Conflict.
 */
class ConcurrentBookingTest extends AbstractIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private DataSource dataSource;

    @Test
    void twoConcurrentBookingsForSameSlotProduceOneCreatedAndOneConflict() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String slug = "race-" + suffix;

        var registerReq = new RegisterTenantRequest(
                slug, "Race Corp", TenantPlan.PRO, "Race Owner", "owner@race.io", "StrongPass123!"
        );
        ResponseEntity<AuthResponse> regResp = restTemplate.postForEntity(
                "/api/v1/auth/register-tenant", registerReq, AuthResponse.class
        );
        assertThat(regResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        AuthResponse auth = regResp.getBody();
        assertThat(auth).isNotNull();

        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Tenant-Slug", slug);
        headers.setBearerAuth(auth.accessToken());

        var resourceReq = new CreateResourceRequest("Studio 1", ResourceType.ROOM, 4, "Main studio", List.of());
        ResponseEntity<ResourceResponse> resResp = restTemplate.exchange(
                "/api/v1/resources",
                HttpMethod.POST,
                new HttpEntity<>(resourceReq, headers),
                ResourceResponse.class
        );
        assertThat(resResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID resourceId = resResp.getBody().id();

        Instant slotStart = Instant.now().plus(5, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
        Instant slotEnd = slotStart.plus(1, ChronoUnit.HOURS);
        var bookingReq = new CreateBookingRequest(resourceId, null, auth.user().id(), slotStart, slotEnd, "Concurrent test");

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> f1 = pool.submit(() -> {
                ready.countDown();
                go.await(5, TimeUnit.SECONDS);
                ResponseEntity<String> r = restTemplate.exchange(
                        "/api/v1/bookings", HttpMethod.POST, new HttpEntity<>(bookingReq, headers), String.class
                );
                return r.getStatusCode().value();
            });
            Future<Integer> f2 = pool.submit(() -> {
                ready.countDown();
                go.await(5, TimeUnit.SECONDS);
                ResponseEntity<String> r = restTemplate.exchange(
                        "/api/v1/bookings", HttpMethod.POST, new HttpEntity<>(bookingReq, headers), String.class
                );
                return r.getStatusCode().value();
            });

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            List<Integer> statuses = List.of(f1.get(15, TimeUnit.SECONDS), f2.get(15, TimeUnit.SECONDS));
            assertThat(statuses).containsExactlyInAnyOrder(HttpStatus.CREATED.value(), HttpStatus.CONFLICT.value());
        } finally {
            pool.shutdownNow();
        }

        // Verify strictly one row exists in PostgreSQL under RLS
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement setTenant = conn.prepareStatement("SELECT set_config('app.tenant_id', ?, true)")) {
                setTenant.setString(1, auth.tenant().id().toString());
                setTenant.execute();
            }
            try (PreparedStatement count = conn.prepareStatement(
                    "SELECT COUNT(*) FROM bookings WHERE resource_id = ? AND start_at = ?")) {
                count.setObject(1, resourceId);
                count.setObject(2, java.sql.Timestamp.from(slotStart));
                try (ResultSet rs = count.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getLong(1)).isEqualTo(1L);
                }
            }
            conn.rollback();
        }
    }
}
