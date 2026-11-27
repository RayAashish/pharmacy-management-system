package com.raysi.pharmaflow.compliance.dto;

import com.raysi.pharmaflow.catalog.model.DrugSchedule;
import com.raysi.pharmaflow.common.event.AuditLogEvent;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.LocalDate;

public final class ComplianceDtos {

    private ComplianceDtos() {}

    public record ControlledPatientDetails(
            @NotBlank @Size(max = 160) String patientName,
            @Min(1) @Max(150) int patientAge,
            @NotBlank @Size(max = 24) String patientGender,
            @NotBlank @Size(max = 40) String patientPhone,
            @NotBlank @Size(max = 300) String patientAddress,
            @NotBlank @Size(max = 160) String prescriberName,
            @NotBlank @Size(max = 80) String prescriberRegNo
    ) {}

    public record RecordControlledDispenseCommand(
            Long billId,
            String invoiceNumber,
            Long itemId,
            String brandName,
            String genericSalt,
            DrugSchedule drugSchedule,
            String batchNumber,
            LocalDate expiryDate,
            long quantityDispensedBaseUnits,
            String unitsDisplay,
            ControlledPatientDetails patientDetails,
            String dispensedBy,
            String terminalCode
    ) {}

    public record RecordControlledReturnCommand(
            @Nullable Long billId,
            Long returnId,
            String returnNumber,
            Long itemId,
            String brandName,
            String genericSalt,
            DrugSchedule drugSchedule,
            String batchNumber,
            LocalDate expiryDate,
            long quantityReturnedBaseUnits,
            String unitsDisplay,
            String patientName,
            String patientPhone,
            String processedBy,
            String supervisorApprovedBy,
            String terminalCode
    ) {}

    public record ControlledDrugEntryDto(
            Long id,
            @Nullable Long billId,
            @Nullable Long returnId,
            String invoiceNumber,
            Long itemId,
            String brandName,
            String genericSalt,
            DrugSchedule drugSchedule,
            String batchNumber,
            LocalDate expiryDate,
            long quantityDispensedBaseUnits,
            String unitsDisplay,
            String patientName,
            int patientAge,
            String patientGender,
            String patientPhone,
            String patientAddress,
            String prescriberName,
            String prescriberRegNo,
            String dispensedBy,
            String terminalCode,
            String status,
            Instant dispensedAt
    ) {}

    public record AuditLogDto(
            Long id,
            AuditLogEvent.AuditActionType actionType,
            String entityType,
            String entityId,
            String actorUsername,
            String terminalCode,
            String summary,
            @Nullable Object beforeState,
            @Nullable Object afterState,
            Instant createdAt
    ) {}
}
