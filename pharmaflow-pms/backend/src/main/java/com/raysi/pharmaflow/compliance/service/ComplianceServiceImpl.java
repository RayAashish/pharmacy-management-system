package com.raysi.pharmaflow.compliance.service;

import com.raysi.pharmaflow.catalog.model.DrugSchedule;
import com.raysi.pharmaflow.common.event.AuditLogEvent;
import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import com.raysi.pharmaflow.common.security.SecurityUtils;
import com.raysi.pharmaflow.compliance.dto.ComplianceDtos;
import com.raysi.pharmaflow.compliance.model.AuditLog;
import com.raysi.pharmaflow.compliance.model.ControlledDrugEntry;
import com.raysi.pharmaflow.compliance.repository.AuditLogRepository;
import com.raysi.pharmaflow.compliance.repository.ControlledDrugEntryRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class ComplianceServiceImpl implements ComplianceService {

    private final ControlledDrugEntryRepository controlledRepo;
    private final AuditLogRepository auditLogRepo;
    private final ObjectMapper objectMapper;

    public ComplianceServiceImpl(
            ControlledDrugEntryRepository controlledRepo,
            AuditLogRepository auditLogRepo,
            ObjectMapper objectMapper
    ) {
        this.controlledRepo = controlledRepo;
        this.auditLogRepo = auditLogRepo;
        this.objectMapper = objectMapper;
    }

    @Override
    public void validateControlledDetailsIfRequired(
            boolean hasControlledItems,
            ComplianceDtos.@Nullable ControlledPatientDetails patientDetails
    ) {
        if (!hasControlledItems) {
            return;
        }
        if (patientDetails == null) {
            throw new BusinessRuleException(
                    "CONTROLLED_DRUG_DETAILS_REQUIRED",
                    "Patient & prescriber details are mandatory when dispensing controlled or psychotropic medicines."
            );
        }
        if (isBlank(patientDetails.patientName())
                || patientDetails.patientAge() <= 0
                || isBlank(patientDetails.patientGender())
                || isBlank(patientDetails.patientPhone())
                || isBlank(patientDetails.patientAddress())
                || isBlank(patientDetails.prescriberName())
                || isBlank(patientDetails.prescriberRegNo())) {
            throw new BusinessRuleException(
                    "CONTROLLED_DRUG_DETAILS_INCOMPLETE",
                    "All patient and prescriber compliance fields (name, age, gender, phone, address, prescriber & reg no.) are required."
            );
        }
    }

    @Override
    @Transactional
    public void recordControlledDispenses(List<ComplianceDtos.RecordControlledDispenseCommand> commands) {
        if (commands.isEmpty()) {
            return;
        }
        UUID tenantId = SecurityUtils.currentTenantId();
        List<ControlledDrugEntry> entries = new ArrayList<>();
        for (ComplianceDtos.RecordControlledDispenseCommand cmd : commands) {
            ControlledDrugEntry entry = new ControlledDrugEntry();
            entry.setTenantId(tenantId);
            entry.setBillId(cmd.billId());
            entry.setInvoiceNumber(cmd.invoiceNumber());
            entry.setItemId(cmd.itemId());
            entry.setBrandName(cmd.brandName());
            entry.setGenericSalt(cmd.genericSalt());
            entry.setDrugSchedule(cmd.drugSchedule());
            entry.setBatchNumber(cmd.batchNumber());
            entry.setExpiryDate(cmd.expiryDate());
            entry.setQuantityDispensedBaseUnits(cmd.quantityDispensedBaseUnits());
            entry.setUnitsDisplay(cmd.unitsDisplay());
            entry.setPatientName(cmd.patientDetails().patientName().trim());
            entry.setPatientAge(cmd.patientDetails().patientAge());
            entry.setPatientGender(cmd.patientDetails().patientGender().trim());
            entry.setPatientPhone(cmd.patientDetails().patientPhone().trim());
            entry.setPatientAddress(cmd.patientDetails().patientAddress().trim());
            entry.setPrescriberName(cmd.patientDetails().prescriberName().trim());
            entry.setPrescriberRegNo(cmd.patientDetails().prescriberRegNo().trim());
            entry.setDispensedBy(cmd.dispensedBy());
            entry.setTerminalCode(cmd.terminalCode());
            entry.setStatus("DISPENSED");
            entry.setDispensedAt(Instant.now());
            entries.add(entry);
        }
        controlledRepo.saveAll(entries);
    }

    @Override
    @Transactional
    public void recordControlledReturns(List<ComplianceDtos.RecordControlledReturnCommand> commands) {
        if (commands.isEmpty()) {
            return;
        }
        UUID tenantId = SecurityUtils.currentTenantId();
        List<ControlledDrugEntry> entries = new ArrayList<>();
        for (ComplianceDtos.RecordControlledReturnCommand cmd : commands) {
            ControlledDrugEntry entry = new ControlledDrugEntry();
            entry.setTenantId(tenantId);
            entry.setBillId(cmd.billId());
            entry.setReturnId(cmd.returnId());
            entry.setInvoiceNumber(cmd.returnNumber());
            entry.setItemId(cmd.itemId());
            entry.setBrandName(cmd.brandName());
            entry.setGenericSalt(cmd.genericSalt());
            entry.setDrugSchedule(cmd.drugSchedule());
            entry.setBatchNumber(cmd.batchNumber());
            entry.setExpiryDate(cmd.expiryDate());
            entry.setQuantityDispensedBaseUnits(cmd.quantityReturnedBaseUnits());
            entry.setUnitsDisplay("RETURN: " + cmd.unitsDisplay() + " (Appr: " + cmd.supervisorApprovedBy() + ")");
            entry.setPatientName(cmd.patientName().isBlank() ? "Walk-in Return" : cmd.patientName());
            entry.setPatientAge(1);
            entry.setPatientGender("N/A");
            entry.setPatientPhone(cmd.patientPhone().isBlank() ? "N/A" : cmd.patientPhone());
            entry.setPatientAddress("Sales Return @ " + cmd.terminalCode());
            entry.setPrescriberName("Supervisor PIN Verified");
            entry.setPrescriberRegNo(cmd.supervisorApprovedBy());
            entry.setDispensedBy(cmd.processedBy());
            entry.setTerminalCode(cmd.terminalCode());
            entry.setStatus("RETURNED");
            entry.setDispensedAt(Instant.now());
            entries.add(entry);
        }
        controlledRepo.saveAll(entries);
    }

    @Override
    @Transactional
    public void markBillEntriesVoided(Long billId) {
        UUID tenantId = SecurityUtils.currentTenantId();
        List<ControlledDrugEntry> entries = controlledRepo.findByTenantIdAndBillId(tenantId, billId);
        if (entries.isEmpty()) {
            return;
        }
        for (ControlledDrugEntry entry : entries) {
            entry.setStatus("VOIDED");
        }
        controlledRepo.saveAll(entries);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ComplianceDtos.ControlledDrugEntryDto> searchControlledRegister(
            @Nullable String q,
            @Nullable DrugSchedule schedule,
            @Nullable String status
    ) {
        UUID tenantId = SecurityUtils.currentTenantId();
        String query = q != null ? q.trim() : "";
        String normStatus = status != null ? status.trim().toUpperCase() : "";
        return controlledRepo.searchRegister(tenantId, query, schedule, normStatus)
                .stream()
                .map(this::toControlledDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public String exportControlledRegisterCsv(
            @Nullable String q,
            @Nullable DrugSchedule schedule,
            @Nullable String status
    ) {
        List<ComplianceDtos.ControlledDrugEntryDto> rows = searchControlledRegister(q, schedule, status);
        StringBuilder sb = new StringBuilder();
        sb.append("ID,DispensedAt,InvoiceNumber,BrandName,GenericSalt,Schedule,BatchNumber,ExpiryDate,QtyBaseUnits,UnitsDisplay,PatientName,Age,Gender,Phone,Address,PrescriberName,PrescriberRegNo,DispensedBy,Terminal,Status\n");
        for (ComplianceDtos.ControlledDrugEntryDto r : rows) {
            sb.append(r.id()).append(',')
                    .append(csv(r.dispensedAt().toString())).append(',')
                    .append(csv(r.invoiceNumber())).append(',')
                    .append(csv(r.brandName())).append(',')
                    .append(csv(r.genericSalt())).append(',')
                    .append(csv(r.drugSchedule().name())).append(',')
                    .append(csv(r.batchNumber())).append(',')
                    .append(csv(r.expiryDate().toString())).append(',')
                    .append(r.quantityDispensedBaseUnits()).append(',')
                    .append(csv(r.unitsDisplay())).append(',')
                    .append(csv(r.patientName())).append(',')
                    .append(r.patientAge()).append(',')
                    .append(csv(r.patientGender())).append(',')
                    .append(csv(r.patientPhone())).append(',')
                    .append(csv(r.patientAddress())).append(',')
                    .append(csv(r.prescriberName())).append(',')
                    .append(csv(r.prescriberRegNo())).append(',')
                    .append(csv(r.dispensedBy())).append(',')
                    .append(csv(r.terminalCode())).append(',')
                    .append(csv(r.status())).append('\n');
        }
        return sb.toString();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ComplianceDtos.AuditLogDto> listAuditLogs(
            AuditLogEvent.@Nullable AuditActionType actionType,
            @Nullable String q
    ) {
        UUID tenantId = SecurityUtils.currentTenantId();
        String query = q != null ? q.trim() : "";
        return auditLogRepo.searchLogs(tenantId, actionType, query).stream()
                .limit(200)
                .map(this::toAuditDto)
                .toList();
    }

    @EventListener
    public void onAuditLogEvent(AuditLogEvent event) {
        AuditLog log = new AuditLog();
        log.setTenantId(event.tenantId());
        log.setActionType(event.actionType());
        log.setEntityType(event.entityType());
        log.setEntityId(event.entityId());
        log.setActorUsername(event.actorUsername());
        log.setTerminalCode(event.terminalCode());
        log.setSummary(event.summary());
        log.setBeforeState(serializeJson(event.beforeState()));
        log.setAfterState(serializeJson(event.afterState()));
        log.setCreatedAt(Instant.now());
        auditLogRepo.save(log);
    }

    private @Nullable String serializeJson(@Nullable Object state) {
        if (state == null) {
            return null;
        }
        if (state instanceof String s) {
            return s;
        }
        return objectMapper.writeValueAsString(state);
    }

    private @Nullable Object deserializeJson(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(raw, Object.class);
        } catch (Exception ex) {
            return raw;
        }
    }

    private ComplianceDtos.ControlledDrugEntryDto toControlledDto(ControlledDrugEntry c) {
        return new ComplianceDtos.ControlledDrugEntryDto(
                Objects.requireNonNull(c.getId()),
                c.getBillId(),
                c.getReturnId(),
                c.getInvoiceNumber(),
                c.getItemId(),
                c.getBrandName(),
                c.getGenericSalt(),
                c.getDrugSchedule(),
                c.getBatchNumber(),
                c.getExpiryDate(),
                c.getQuantityDispensedBaseUnits(),
                c.getUnitsDisplay(),
                c.getPatientName(),
                c.getPatientAge(),
                c.getPatientGender(),
                c.getPatientPhone(),
                c.getPatientAddress(),
                c.getPrescriberName(),
                c.getPrescriberRegNo(),
                c.getDispensedBy(),
                c.getTerminalCode(),
                c.getStatus(),
                c.getDispensedAt()
        );
    }

    private ComplianceDtos.AuditLogDto toAuditDto(AuditLog a) {
        return new ComplianceDtos.AuditLogDto(
                Objects.requireNonNull(a.getId()),
                a.getActionType(),
                a.getEntityType(),
                a.getEntityId(),
                a.getActorUsername(),
                a.getTerminalCode(),
                a.getSummary(),
                deserializeJson(a.getBeforeState()),
                deserializeJson(a.getAfterState()),
                a.getCreatedAt()
        );
    }

    private static boolean isBlank(@Nullable String value) {
        return value == null || value.isBlank();
    }

    private static String csv(String val) {
        String escaped = val.replace("\"", "\"\"");
        return "\"" + escaped + "\"";
    }
}
