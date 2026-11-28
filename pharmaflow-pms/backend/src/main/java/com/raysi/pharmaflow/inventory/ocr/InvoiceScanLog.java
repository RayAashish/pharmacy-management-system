package com.raysi.pharmaflow.inventory.ocr;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "invoice_scan_logs")
public class InvoiceScanLog {

    public enum ExtractionEngine {
        PDFBOX_DIGITAL,
        GEMINI_2_5_FLASH
    }

    public enum ScanStatus {
        PARSED_PENDING_REVIEW,
        COMMITTED_TO_PURCHASE,
        FAILED
    }

    @Id
    @Column(name = "id", nullable = false)
    private UUID id = UUID.randomUUID();

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @Column(name = "uploaded_by_user_id")
    private @Nullable Long uploadedByUserId;

    @Column(name = "uploaded_by_username", nullable = false, length = 64)
    private String uploadedByUsername = "";

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName = "";

    @Enumerated(EnumType.STRING)
    @Column(name = "extraction_engine", nullable = false, length = 32)
    private ExtractionEngine extractionEngine = ExtractionEngine.PDFBOX_DIGITAL;

    @Column(name = "items_detected", nullable = false)
    private int itemsDetected = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private ScanStatus status = ScanStatus.PARSED_PENDING_REVIEW;

    @Column(name = "committed_purchase_id")
    private @Nullable Long committedPurchaseId;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private @Nullable String errorMessage;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public InvoiceScanLog() {}

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public @Nullable Long getUploadedByUserId() { return uploadedByUserId; }
    public void setUploadedByUserId(@Nullable Long uploadedByUserId) { this.uploadedByUserId = uploadedByUserId; }
    public String getUploadedByUsername() { return uploadedByUsername; }
    public void setUploadedByUsername(String uploadedByUsername) { this.uploadedByUsername = uploadedByUsername; }
    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }
    public ExtractionEngine getExtractionEngine() { return extractionEngine; }
    public void setExtractionEngine(ExtractionEngine extractionEngine) { this.extractionEngine = extractionEngine; }
    public int getItemsDetected() { return itemsDetected; }
    public void setItemsDetected(int itemsDetected) { this.itemsDetected = itemsDetected; }
    public ScanStatus getStatus() { return status; }
    public void setStatus(ScanStatus status) { this.status = status; }
    public @Nullable Long getCommittedPurchaseId() { return committedPurchaseId; }
    public void setCommittedPurchaseId(@Nullable Long committedPurchaseId) { this.committedPurchaseId = committedPurchaseId; }
    public @Nullable String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(@Nullable String errorMessage) { this.errorMessage = errorMessage; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
