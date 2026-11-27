package com.bank.accounts.service;

public class InsufficientFundsException extends RuntimeException {
    public InsufficientFundsException() {
        super("Saldo disponible insuficiente");
    }
}
