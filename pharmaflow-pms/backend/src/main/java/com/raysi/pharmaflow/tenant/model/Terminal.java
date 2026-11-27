package com.raysi.pharmaflow.tenant.model;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "terminals")
public class Terminal {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId = UUID.randomUUID();

    @Column(name = "code", nullable = false, length = 40)
    private String code = "";

    @Column(name = "name", nullable = false, length = 100)
    private String name = "";

    @Enumerated(EnumType.STRING)
    @Column(name = "terminal_type", nullable = false, length = 24)
    private TerminalType terminalType = TerminalType.HYBRID;

    @Convert(converter = PaperSize.NullableJpaConverter.class)
    @Column(name = "receipt_paper_size", length = 20)
    private @Nullable PaperSize receiptPaperSize;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "last_seen_at", nullable = false)
    private Instant lastSeenAt = Instant.now();

    public Terminal() {}

    public Terminal(UUID tenantId, String code, String name, TerminalType terminalType) {
        this(tenantId, code, name, terminalType, null);
    }

    public Terminal(
            UUID tenantId,
            String code,
            String name,
            TerminalType terminalType,
            @Nullable PaperSize receiptPaperSize
    ) {
        this.tenantId = tenantId;
        this.code = code;
        this.name = name;
        this.terminalType = terminalType;
        this.receiptPaperSize = receiptPaperSize;
        this.active = true;
        this.lastSeenAt = Instant.now();
    }

    public @Nullable Long getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public void setTenantId(UUID tenantId) { this.tenantId = tenantId; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public TerminalType getTerminalType() { return terminalType; }
    public void setTerminalType(TerminalType terminalType) { this.terminalType = terminalType; }
    public @Nullable PaperSize getReceiptPaperSize() { return receiptPaperSize; }
    public void setReceiptPaperSize(@Nullable PaperSize receiptPaperSize) { this.receiptPaperSize = receiptPaperSize; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Instant getLastSeenAt() { return lastSeenAt; }
    public void setLastSeenAt(Instant lastSeenAt) { this.lastSeenAt = lastSeenAt; }
}
