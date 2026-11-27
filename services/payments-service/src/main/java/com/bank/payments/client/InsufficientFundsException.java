package com.bank.payments.client;

public class InsufficientFundsException extends RuntimeException {
    public InsufficientFundsException() {
        super("Fondos insuficientes");
    }
}
