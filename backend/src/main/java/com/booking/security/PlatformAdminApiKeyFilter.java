package com.booking.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

/**
 * Authenticates control-plane platform administrators via {@code X-Platform-Admin-Key}
 * using constant-time comparison so {@code users.role} stays strictly tenant-scoped.
 */
public class PlatformAdminApiKeyFilter extends OncePerRequestFilter {

    public static final String HEADER_NAME = "X-Platform-Admin-Key";
    private final byte[] expectedKeyBytes;

    public PlatformAdminApiKeyFilter(String expectedKey) {
        this.expectedKeyBytes = expectedKey != null ? expectedKey.getBytes(StandardCharsets.UTF_8) : new byte[0];
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/v1/admin/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String suppliedKey = request.getHeader(HEADER_NAME);
        if (StringUtils.hasText(suppliedKey) && expectedKeyBytes.length > 0) {
            byte[] suppliedBytes = suppliedKey.getBytes(StandardCharsets.UTF_8);
            if (MessageDigest.isEqual(expectedKeyBytes, suppliedBytes)) {
                var auth = new UsernamePasswordAuthenticationToken(
                        "platform-admin",
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_PLATFORM_ADMIN"))
                );
                SecurityContextHolder.getContext().setAuthentication(auth);
            }
        }
        filterChain.doFilter(request, response);
    }
}
