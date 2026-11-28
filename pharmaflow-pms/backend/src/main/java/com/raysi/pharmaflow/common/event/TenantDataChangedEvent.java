package com.raysi.pharmaflow.common.event;

import java.util.UUID;

public record TenantDataChangedEvent(
        UUID tenantId,
        String reason
) {
}
