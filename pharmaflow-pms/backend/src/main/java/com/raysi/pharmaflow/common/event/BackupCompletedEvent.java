package com.raysi.pharmaflow.common.event;

import java.util.UUID;

public record BackupCompletedEvent(
        UUID tenantId,
        String filename,
        String status
) {}
