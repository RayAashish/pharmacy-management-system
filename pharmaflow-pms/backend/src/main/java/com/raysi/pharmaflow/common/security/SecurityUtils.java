package com.raysi.pharmaflow.common.security;

import org.jspecify.annotations.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.UUID;

public final class SecurityUtils {

    private SecurityUtils() {}

    public static @Nullable AuthenticatedUser currentUserOrNull() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser user) {
            return user;
        }
        return null;
    }

    public static AuthenticatedUser currentUser() {
        AuthenticatedUser user = currentUserOrNull();
        if (user != null) {
            return user;
        }
        TenantContext.TenantScope scope = TenantContext.get();
        UUID tid = scope != null ? scope.tenantId() : TenantContext.DEFAULT_TENANT_ID;
        String slug = scope != null ? scope.tenantSlug() : TenantContext.DEFAULT_TENANT_SLUG;
        return new AuthenticatedUser(0L, tid, slug, "system", "System", "ADMIN", "Counter-1");
    }

    public static UUID currentTenantId() {
        return TenantContext.requireTenantId();
    }

    public static String currentTenantSlug() {
        return TenantContext.requireTenantSlug();
    }

    public static String currentUsername() {
        return currentUser().username();
    }

    public static String currentTerminalCode() {
        return currentUser().terminalCode();
    }
}
