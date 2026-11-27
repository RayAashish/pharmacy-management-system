package com.raysi.pharmaflow.tenant.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "tenants")
public class Tenant {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_slug", nullable = false, unique = true, length = 80)
    private String tenantSlug = "";

    @Column(name = "pharmacy_name", nullable = false, length = 160)
    private String pharmacyName = "";

    @Column(name = "legal_entity_name", nullable = false, length = 200)
    private String legalEntityName = "";

    @Column(name = "drug_license_no", nullable = false, length = 100)
    private String drugLicenseNo = "";

    @Column(name = "tax_id", nullable = false, length = 100)
    private String taxId = "";

    @Column(name = "address", nullable = false)
    private String address = "";

    @Column(name = "phone", nullable = false, length = 40)
    private String phone = "";

    @Column(name = "email", nullable = false, unique = true, length = 160)
    private String email = "";

    @Column(name = "subscription_tier", nullable = false, length = 30)
    private String subscriptionTier = "TRIAL";

    @Column(name = "status", nullable = false, length = 20)
    private String status = "ACTIVE";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Tenant() {}

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getTenantSlug() { return tenantSlug; }
    public void setTenantSlug(String tenantSlug) { this.tenantSlug = tenantSlug; }
    public String getPharmacyName() { return pharmacyName; }
    public void setPharmacyName(String pharmacyName) { this.pharmacyName = pharmacyName; }
    public String getLegalEntityName() { return legalEntityName; }
    public void setLegalEntityName(String legalEntityName) { this.legalEntityName = legalEntityName; }
    public String getDrugLicenseNo() { return drugLicenseNo; }
    public void setDrugLicenseNo(String drugLicenseNo) { this.drugLicenseNo = drugLicenseNo; }
    public String getTaxId() { return taxId; }
    public void setTaxId(String taxId) { this.taxId = taxId; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getSubscriptionTier() { return subscriptionTier; }
    public void setSubscriptionTier(String subscriptionTier) { this.subscriptionTier = subscriptionTier; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
