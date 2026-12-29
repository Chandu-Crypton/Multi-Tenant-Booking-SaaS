package com.booking;

import com.booking.domain.entity.Booking;
import com.booking.dto.AuthDtos.AuthResponse;
import com.booking.dto.AuthDtos.RegisterTenantRequest;
import com.booking.dto.BookingDtos.BookingResponse;
import com.booking.dto.BookingDtos.CreateBookingRequest;
import com.booking.dto.ResourceDtos.CreateResourceRequest;
import com.booking.dto.ResourceDtos.ResourceResponse;
import com.booking.domain.enums.ResourceType;
import com.booking.domain.enums.TenantPlan;
import com.booking.repository.BookingRepository;
import com.booking.tenant.TenantContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Proves defense-in-depth tenant isolation across BOTH layers:
 * 1. Application layer: REST API + Hibernate {@code tenantFilter} (including {@code findById}).
 * 2. Database layer: Raw JDBC SQL executed as {@code booking_app} under PostgreSQL RLS.
 */
class TenantIsolationTest extends AbstractIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void tenantACannotReadTenantBBookingsViaApiFilterOrRawRlsSql() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        AuthResponse tenantA = registerTenant("iso-a-" + suffix, "Tenant A", "owner-a@example.com");
        AuthResponse tenantB = registerTenant("iso-b-" + suffix, "Tenant B", "owner-b@example.com");

        ResourceResponse resourceB = createResource(tenantB.tenant().slug(), tenantB.accessToken(), "Boardroom B");
        Instant start = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
        Instant end = start.plus(1, ChronoUnit.HOURS);
        BookingResponse bookingB = createBooking(
                tenantB.tenant().slug(),
                tenantB.accessToken(),
                resourceB.id(),
                tenantB.user().id(),
                start,
                end
        );

        // 1a. REST API isolation: Tenant A listing bookings must NOT see Tenant B's booking
        HttpHeaders headersA = authHeaders(tenantA.tenant().slug(), tenantA.accessToken());
        ResponseEntity<List<BookingResponse>> listRespA = restTemplate.exchange(
                "/api/v1/bookings?from=" + start.minus(1, ChronoUnit.DAYS) + "&to=" + end.plus(1, ChronoUnit.DAYS),
                HttpMethod.GET,
                new HttpEntity<>(headersA),
                new ParameterizedTypeReference<>() {}
        );
        assertThat(listRespA.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(listRespA.getBody()).isNotNull();
        assertThat(listRespA.getBody()).noneMatch(b -> b.id().equals(bookingB.id()));

        // 1b. Hibernate @Filter (applyToLoadByKey = true) isolation: findById under Tenant A returns empty
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        Boolean visibleToA = TenantContext.callWithTenant(
                tenantA.tenant().id(),
                tenantA.tenant().slug(),
                () -> tx.execute(status -> bookingRepository.findById(bookingB.id()).isPresent())
        );
        assertThat(visibleToA).isFalse();

        // 1c. Sanity check: Tenant B CAN find its own booking
        Booking foundByB = TenantContext.callWithTenant(
                tenantB.tenant().id(),
                tenantB.tenant().slug(),
                () -> tx.execute(status -> bookingRepository.findById(bookingB.id()).orElse(null))
        );
        assertThat(foundByB).isNotNull();
        assertThat(foundByB.getId()).isEqualTo(bookingB.id());

        // 2a. Raw SQL under PostgreSQL RLS as booking_app with Tenant A's app.tenant_id
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement setTenant = conn.prepareStatement("SELECT set_config('app.tenant_id', ?, true)")) {
                setTenant.setString(1, tenantA.tenant().id().toString());
                setTenant.execute();
            }
            try (PreparedStatement query = conn.prepareStatement("SELECT COUNT(*) FROM bookings WHERE id = ?")) {
                query.setObject(1, bookingB.id());
                try (ResultSet rs = query.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getLong(1)).isZero();
                }
            }
            conn.rollback();
        }

        // 2b. Raw SQL with UNSET app.tenant_id MUST fail closed (0 rows)
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement clearTenant = conn.prepareStatement("SELECT set_config('app.tenant_id', '', true)")) {
                clearTenant.execute();
            }
            try (PreparedStatement query = conn.prepareStatement("SELECT COUNT(*) FROM bookings WHERE id = ?")) {
                query.setObject(1, bookingB.id());
                try (ResultSet rs = query.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getLong(1)).isZero();
                }
            }
            conn.rollback();
        }

        // 2c. Raw SQL with Tenant B's app.tenant_id returns exactly 1 row
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement setTenant = conn.prepareStatement("SELECT set_config('app.tenant_id', ?, true)")) {
                setTenant.setString(1, tenantB.tenant().id().toString());
                setTenant.execute();
            }
            try (PreparedStatement query = conn.prepareStatement("SELECT COUNT(*) FROM bookings WHERE id = ?")) {
                query.setObject(1, bookingB.id());
                try (ResultSet rs = query.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getLong(1)).isEqualTo(1L);
                }
            }
            conn.rollback();
        }
    }

    private AuthResponse registerTenant(String slug, String name, String email) {
        var req = new RegisterTenantRequest(slug, name, TenantPlan.PRO, name + " Owner", email, "StrongPass123!");
        ResponseEntity<AuthResponse> resp = restTemplate.postForEntity("/api/v1/auth/register-tenant", req, AuthResponse.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(resp.getBody()).isNotNull();
        return resp.getBody();
    }

    private ResourceResponse createResource(String slug, String token, String name) {
        var req = new CreateResourceRequest(name, ResourceType.ROOM, 8, "Conference room", List.of());
        ResponseEntity<ResourceResponse> resp = restTemplate.exchange(
                "/api/v1/resources",
                HttpMethod.POST,
                new HttpEntity<>(req, authHeaders(slug, token)),
                ResourceResponse.class
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(resp.getBody()).isNotNull();
        return resp.getBody();
    }

    private BookingResponse createBooking(String slug, String token, UUID resourceId, UUID clientId, Instant start, Instant end) {
        var req = new CreateBookingRequest(resourceId, null, clientId, start, end, "Isolation test booking");
        ResponseEntity<BookingResponse> resp = restTemplate.exchange(
                "/api/v1/bookings",
                HttpMethod.POST,
                new HttpEntity<>(req, authHeaders(slug, token)),
                BookingResponse.class
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(resp.getBody()).isNotNull();
        return resp.getBody();
    }

    private HttpHeaders authHeaders(String slug, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Tenant-Slug", slug);
        headers.setBearerAuth(token);
        return headers;
    }
}
