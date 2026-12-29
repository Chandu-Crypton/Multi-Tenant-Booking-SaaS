package com.booking;

import com.booking.domain.enums.TenantPlan;
import com.booking.dto.AuthDtos.AuthResponse;
import com.booking.dto.AuthDtos.LoginRequest;
import com.booking.dto.AuthDtos.RegisterTenantRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end authentication tests:
 * - Register tenant + OWNER
 * - Login issues access JWT and httpOnly refresh cookie
 * - Refresh rotates the refresh token (old token is revoked in Redis)
 * - Protected endpoint rejects cross-tenant JWT with 403 TENANT_MISMATCH
 */
class AuthTest extends AbstractIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void registerLoginRefreshAndRejectCrossTenantJwt() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String slugA = "auth-a-" + suffix;
        String slugB = "auth-b-" + suffix;

        // 1. Register tenant A & B
        var regA = new RegisterTenantRequest(slugA, "Auth A", TenantPlan.FREE, "Alice", "alice@a.io", "StrongPass123!");
        ResponseEntity<AuthResponse> regRespA = restTemplate.postForEntity("/api/v1/auth/register-tenant", regA, AuthResponse.class);
        assertThat(regRespA.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(regRespA.getBody()).isNotNull();
        assertThat(regRespA.getHeaders().getFirst(HttpHeaders.SET_COOKIE)).contains("refresh_token=").contains("HttpOnly");

        var regB = new RegisterTenantRequest(slugB, "Auth B", TenantPlan.FREE, "Bob", "bob@b.io", "StrongPass123!");
        ResponseEntity<AuthResponse> regRespB = restTemplate.postForEntity("/api/v1/auth/register-tenant", regB, AuthResponse.class);
        assertThat(regRespB.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        // 2. Login to tenant A
        HttpHeaders loginHeaders = new HttpHeaders();
        loginHeaders.set("X-Tenant-Slug", slugA);
        var loginReq = new LoginRequest("alice@a.io", "StrongPass123!", null);
        ResponseEntity<AuthResponse> loginResp = restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(loginReq, loginHeaders),
                AuthResponse.class
        );
        assertThat(loginResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        String accessTokenA = loginResp.getBody().accessToken();
        String setCookie = loginResp.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).isNotNull().contains("refresh_token=").contains("HttpOnly");
        String cookiePair = setCookie.split(";")[0];

        // 3. Refresh rotates the refresh token
        HttpHeaders refreshHeaders = new HttpHeaders();
        refreshHeaders.put(HttpHeaders.COOKIE, List.of(cookiePair));
        ResponseEntity<AuthResponse> refreshResp = restTemplate.exchange(
                "/api/v1/auth/refresh",
                HttpMethod.POST,
                new HttpEntity<>("{}", refreshHeaders),
                AuthResponse.class
        );
        assertThat(refreshResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(refreshResp.getBody().accessToken()).isNotBlank();

        // 3b. Replaying the rotated (old) refresh token must fail with 401
        ResponseEntity<String> replayResp = restTemplate.exchange(
                "/api/v1/auth/refresh",
                HttpMethod.POST,
                new HttpEntity<>("{}", refreshHeaders),
                String.class
        );
        assertThat(replayResp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(replayResp.getBody()).contains("REFRESH_TOKEN_REVOKED");

        // 4. Cross-tenant JWT must be rejected with 403 TENANT_MISMATCH
        HttpHeaders crossTenantHeaders = new HttpHeaders();
        crossTenantHeaders.set("X-Tenant-Slug", slugB);
        crossTenantHeaders.setBearerAuth(accessTokenA);
        ResponseEntity<String> crossResp = restTemplate.exchange(
                "/api/v1/resources",
                HttpMethod.GET,
                new HttpEntity<>(crossTenantHeaders),
                String.class
        );
        assertThat(crossResp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(crossResp.getBody()).contains("TENANT_MISMATCH");

        // 5. Same JWT with matching tenant slug succeeds
        HttpHeaders validHeaders = new HttpHeaders();
        validHeaders.set("X-Tenant-Slug", slugA);
        validHeaders.setBearerAuth(accessTokenA);
        ResponseEntity<String> okResp = restTemplate.exchange(
                "/api/v1/resources",
                HttpMethod.GET,
                new HttpEntity<>(validHeaders),
                String.class
        );
        assertThat(okResp.getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
