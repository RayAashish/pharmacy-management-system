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
            String token = resolveJwtToken(request);
            if (token != null) {
                String terminalHeader = request.getHeader("X-Terminal-Code");
                if (terminalHeader == null || terminalHeader.isBlank()) {
                    terminalHeader = request.getParameter("terminalCode");
                }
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

    private @Nullable String resolveJwtToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith("Bearer ")) {
            String bearer = header.substring(7).trim();
            return bearer.isEmpty() ? null : bearer;
        }
        if (isRealtimeStreamEndpoint(request)) {
            String queryToken = request.getParameter("token");
            if (queryToken != null && !queryToken.isBlank()) {
                return queryToken.trim();
            }
        }
        return null;
    }

    private boolean isRealtimeStreamEndpoint(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return "/api/v1/realtime/stream".equals(uri) || "/api/v1/events/stream".equals(uri);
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
