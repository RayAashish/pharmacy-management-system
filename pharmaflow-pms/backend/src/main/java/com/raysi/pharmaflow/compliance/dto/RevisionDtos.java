package com.raysi.pharmaflow.compliance.dto;

import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class RevisionDtos {

    private RevisionDtos() {}

    public record FieldDiffDto(
            String field,
            String label,
            String oldValue,
            String newValue
    ) {}

    public record EntityRevisionDto(
            UUID id,
            String entityType,
            String entityId,
            String entityLabel,
            String actionType,
            @Nullable Long changedByUserId,
            String changedByUsername,
            @Nullable String terminalName,
            List<FieldDiffDto> fieldDiffs,
            @Nullable Map<String, Object> previousSnapshot,
            @Nullable Map<String, Object> newSnapshot,
            @Nullable String changeReason,
            Instant changedAt
    ) {}

    public record RevisionPageDto(
            List<EntityRevisionDto> content,
            int page,
            int size,
            long totalElements,
            int totalPages,
            boolean hasNext
    ) {}
}
