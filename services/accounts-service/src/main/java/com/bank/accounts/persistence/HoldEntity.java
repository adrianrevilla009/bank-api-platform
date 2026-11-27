package com.bank.accounts.persistence;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "hold")
public class HoldEntity {
    public enum Status { ACTIVE, RELEASED, CAPTURED }

    @Id
    private UUID id;
    @Column(name = "account_id", nullable = false)
    private UUID accountId;
    @Column(nullable = false)
    private BigDecimal amount;
    private String reference;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;
    @Column(name = "idempotency_key", nullable = false, unique = true)
    private UUID idempotencyKey;
    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    protected HoldEntity() {
    }

    public HoldEntity(UUID accountId, BigDecimal amount, String reference, UUID idempotencyKey) {
        this.id = UUID.randomUUID();
        this.accountId = accountId;
        this.amount = amount;
        this.reference = reference;
        this.status = Status.ACTIVE;
        this.idempotencyKey = idempotencyKey;
        this.createdAt = OffsetDateTime.now();
    }

    public UUID getId() { return id; }
    public UUID getAccountId() { return accountId; }
    public BigDecimal getAmount() { return amount; }
    public String getReference() { return reference; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
}
