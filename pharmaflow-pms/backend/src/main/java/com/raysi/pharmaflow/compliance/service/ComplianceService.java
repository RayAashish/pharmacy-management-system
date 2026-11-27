package com.raysi.pharmaflow.compliance.service;

import com.raysi.pharmaflow.compliance.dto.ComplianceDtos;

import com.raysi.pharmaflow.catalog.model.DrugSchedule;
import com.raysi.pharmaflow.common.event.AuditLogEvent;
import org.jspecify.annotations.Nullable;

import java.util.List;

public interface ComplianceService {

    void validateControlledDetailsIfRequired(
            boolean hasControlledItems,
            ComplianceDtos.@Nullable ControlledPatientDetails patientDetails
    );

    void recordControlledDispenses(List<ComplianceDtos.RecordControlledDispenseCommand> commands);

    void recordControlledReturns(List<ComplianceDtos.RecordControlledReturnCommand> commands);

    void markBillEntriesVoided(Long billId);

    List<ComplianceDtos.ControlledDrugEntryDto> searchControlledRegister(
            @Nullable String q,
            @Nullable DrugSchedule schedule,
            @Nullable String status
    );

    String exportControlledRegisterCsv(
            @Nullable String q,
            @Nullable DrugSchedule schedule,
            @Nullable String status
    );

    List<ComplianceDtos.AuditLogDto> listAuditLogs(
            AuditLogEvent.@Nullable AuditActionType actionType,
            @Nullable String q
    );
}
