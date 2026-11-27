package com.raysi.pharmaflow.compliance.model;

import com.raysi.pharmaflow.catalog.model.DrugSchedule;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "controlled_drug_entries")
public class ControlledDrugEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @Column(name = "bill_id")
    private @Nullable Long billId;

    @Column(name = "return_id")
    private @Nullable Long returnId;

    @Column(name = "invoice_number", nullable = false, length = 48)
    private String invoiceNumber = "";

    @Column(name = "item_id", nullable = false)
    private Long itemId = 0L;

    @Column(name = "brand_name", nullable = false, length = 160)
    private String brandName = "";

    @Column(name = "generic_salt", nullable = false, length = 200)
    private String genericSalt = "";

    @Enumerated(EnumType.STRING)
    @Column(name = "drug_schedule", nullable = false, length = 32)
    private DrugSchedule drugSchedule = DrugSchedule.CONTROLLED_PSYCHOTROPIC;

    @Column(name = "batch_number", nullable = false, length = 64)
    private String batchNumber = "";

    @Column(name = "expiry_date", nullable = false)
    private LocalDate expiryDate = LocalDate.now();

    @Column(name = "quantity_dispensed_base_units", nullable = false)
    private long quantityDispensedBaseUnits;

    @Column(name = "units_display", nullable = false, length = 64)
    private String unitsDisplay = "";

    @Column(name = "patient_name", nullable = false, length = 160)
    private String patientName = "";

    @Column(name = "patient_age", nullable = false)
    private int patientAge;

    @Column(name = "patient_gender", nullable = false, length = 24)
    private String patientGender = "";

    @Column(name = "patient_phone", nullable = false, length = 40)
    private String patientPhone = "";

    @Column(name = "patient_address", nullable = false, length = 300)
    private String patientAddress = "";

    @Column(name = "prescriber_name", nullable = false, length = 160)
    private String prescriberName = "";

    @Column(name = "prescriber_reg_no", nullable = false, length = 80)
    private String prescriberRegNo = "";

    @Column(name = "dispensed_by", nullable = false, length = 64)
    private String dispensedBy = "";

    @Column(name = "terminal_code", nullable = false, length = 40)
    private String terminalCode = "";

    @Column(name = "status", nullable = false, length = 20)
    private String status = "DISPENSED";

    @Column(name = "dispensed_at", nullable = false)
    private Instant dispensedAt = Instant.now();

    public ControlledDrugEntry() {}

    public @Nullable Long getId() { return id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public @Nullable Long getBillId() { return billId; }
    public void setBillId(@Nullable Long billId) { this.billId = billId; }
    public @Nullable Long getReturnId() { return returnId; }
    public void setReturnId(@Nullable Long returnId) { this.returnId = returnId; }
    public String getInvoiceNumber() { return invoiceNumber; }
    public void setInvoiceNumber(String invoiceNumber) { this.invoiceNumber = invoiceNumber; }
    public Long getItemId() { return itemId; }
    public void setItemId(Long itemId) { this.itemId = itemId; }
    public String getBrandName() { return brandName; }
    public void setBrandName(String brandName) { this.brandName = brandName; }
    public String getGenericSalt() { return genericSalt; }
    public void setGenericSalt(String genericSalt) { this.genericSalt = genericSalt; }
    public DrugSchedule getDrugSchedule() { return drugSchedule; }
    public void setDrugSchedule(DrugSchedule drugSchedule) { this.drugSchedule = drugSchedule; }
    public String getBatchNumber() { return batchNumber; }
    public void setBatchNumber(String batchNumber) { this.batchNumber = batchNumber; }
    public LocalDate getExpiryDate() { return expiryDate; }
    public void setExpiryDate(LocalDate expiryDate) { this.expiryDate = expiryDate; }
    public long getQuantityDispensedBaseUnits() { return quantityDispensedBaseUnits; }
    public void setQuantityDispensedBaseUnits(long quantityDispensedBaseUnits) { this.quantityDispensedBaseUnits = quantityDispensedBaseUnits; }
    public String getUnitsDisplay() { return unitsDisplay; }
    public void setUnitsDisplay(String unitsDisplay) { this.unitsDisplay = unitsDisplay; }
    public String getPatientName() { return patientName; }
    public void setPatientName(String patientName) { this.patientName = patientName; }
    public int getPatientAge() { return patientAge; }
    public void setPatientAge(int patientAge) { this.patientAge = patientAge; }
    public String getPatientGender() { return patientGender; }
    public void setPatientGender(String patientGender) { this.patientGender = patientGender; }
    public String getPatientPhone() { return patientPhone; }
    public void setPatientPhone(String patientPhone) { this.patientPhone = patientPhone; }
    public String getPatientAddress() { return patientAddress; }
    public void setPatientAddress(String patientAddress) { this.patientAddress = patientAddress; }
    public String getPrescriberName() { return prescriberName; }
    public void setPrescriberName(String prescriberName) { this.prescriberName = prescriberName; }
    public String getPrescriberRegNo() { return prescriberRegNo; }
    public void setPrescriberRegNo(String prescriberRegNo) { this.prescriberRegNo = prescriberRegNo; }
    public String getDispensedBy() { return dispensedBy; }
    public void setDispensedBy(String dispensedBy) { this.dispensedBy = dispensedBy; }
    public String getTerminalCode() { return terminalCode; }
    public void setTerminalCode(String terminalCode) { this.terminalCode = terminalCode; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Instant getDispensedAt() { return dispensedAt; }
    public void setDispensedAt(Instant dispensedAt) { this.dispensedAt = dispensedAt; }
}
