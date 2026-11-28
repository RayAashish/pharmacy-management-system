package com.raysi.pharmaflow.tenant.security;

import com.raysi.pharmaflow.common.security.AuthenticatedUser;
import com.raysi.pharmaflow.common.security.TenantContext;
import com.raysi.pharmaflow.tenant.repository.UserAccountRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserAccountRepository userAccountRepository;

    public JwtAuthenticationFilter(
            JwtService jwtService,
            UserAccountRepository userAccountRepository
    ) {
        this.jwtService = jwtService;
        this.userAccountRepository = userAccountRepository;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        try {
            String header = request.getHeader(HttpHeaders.AUTHORIZATION);
            if (header != null && header.startsWith("Bearer ")) {
                String token = header.substring(7).trim();
                String terminalHeader = request.getHeader("X-Terminal-Code");
                String terminalIdHeader = request.getHeader("X-Terminal-Id");
                AuthenticatedUser principal = jwtService.parseAndValidate(token, terminalHeader);
                if (principal != null && SecurityContextHolder.getContext().getAuthentication() == null) {
                    @Nullable Integer currentVer = principal.id() > 0
                            ? userAccountRepository.findActiveSessionTokenVersion(principal.id())
                            : Integer.valueOf(1);
                    int tokenVer = jwtService.extractTokenVersion(token);
                    if (currentVer != null && currentVer.intValue() == tokenVer) {
                        var authToken = new UsernamePasswordAuthenticationToken(
                                principal,
                                null,
                                principal.authorities()
                        );
                        SecurityContextHolder.getContext().setAuthentication(authToken);
                        TenantContext.set(principal.tenantId(), principal.tenantSlug());
                        TenantContext.setTerminalId(parseOptionalLong(terminalIdHeader));
                    }
                }
            }
            filterChain.doFilter(request, response);
        } finally {
            TenantContext.clear();
            SecurityContextHolder.clearContext();
        }
    }

    private @Nullable Long parseOptionalLong(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
