package com.booking.tenant;

import com.booking.domain.entity.Tenant;
import com.booking.domain.enums.TenantStatus;
import com.booking.exception.ErrorResponse;
import com.booking.repository.TenantRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resolves the active tenant for each incoming HTTP request.
 *
 * <p>Resolution priority:
 * <ol>
 *   <li>Public API path segment: {@code /api/v1/public/{tenantSlug}/...}</li>
 *   <li>Subdomain extracted from {@code Host} (or {@code X-Forwarded-Host}) header</li>
 *   <li>{@code X-Tenant-Slug} header (localhost / CLI fallback)</li>
 * </ol>
 * Validates that the tenant exists and is {@link TenantStatus#ACTIVE}, populates
 * {@link TenantContext} + MDC, and always clears both in {@code finally}.</p>
 */
public class TenantResolutionFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(TenantResolutionFilter.class);
    private static final String TENANT_HEADER = "X-Tenant-Slug";
    private static final Pattern PUBLIC_PATH_PATTERN = Pattern.compile("^/api/v1/public/([^/]+)(?:/.*)?$");
    private static final Pattern VALID_SLUG = Pattern.compile("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$");

    private final TenantRepository tenantRepository;
    private final ObjectMapper objectMapper;
    private final List<String> rootDomains;

    public TenantResolutionFilter(
            TenantRepository tenantRepository,
            ObjectMapper objectMapper,
            @Value("${app.tenancy.root-domains:localhost}") String rootDomainsCsv
    ) {
        this.tenantRepository = tenantRepository;
        this.objectMapper = objectMapper;
        this.rootDomains = Arrays.stream(rootDomainsCsv.split(","))
                .map(String::trim)
                .map(s -> s.toLowerCase(Locale.ROOT))
                .filter(StringUtils::hasText)
                .toList();
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/actuator/")
                || path.equals("/api/v1/auth/register-tenant")
                || path.equals("/api/v1/auth/refresh")
                || path.startsWith("/api/v1/admin/")
                || path.equals("/error")
                || "OPTIONS".equalsIgnoreCase(request.getMethod());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String slug = resolveSlug(request);

        // Login may optionally pass tenantSlug inside the JSON body if no header/subdomain is sent.
        if (!StringUtils.hasText(slug) && request.getRequestURI().equals("/api/v1/auth/login")) {
            filterChain.doFilter(request, response);
            return;
        }

        if (!StringUtils.hasText(slug)) {
            writeError(
                    response,
                    HttpServletResponse.SC_BAD_REQUEST,
                    "TENANT_REQUIRED",
                    "Tenant could not be resolved. Provide a tenant subdomain or X-Tenant-Slug header."
            );
            return;
        }

        String normalized = slug.trim().toLowerCase(Locale.ROOT);
        if (!VALID_SLUG.matcher(normalized).matches()) {
            writeError(
                    response,
                    HttpServletResponse.SC_BAD_REQUEST,
                    "INVALID_TENANT_SLUG",
                    "Invalid tenant slug format."
            );
            return;
        }

        Optional<Tenant> tenantOpt = tenantRepository.findBySlug(normalized);
        if (tenantOpt.isEmpty()) {
            writeError(
                    response,
                    HttpServletResponse.SC_NOT_FOUND,
                    "TENANT_NOT_FOUND",
                    "Workspace '" + normalized + "' was not found."
            );
            return;
        }

        Tenant tenant = tenantOpt.get();
        if (tenant.getStatus() != TenantStatus.ACTIVE) {
            writeError(
                    response,
                    HttpServletResponse.SC_FORBIDDEN,
                    "TENANT_INACTIVE",
                    "Workspace '" + normalized + "' is currently " + tenant.getStatus().name().toLowerCase(Locale.ROOT) + "."
            );
            return;
        }

        TenantContext.set(tenant.getId(), tenant.getSlug());
        MDC.put("tenantId", tenant.getId().toString());
        MDC.put("tenantSlug", tenant.getSlug());
        response.setHeader(TENANT_HEADER, tenant.getSlug());

        try {
            filterChain.doFilter(request, response);
        } finally {
            TenantContext.clear();
            MDC.remove("tenantId");
            MDC.remove("tenantSlug");
        }
    }

    private String resolveSlug(HttpServletRequest request) {
        // 1. Explicit public route path variable
        Matcher matcher = PUBLIC_PATH_PATTERN.matcher(request.getRequestURI());
        if (matcher.matches()) {
            return matcher.group(1);
        }

        // 2. Subdomain from X-Forwarded-Host (behind Nginx) or Host header
        String host = request.getHeader("X-Forwarded-Host");
        if (!StringUtils.hasText(host)) {
            host = request.getHeader("Host");
        }
        String subdomain = extractSubdomain(host);
        if (StringUtils.hasText(subdomain)) {
            return subdomain;
        }

        // 3. Fallback header (localhost / API clients)
        String headerSlug = request.getHeader(TENANT_HEADER);
        if (StringUtils.hasText(headerSlug)) {
            return headerSlug.trim();
        }

        return null;
    }

    String extractSubdomain(String rawHost) {
        if (!StringUtils.hasText(rawHost)) {
            return null;
        }
        // Strip port and take first forwarded host if comma-separated
        String host = rawHost.split(",")[0].trim().toLowerCase(Locale.ROOT);
        int colonIdx = host.indexOf(':');
        if (colonIdx > 0) {
            host = host.substring(0, colonIdx);
        }
        if (host.equals("localhost") || host.equals("127.0.0.1") || host.matches("^\\d+\\.\\d+\\.\\d+\\.\\d+$")) {
            return null;
        }

        for (String rootDomain : rootDomains) {
            String suffix = "." + rootDomain;
            if (host.endsWith(suffix)) {
                String candidate = host.substring(0, host.length() - suffix.length());
                if (StringUtils.hasText(candidate) && !candidate.equals("www") && !candidate.equals("api")) {
                    // Take rightmost label in case of nested subdomains
                    int lastDot = candidate.lastIndexOf('.');
                    return lastDot >= 0 ? candidate.substring(lastDot + 1) : candidate;
                }
            }
        }

        // Platform hosting domains (e.g. my-app.onrender.com) have 3 labels for the app itself;
        // only treat as a tenant subdomain if there are 4+ labels (e.g. acme.my-app.onrender.com).
        String[] parts = host.split("\\.");
        if (host.endsWith(".onrender.com") || host.endsWith(".vercel.app") || host.endsWith(".up.railway.app")) {
            if (parts.length >= 4 && !parts[0].equals("www") && !parts[0].equals("api")) {
                return parts[0];
            }
            return null;
        }

        // Generic fallback: foo.example.com -> foo (3+ labels)
        if (parts.length >= 3 && !parts[0].equals("www") && !parts[0].equals("api")) {
            return parts[0];
        }

        return null;
    }

    private void writeError(HttpServletResponse response, int status, String code, String message) throws IOException {
        log.debug("Tenant resolution rejected request with {}: {}", code, message);
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(), new ErrorResponse(code, message));
    }
}
