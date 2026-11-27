package com.bank.payments.service;

public class IdempotencyConflictException extends RuntimeException {
    public IdempotencyConflictException() {
        super("La Idempotency-Key ya se usó con una petición distinta");
    }
}
