package com.raysi.pharmaflow.common.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class SecurityUtils {

    private SecurityUtils() {}

    public static AuthenticatedUser currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser user) {
            return user;
        }
        return new AuthenticatedUser(0L, "system", "System", "ADMIN", "Counter-1");
    }

    public static String currentUsername() {
        return currentUser().username();
    }

    public static String currentTerminalCode() {
        return currentUser().terminalCode();
    }
}
