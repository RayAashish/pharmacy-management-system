package com.raysi.pharmaflow.inventory.model;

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
@Table(name = "suppliers")
public class Supplier {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @TenantId
    @Column(name = "tenant_id", nullable = false)
    private @Nullable UUID tenantId;

    @Column(name = "name", nullable = false, unique = true, length = 160)
    private String name = "";

    @Column(name = "contact_person", nullable = false, length = 120)
    private String contactPerson = "";

    @Column(name = "phone", nullable = false, length = 60)
    private String phone = "";

    @Column(name = "tax_id", nullable = false, length = 80)
    private String taxId = "";

    @Column(name = "address", nullable = false, length = 250)
    private String address = "";

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "payable_balance", nullable = false, precision = 14, scale = 2)
    private BigDecimal payableBalance = BigDecimal.ZERO;

    @Column(name = "default_credit_days", nullable = false)
    private int defaultCreditDays = 30;

    @Column(name = "gst_vat_number", length = 60)
    private @Nullable String gstVatNumber;

    @Column(name = "bank_or_upi_details", length = 255)
    private @Nullable String bankOrUpiDetails;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Supplier() {}

    public @Nullable Long getId() { return id; }
    public @Nullable UUID getTenantId() { return tenantId; }
    public void setTenantId(@Nullable UUID tenantId) { this.tenantId = tenantId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getContactPerson() { return contactPerson; }
    public void setContactPerson(String contactPerson) { this.contactPerson = contactPerson; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getTaxId() { return taxId; }
    public void setTaxId(String taxId) { this.taxId = taxId; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public BigDecimal getPayableBalance() { return payableBalance; }
    public void setPayableBalance(BigDecimal payableBalance) { this.payableBalance = payableBalance; }
    public int getDefaultCreditDays() { return defaultCreditDays; }
    public void setDefaultCreditDays(int defaultCreditDays) { this.defaultCreditDays = defaultCreditDays; }
    public @Nullable String getGstVatNumber() { return gstVatNumber; }
    public void setGstVatNumber(@Nullable String gstVatNumber) { this.gstVatNumber = gstVatNumber; }
    public @Nullable String getBankOrUpiDetails() { return bankOrUpiDetails; }
    public void setBankOrUpiDetails(@Nullable String bankOrUpiDetails) { this.bankOrUpiDetails = bankOrUpiDetails; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
