package com.raysi.pharmaflow.customer.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "customers")
public class Customer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @Column(name = "name", nullable = false, length = 160)
    private String name = "";

    @Column(name = "phone", nullable = false, length = 40)
    private String phone = "";

    @Column(name = "phone_country_code", nullable = false, length = 16)
    private String phoneCountryCode = "+977";

    @Column(name = "id_document_type", length = 80)
    private @Nullable String idDocumentType;

    @Column(name = "id_document_number", length = 100)
    private @Nullable String idDocumentNumber;

    @Column(name = "client_mutation_id", length = 120)
    private @Nullable String clientMutationId;

    @Column(name = "address", nullable = false, length = 300)
    private String address = "";

    @Column(name = "credit_balance", nullable = false, precision = 12, scale = 2)
    private BigDecimal creditBalance = BigDecimal.ZERO;

    @Column(name = "credit_limit", nullable = false, precision = 12, scale = 2)
    private BigDecimal creditLimit = new BigDecimal("5000.00");

    @Column(name = "chronic_notes", nullable = false, columnDefinition = "TEXT")
    private String chronicNotes = "";

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "deleted_at")
    private @Nullable Instant deletedAt;

    @Column(name = "purge_after")
    private @Nullable Instant purgeAfter;

    @Column(name = "deleted_by_username", length = 100)
    private @Nullable String deletedByUsername;

    @Column(name = "deletion_reason", columnDefinition = "TEXT")
    private @Nullable String deletionReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public Customer() {}

    public @Nullable Long getId() { return id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getPhoneCountryCode() { return phoneCountryCode; }
    public void setPhoneCountryCode(String phoneCountryCode) { this.phoneCountryCode = phoneCountryCode; }
    public @Nullable String getIdDocumentType() { return idDocumentType; }
    public void setIdDocumentType(@Nullable String idDocumentType) { this.idDocumentType = idDocumentType; }
    public @Nullable String getIdDocumentNumber() { return idDocumentNumber; }
    public void setIdDocumentNumber(@Nullable String idDocumentNumber) { this.idDocumentNumber = idDocumentNumber; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public BigDecimal getCreditBalance() { return creditBalance; }
    public void setCreditBalance(BigDecimal creditBalance) { this.creditBalance = creditBalance; }
    public BigDecimal getCreditLimit() { return creditLimit; }
    public void setCreditLimit(BigDecimal creditLimit) { this.creditLimit = creditLimit; }
    public String getChronicNotes() { return chronicNotes; }
    public void setChronicNotes(String chronicNotes) { this.chronicNotes = chronicNotes; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public @Nullable Instant getDeletedAt() { return deletedAt; }
    public void setDeletedAt(@Nullable Instant deletedAt) { this.deletedAt = deletedAt; }
    public @Nullable Instant getPurgeAfter() { return purgeAfter; }
    public void setPurgeAfter(@Nullable Instant purgeAfter) { this.purgeAfter = purgeAfter; }
    public @Nullable String getDeletedByUsername() { return deletedByUsername; }
    public void setDeletedByUsername(@Nullable String deletedByUsername) { this.deletedByUsername = deletedByUsername; }
    public @Nullable String getDeletionReason() { return deletionReason; }
    public void setDeletionReason(@Nullable String deletionReason) { this.deletionReason = deletionReason; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public @Nullable String getClientMutationId() { return clientMutationId; }
    public void setClientMutationId(@Nullable String clientMutationId) { this.clientMutationId = clientMutationId; }
}
