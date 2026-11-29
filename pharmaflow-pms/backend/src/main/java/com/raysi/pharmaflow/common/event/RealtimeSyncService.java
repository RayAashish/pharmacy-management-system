package com.raysi.pharmaflow.common.event;

import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.UUID;

@Service
public class RealtimeSyncService {

    private final TenantRealtimeEventHub eventHub;

    public RealtimeSyncService(TenantRealtimeEventHub eventHub) {
        this.eventHub = eventHub;
    }

    public SseEmitter subscribe(UUID tenantId) {
        return eventHub.subscribe(tenantId);
    }

    public void dispatch(UUID tenantId, List<String> topics, String reason) {
        eventHub.dispatch(tenantId, topics, reason);
    }
}
