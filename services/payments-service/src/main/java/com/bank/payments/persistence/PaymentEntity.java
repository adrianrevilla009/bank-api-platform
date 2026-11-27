package com.bank.payments.persistence;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "payment")
public class PaymentEntity {
    public enum Status { EXECUTED, REJECTED }

    @Id
    private UUID id;
    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;
    @Column(name = "debtor_account_id", nullable = false)
    private UUID debtorAccountId;
    @Column(name = "creditor_iban", nullable = false)
    private String creditorIban;
    @Column(nullable = false)
    private BigDecimal amount;
    @Column(nullable = false)
    private String currency;
    private String reference;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;
    @Column(name = "rejection_code")
    private String rejectionCode;
    @Column(name = "hold_id")
    private UUID holdId;
    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    protected PaymentEntity() {
    }

    public PaymentEntity(UUID id, UUID ownerId, UUID debtorAccountId, String creditorIban, BigDecimal amount,
                         String currency, String reference) {
        this.id = id;
        this.ownerId = ownerId;
        this.debtorAccountId = debtorAccountId;
        this.creditorIban = creditorIban;
        this.amount = amount;
        this.currency = currency;
        this.reference = reference;
        this.createdAt = OffsetDateTime.now();
    }

    public void execute(UUID holdId) {
        this.status = Status.EXECUTED;
        this.holdId = holdId;
    }

    public void reject(String code) {
        this.status = Status.REJECTED;
        this.rejectionCode = code;
    }

    public UUID getId() { return id; }
    public UUID getOwnerId() { return ownerId; }
    public UUID getDebtorAccountId() { return debtorAccountId; }
    public String getCreditorIban() { return creditorIban; }
    public BigDecimal getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public String getReference() { return reference; }
    public Status getStatus() { return status; }
    public String getRejectionCode() { return rejectionCode; }
    public UUID getHoldId() { return holdId; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
