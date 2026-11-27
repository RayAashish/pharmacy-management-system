package com.raysi.pharmaflow.common.security;

import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import org.jspecify.annotations.Nullable;

import java.util.UUID;
import java.util.function.Supplier;

public final class TenantContext {

    public static final UUID PLATFORM_TENANT_ID = UUID.fromString("00000000-0000-4000-8000-000000000000");
    public static final String PLATFORM_TENANT_SLUG = "pharmaflow-platform";
    public static final UUID DEFAULT_TENANT_ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    public static final String DEFAULT_TENANT_SLUG = "kenish-medico";

    private static final ThreadLocal<@Nullable TenantScope> CURRENT = new ThreadLocal<>();
    private static final ThreadLocal<@Nullable Long> CURRENT_TERMINAL_ID = new ThreadLocal<>();

    private TenantContext() {}

    public record TenantScope(UUID tenantId, String tenantSlug) {}

    public static void set(UUID tenantId, String tenantSlug) {
        CURRENT.set(new TenantScope(tenantId, tenantSlug));
    }

    public static void setTerminalId(@Nullable Long terminalId) {
        if (terminalId == null) {
            CURRENT_TERMINAL_ID.remove();
        } else {
            CURRENT_TERMINAL_ID.set(terminalId);
        }
    }

    public static @Nullable Long currentTerminalId() {
        return CURRENT_TERMINAL_ID.get();
    }

    public static void clear() {
        CURRENT.remove();
        CURRENT_TERMINAL_ID.remove();
    }

    public static @Nullable TenantScope get() {
        return CURRENT.get();
    }

    public static UUID currentTenantIdOrPlatform() {
        TenantScope scope = CURRENT.get();
        if (scope != null) {
            return scope.tenantId();
        }
        AuthenticatedUser principal = SecurityUtils.currentUserOrNull();
        if (principal != null) {
            return principal.tenantId();
        }
        return PLATFORM_TENANT_ID;
    }

    public static UUID requireTenantId() {
        TenantScope scope = CURRENT.get();
        if (scope != null) {
            return scope.tenantId();
        }
        AuthenticatedUser principal = SecurityUtils.currentUserOrNull();
        if (principal != null) {
            return principal.tenantId();
        }
        throw new BusinessRuleException("TENANT_CONTEXT_MISSING", "Active tenant context is required for this operation.");
    }

    public static String requireTenantSlug() {
        TenantScope scope = CURRENT.get();
        if (scope != null) {
            return scope.tenantSlug();
        }
        AuthenticatedUser principal = SecurityUtils.currentUserOrNull();
        if (principal != null) {
            return principal.tenantSlug();
        }
        throw new BusinessRuleException("TENANT_CONTEXT_MISSING", "Active tenant slug is required for this operation.");
    }

    public static <T> T runWithTenant(UUID tenantId, String tenantSlug, Supplier<T> action) {
        TenantScope previous = CURRENT.get();
        CURRENT.set(new TenantScope(tenantId, tenantSlug));
        try {
            return action.get();
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }
}
