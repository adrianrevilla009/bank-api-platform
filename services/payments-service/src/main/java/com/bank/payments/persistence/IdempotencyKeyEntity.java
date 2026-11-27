package com.bank.payments.persistence;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "idempotency_key")
public class IdempotencyKeyEntity {
    @Id
    @Column(name = "key")
    private UUID key;
    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;
    @Column(name = "request_hash", nullable = false)
    private String requestHash;
    @Column(name = "payment_id", nullable = false)
    private UUID paymentId;
    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();

    protected IdempotencyKeyEntity() {
    }

    public IdempotencyKeyEntity(UUID key, UUID ownerId, String requestHash, UUID paymentId) {
        this.key = key;
        this.ownerId = ownerId;
        this.requestHash = requestHash;
        this.paymentId = paymentId;
    }

    public UUID getOwnerId() { return ownerId; }
    public String getRequestHash() { return requestHash; }
    public UUID getPaymentId() { return paymentId; }
}
