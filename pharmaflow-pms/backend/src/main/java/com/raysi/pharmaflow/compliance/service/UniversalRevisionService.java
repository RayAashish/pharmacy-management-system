package com.raysi.pharmaflow.compliance.service;

import com.raysi.pharmaflow.common.security.AuthenticatedUser;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import com.raysi.pharmaflow.compliance.dto.RevisionDtos;
import com.raysi.pharmaflow.compliance.model.EntityRevisionHistory;
import com.raysi.pharmaflow.compliance.repository.EntityRevisionHistoryRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
public class UniversalRevisionService {

    public record FieldSpec(String field, String label, boolean secretMask) {
        public static FieldSpec of(String field, String label) {
            return new FieldSpec(field, label, false);
        }

        public static FieldSpec masked(String field, String label) {
            return new FieldSpec(field, label, true);
        }
    }

    private final EntityRevisionHistoryRepository revisionRepository;
    private final ObjectMapper objectMapper;

    public UniversalRevisionService(
            EntityRevisionHistoryRepository revisionRepository,
            ObjectMapper objectMapper
    ) {
        this.revisionRepository = revisionRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void recordRevision(
            UUID tenantId,
            String entityType,
            String entityId,
            String entityLabel,
            String actionType,
            @Nullable Map<String, Object> beforeSnapshot,
            @Nullable Map<String, Object> afterSnapshot,
            List<FieldSpec> specs,
            @Nullable String changeReason
    ) {
        List<RevisionDtos.FieldDiffDto> diffs = computeDiffs(beforeSnapshot, afterSnapshot, specs);
        if ("UPDATED".equals(actionType) && diffs.isEmpty() && (changeReason == null || changeReason.isBlank())) {
            return;
        }
        saveEntry(
                tenantId,
                entityType,
                entityId,
                entityLabel,
                actionType,
                diffs,
                sanitizeSnapshot(beforeSnapshot, specs),
                sanitizeSnapshot(afterSnapshot, specs),
                changeReason
        );
    }

    @Transactional
    public void recordCustomerBridgeRevision(
            UUID tenantId,
            Long customerId,
            String customerName,
            String actionType,
            @Nullable Map<String, Object> beforeSnapshot,
            @Nullable Map<String, Object> afterSnapshot,
            List<RevisionDtos.FieldDiffDto> diffs,
            @Nullable String changeSummary
    ) {
        saveEntry(
                tenantId,
                "CUSTOMER",
                String.valueOf(customerId),
                customerName,
                actionType,
                diffs,
                beforeSnapshot,
                afterSnapshot,
                changeSummary
        );
    }

    private void saveEntry(
            UUID tenantId,
            String entityType,
            String entityId,
            String entityLabel,
            String actionType,
            List<RevisionDtos.FieldDiffDto> diffs,
            @Nullable Map<String, Object> beforeSnapshot,
            @Nullable Map<String, Object> afterSnapshot,
            @Nullable String changeReason
    ) {
        EntityRevisionHistory rev = new EntityRevisionHistory();
        rev.setId(UUID.randomUUID());
        rev.setTenantId(tenantId);
        rev.setEntityType(entityType.trim().toUpperCase(Locale.ROOT));
        rev.setEntityId(entityId.trim());
        rev.setEntityLabel(trimMax(entityLabel, 180));
        rev.setActionType(actionType.trim().toUpperCase(Locale.ROOT));
        rev.setChangedByUserId(resolveActorUserId());
        rev.setChangedByUsername(resolveActorUsername());
        rev.setTerminalName(resolveTerminalName());
        rev.setFieldDiffsJson(writeJson(diffs, "[]"));
        rev.setPreviousSnapshotJson(beforeSnapshot != null ? writeJson(beforeSnapshot, "{}") : null);
        rev.setNewSnapshotJson(afterSnapshot != null ? writeJson(afterSnapshot, "{}") : null);
        rev.setChangeReason(changeReason != null && !changeReason.isBlank() ? changeReason.trim() : null);
        rev.setChangedAt(Instant.now());
        revisionRepository.saveAndFlush(rev);
    }

    @Transactional(readOnly = true)
    public RevisionDtos.RevisionPageDto getRevisions(
            String entityType,
            String entityId,
            int page,
            int size
    ) {
        UUID tenantId = SecurityUtils.currentTenantId();
        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));
        Page<EntityRevisionHistory> result = revisionRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByChangedAtDesc(
                tenantId,
                entityType.trim().toUpperCase(Locale.ROOT),
                entityId.trim(),
                PageRequest.of(safePage, safeSize)
        );
        return toPageDto(result);
    }

    @Transactional(readOnly = true)
    public RevisionDtos.RevisionPageDto getRecentRevisions(int page, int size) {
        UUID tenantId = SecurityUtils.currentTenantId();
        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));
        Page<EntityRevisionHistory> result = revisionRepository.findByTenantIdOrderByChangedAtDesc(
                tenantId,
                PageRequest.of(safePage, safeSize)
        );
        return toPageDto(result);
    }

    public static List<RevisionDtos.FieldDiffDto> computeDiffs(
            @Nullable Map<String, Object> before,
            @Nullable Map<String, Object> after,
            List<FieldSpec> specs
    ) {
        List<RevisionDtos.FieldDiffDto> diffs = new ArrayList<>();
        Map<String, Object> prevMap = before != null ? before : Map.of();
        Map<String, Object> nextMap = after != null ? after : Map.of();

        for (FieldSpec spec : specs) {
            Object oldObj = prevMap.get(spec.field());
            Object newObj = nextMap.get(spec.field());
            if (valuesEqual(oldObj, newObj)) {
                continue;
            }
            if (spec.secretMask()) {
                diffs.add(new RevisionDtos.FieldDiffDto(
                        spec.field(),
                        spec.label(),
                        oldObj == null ? "Not Set" : "••••••••",
                        newObj == null ? "Cleared" : "(Updated)"
                ));
            } else {
                diffs.add(new RevisionDtos.FieldDiffDto(
                        spec.field(),
                        spec.label(),
                        formatDisplayValue(oldObj),
                        formatDisplayValue(newObj)
                ));
            }
        }
        return diffs;
    }

    private static @Nullable Map<String, Object> sanitizeSnapshot(
            @Nullable Map<String, Object> source,
            List<FieldSpec> specs
    ) {
        if (source == null) {
            return null;
        }
        Map<String, Object> clean = new LinkedHashMap<>(source);
        for (FieldSpec spec : specs) {
            if (spec.secretMask() && clean.containsKey(spec.field())) {
                Object val = clean.get(spec.field());
                clean.put(spec.field(), val == null ? null : "(Protected)");
            }
        }
        return clean;
    }

    private static boolean valuesEqual(@Nullable Object a, @Nullable Object b) {
        if (a == null && b == null) return true;
        if (a == null || b == null) return false;
        if (a instanceof BigDecimal ba && b instanceof BigDecimal bb) {
            return ba.compareTo(bb) == 0;
        }
        if (a instanceof Number na && b instanceof Number nb) {
            try {
                return new BigDecimal(na.toString()).compareTo(new BigDecimal(nb.toString())) == 0;
            } catch (Exception ignored) {
                // fall back to string comparison
            }
        }
        return formatDisplayValue(a).equals(formatDisplayValue(b));
    }

    private static String formatDisplayValue(@Nullable Object val) {
        if (val == null) return "—";
        if (val instanceof BigDecimal bd) {
            return bd.stripTrailingZeros().scale() <= 0
                    ? bd.setScale(0, java.math.RoundingMode.HALF_UP).toPlainString()
                    : bd.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
        }
        if (val instanceof Boolean b) {
            return b ? "Enabled" : "Disabled";
        }
        String s = String.valueOf(val).trim();
        return s.isEmpty() ? "—" : s;
    }

    private RevisionDtos.RevisionPageDto toPageDto(Page<EntityRevisionHistory> result) {
        List<RevisionDtos.EntityRevisionDto> items = result.getContent().stream()
                .map(this::toDto)
                .toList();
        return new RevisionDtos.RevisionPageDto(
                items,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages(),
                result.hasNext()
        );
    }

    private RevisionDtos.EntityRevisionDto toDto(EntityRevisionHistory rev) {
        return new RevisionDtos.EntityRevisionDto(
                rev.getId(),
                rev.getEntityType(),
                rev.getEntityId(),
                rev.getEntityLabel(),
                rev.getActionType(),
                rev.getChangedByUserId(),
                rev.getChangedByUsername(),
                rev.getTerminalName(),
                readDiffs(rev.getFieldDiffsJson()),
                readSnapshot(rev.getPreviousSnapshotJson()),
                readSnapshot(rev.getNewSnapshotJson()),
                rev.getChangeReason(),
                rev.getChangedAt()
        );
    }

    private List<RevisionDtos.FieldDiffDto> readDiffs(@Nullable String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(rawJson, new TypeReference<List<RevisionDtos.FieldDiffDto>>() {});
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private @Nullable Map<String, Object> readSnapshot(@Nullable String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(rawJson, new TypeReference<Map<String, Object>>() {});
        } catch (Exception ignored) {
            return null;
        }
    }

    private String writeJson(Object value, String fallback) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static @Nullable Long resolveActorUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser user && user.id() > 0) {
            return user.id();
        }
        return null;
    }

    private static String resolveActorUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser user) {
            return user.username();
        }
        return "system";
    }

    private static String resolveTerminalName() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser user
                && user.terminalCode() != null && !user.terminalCode().isBlank()) {
            return user.terminalCode();
        }
        String fromSecurity = SecurityUtils.currentTerminalCode();
        return !fromSecurity.isBlank() ? fromSecurity : "Counter";
    }

    private static String trimMax(String text, int max) {
        if (text == null || text.isBlank()) {
            return "Record";
        }
        String t = text.trim();
        return t.length() <= max ? t : t.substring(0, max);
    }
}
