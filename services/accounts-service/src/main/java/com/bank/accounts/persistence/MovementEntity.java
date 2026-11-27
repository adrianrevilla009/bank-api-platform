package com.bank.accounts.persistence;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "movement")
public class MovementEntity {
    @Id
    private UUID id;
    @Column(name = "account_id", nullable = false)
    private UUID accountId;
    @Column(name = "booked_at", nullable = false)
    private OffsetDateTime bookedAt;
    @Column(nullable = false)
    private BigDecimal amount;
    @Column(nullable = false)
    private String direction;
    private String description;

    protected MovementEntity() {
    }

    public MovementEntity(UUID accountId, BigDecimal amount, String direction, String description) {
        this.id = UUID.randomUUID();
        this.accountId = accountId;
        this.bookedAt = OffsetDateTime.now();
        this.amount = amount;
        this.direction = direction;
        this.description = description;
    }

    public UUID getId() { return id; }
    public OffsetDateTime getBookedAt() { return bookedAt; }
    public BigDecimal getAmount() { return amount; }
    public String getDirection() { return direction; }
    public String getDescription() { return description; }
}
