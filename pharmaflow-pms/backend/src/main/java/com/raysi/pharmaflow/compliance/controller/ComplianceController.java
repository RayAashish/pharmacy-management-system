package com.raysi.pharmaflow.compliance.controller;

import com.raysi.pharmaflow.compliance.dto.ComplianceDtos;
import com.raysi.pharmaflow.compliance.service.ComplianceService;

import com.raysi.pharmaflow.catalog.model.DrugSchedule;
import com.raysi.pharmaflow.common.event.AuditLogEvent;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/v1/compliance")
public class ComplianceController {

    private final ComplianceService complianceService;

    public ComplianceController(ComplianceService complianceService) {
        this.complianceService = complianceService;
    }

    @GetMapping("/controlled-register")
    public List<ComplianceDtos.ControlledDrugEntryDto> controlledRegister(
            @RequestParam(required = false) @Nullable String q,
            @RequestParam(required = false) @Nullable DrugSchedule schedule,
            @RequestParam(required = false) @Nullable String status
    ) {
        return complianceService.searchControlledRegister(q, schedule, status);
    }

    @GetMapping("/controlled-register/export")
    public ResponseEntity<byte[]> exportControlledRegisterCsv(
            @RequestParam(required = false) @Nullable String q,
            @RequestParam(required = false) @Nullable DrugSchedule schedule,
            @RequestParam(required = false) @Nullable String status
    ) {
        String csv = complianceService.exportControlledRegisterCsv(q, schedule, status);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"controlled-drug-register.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping("/audit-logs")
    @PreAuthorize("hasAnyRole('ADMIN', 'PHARMACIST')")
    public List<ComplianceDtos.AuditLogDto> auditLogs(
            @RequestParam(required = false) AuditLogEvent.@Nullable AuditActionType actionType,
            @RequestParam(required = false) @Nullable String q
    ) {
        return complianceService.listAuditLogs(actionType, q);
    }
}
