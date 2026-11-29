package com.raysi.pharmaflow.common.web;

import com.raysi.pharmaflow.common.event.TenantRealtimeEventHub;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping({"/api/v1/realtime", "/api/v1/events"})
public class RealtimeEventsController {

    private final TenantRealtimeEventHub eventHub;

    public RealtimeEventsController(TenantRealtimeEventHub eventHub) {
        this.eventHub = eventHub;
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream() {
        return eventHub.subscribe(SecurityUtils.currentTenantId());
    }
}
