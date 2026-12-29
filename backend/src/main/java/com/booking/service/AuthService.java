package com.booking.service;

import com.booking.domain.entity.Tenant;
import com.booking.domain.entity.User;
import com.booking.domain.enums.TenantPlan;
import com.booking.domain.enums.TenantStatus;
import com.booking.domain.enums.UserRole;
import com.booking.dto.AuthDtos.AuthResponse;
import com.booking.dto.AuthDtos.LoginRequest;
import com.booking.dto.AuthDtos.RegisterTenantRequest;
import com.booking.dto.AuthDtos.TenantSummary;
import com.booking.dto.AuthDtos.UserSummary;
import com.booking.exception.ApiException;
import com.booking.repository.TenantRepository;
import com.booking.repository.UserRepository;
import com.booking.security.JwtService;
import com.booking.security.RefreshTokenStore;
import com.booking.tenant.TenantContext;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.util.Locale;
import java.util.UUID;

@Service
public class AuthService {

    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenStore refreshTokenStore;
    private final TransactionTemplate requiresNewTx;

    public AuthService(
            TenantRepository tenantRepository,
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            RefreshTokenStore refreshTokenStore,
            PlatformTransactionManager transactionManager
    ) {
        this.tenantRepository = tenantRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.refreshTokenStore = refreshTokenStore;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public AuthResult registerTenant(RegisterTenantRequest req) {
        String slug = req.tenantSlug().trim().toLowerCase(Locale.ROOT);
        if (tenantRepository.existsBySlug(slug)) {
            throw new ApiException(HttpStatus.CONFLICT, "TENANT_SLUG_TAKEN", "Workspace slug '" + slug + "' is already taken.");
        }

        // Step 1: Create control-plane tenant row
        Tenant tenant = requiresNewTx.execute(status -> {
            Tenant t = new Tenant();
            t.setSlug(slug);
            t.setName(req.tenantName().trim());
            t.setStatus(TenantStatus.ACTIVE);
            t.setPlan(req.plan() != null ? req.plan() : TenantPlan.FREE);
            return tenantRepository.saveAndFlush(t);
        });

        // Step 2: Create OWNER user inside a NEW transaction scoped to the new tenant's RLS context
        User owner;
        try {
            owner = TenantContext.callWithTenant(tenant.getId(), tenant.getSlug(), () ->
                    requiresNewTx.execute(status -> {
                        User u = new User();
                        u.setTenantId(tenant.getId());
                        u.setEmail(req.ownerEmail().trim().toLowerCase(Locale.ROOT));
                        u.setFullName(req.ownerName().trim());
                        u.setPasswordHash(passwordEncoder.encode(req.password()));
                        u.setRole(UserRole.OWNER);
                        return userRepository.saveAndFlush(u);
                    })
            );
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to create tenant owner user", ex);
        }

        return issueTokens(owner, tenant);
    }

    public AuthResult login(LoginRequest req) {
        String slug = TenantContext.getTenantSlug();
        if (!StringUtils.hasText(slug) && StringUtils.hasText(req.tenantSlug())) {
            slug = req.tenantSlug().trim().toLowerCase(Locale.ROOT);
        }
        if (!StringUtils.hasText(slug)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "TENANT_REQUIRED",
                    "Provide a tenant subdomain, X-Tenant-Slug header, or tenantSlug in the login request."
            );
        }

        final String resolvedSlug = slug;
        Tenant tenant = tenantRepository.findBySlug(resolvedSlug)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TENANT_NOT_FOUND", "Workspace not found."));

        if (tenant.getStatus() != TenantStatus.ACTIVE) {
            throw new ApiException(HttpStatus.FORBIDDEN, "TENANT_INACTIVE", "Workspace is not active.");
        }

        String normalizedEmail = req.email().trim().toLowerCase(Locale.ROOT);
        User user;
        try {
            user = TenantContext.callWithTenant(tenant.getId(), tenant.getSlug(), () ->
                    requiresNewTx.execute(status ->
                            userRepository.findByEmailIgnoreCase(normalizedEmail).orElse(null)
                    )
            );
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("Login lookup failed", ex);
        }

        if (user == null || !passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid email or password.");
        }

        return issueTokens(user, tenant);
    }

    public AuthResult refresh(String refreshToken) {
        if (!StringUtils.hasText(refreshToken)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "REFRESH_TOKEN_MISSING", "Refresh token is required.");
        }

        Claims claims;
        try {
            claims = jwtService.parseAndValidate(refreshToken);
        } catch (JwtException | IllegalArgumentException ex) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN", "Refresh token is invalid or expired.");
        }

        if (!JwtService.TYPE_REFRESH.equals(claims.get(JwtService.CLAIM_TYPE, String.class))) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_TOKEN_TYPE", "Refresh token expected.");
        }

        String jti = claims.getId();
        UUID userId = UUID.fromString(claims.getSubject());
        UUID tenantId = UUID.fromString(claims.get(JwtService.CLAIM_TENANT_ID, String.class));

        if (!refreshTokenStore.exists(jti, tenantId, userId)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "REFRESH_TOKEN_REVOKED", "Refresh token has been revoked or rotated.");
        }

        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "TENANT_NOT_FOUND", "Workspace no longer exists."));

        if (tenant.getStatus() != TenantStatus.ACTIVE) {
            throw new ApiException(HttpStatus.FORBIDDEN, "TENANT_INACTIVE", "Workspace is not active.");
        }

        User user;
        try {
            user = TenantContext.callWithTenant(tenant.getId(), tenant.getSlug(), () ->
                    requiresNewTx.execute(status -> userRepository.findById(userId).orElse(null))
            );
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("Refresh lookup failed", ex);
        }

        if (user == null) {
            refreshTokenStore.revoke(jti);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "USER_NOT_FOUND", "User no longer exists.");
        }

        // Rotate refresh token
        refreshTokenStore.revoke(jti);
        return issueTokens(user, tenant);
    }

    public void logout(String refreshToken) {
        if (!StringUtils.hasText(refreshToken)) {
            return;
        }
        try {
            Claims claims = jwtService.parseAndValidate(refreshToken);
            if (claims.getId() != null) {
                refreshTokenStore.revoke(claims.getId());
            }
        } catch (JwtException | IllegalArgumentException ignored) {
            // Best-effort logout
        }
    }

    private AuthResult issueTokens(User user, Tenant tenant) {
        String accessToken = jwtService.generateAccessToken(user, tenant.getSlug());
        JwtService.GeneratedRefreshToken refresh = jwtService.generateRefreshToken(user, tenant.getSlug());
        refreshTokenStore.store(refresh.jti(), tenant.getId(), user.getId(), refresh.ttlSeconds());

        AuthResponse response = new AuthResponse(
                accessToken,
                jwtService.getAccessExpirationSeconds(),
                new UserSummary(
                        user.getId(),
                        tenant.getId(),
                        tenant.getSlug(),
                        user.getEmail(),
                        user.getFullName(),
                        user.getRole().name()
                ),
                toTenantSummary(tenant)
        );
        return new AuthResult(response, refresh.token(), refresh.ttlSeconds());
    }

    public static TenantSummary toTenantSummary(Tenant tenant) {
        return new TenantSummary(
                tenant.getId(),
                tenant.getSlug(),
                tenant.getName(),
                tenant.getStatus(),
                tenant.getPlan(),
                tenant.getCreatedAt()
        );
    }

    public record AuthResult(AuthResponse response, String refreshToken, long refreshTtlSeconds) {}
}
