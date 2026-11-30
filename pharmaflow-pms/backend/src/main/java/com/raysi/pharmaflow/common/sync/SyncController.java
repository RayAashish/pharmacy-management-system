package com.raysi.pharmaflow.common.sync;

import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@RestController
@RequestMapping("/api/v1/sync")
public class SyncController {

    private final SyncReconciliationService syncReconciliationService;

    public SyncController(SyncReconciliationService syncReconciliationService) {
        this.syncReconciliationService = syncReconciliationService;
    }

    @PostMapping("/replay-batch")
    public SyncDtos.ReplayBatchResponse replayBatch(@Valid @RequestBody SyncDtos.ReplayBatchRequest request) {
        return syncReconciliationService.replayBatch(request);
    }

    @GetMapping("/snapshot")
    public SyncDtos.WorkspaceSnapshotDto getSnapshot(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) @Nullable Instant since
    ) {
        return syncReconciliationService.exportWorkspaceSnapshot(since);
    }

    @PostMapping("/peer-reconcile")
    public SyncDtos.PeerReconcileResponse reconcilePeer(@Valid @RequestBody SyncDtos.PeerReconcileRequest request) {
        return syncReconciliationService.reconcilePeerSnapshot(request);
    }
}
