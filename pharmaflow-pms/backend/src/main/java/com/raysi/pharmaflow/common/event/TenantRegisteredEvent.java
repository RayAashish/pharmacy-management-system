package com.raysi.pharmaflow.common.event;

import java.util.UUID;

public record TenantRegisteredEvent(
        UUID tenantId,
        String tenantSlug,
        String ownerUsername
) {
}
