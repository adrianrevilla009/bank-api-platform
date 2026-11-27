package com.bank.accounts.service;

public class AccountNotFoundException extends RuntimeException {
    public AccountNotFoundException() {
        super("Cuenta no encontrada");
    }
}
