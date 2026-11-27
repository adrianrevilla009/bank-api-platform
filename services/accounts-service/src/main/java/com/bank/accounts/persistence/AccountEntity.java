package com.bank.accounts.persistence;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "account")
public class AccountEntity {
    @Id
    private UUID id;
    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;
    @Column(nullable = false)
    private String iban;
    @Column(nullable = false)
    private String status;
    @Column(nullable = false)
    private String currency;
    @Column(nullable = false)
    private BigDecimal balance;
    @Column(nullable = false)
    private BigDecimal held;
    /** Bloqueo optimista: dos retenciones simultáneas no pueden gastar el mismo saldo. */
    @Version
    private long version;

    protected AccountEntity() {
    }

    public UUID getId() { return id; }
    public UUID getOwnerId() { return ownerId; }
    public String getIban() { return iban; }
    public String getStatus() { return status; }
    public String getCurrency() { return currency; }
    public BigDecimal getBalance() { return balance; }
    public BigDecimal getHeld() { return held; }

    public BigDecimal available() {
        return balance.subtract(held);
    }

    public void hold(BigDecimal amount) { held = held.add(amount); }
    public void releaseHold(BigDecimal amount) { held = held.subtract(amount); }
    public void debit(BigDecimal amount) { balance = balance.subtract(amount); }
}
