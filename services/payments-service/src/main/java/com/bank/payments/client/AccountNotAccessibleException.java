package com.bank.payments.client;

/** La cuenta no existe o no pertenece al usuario (accounts-service responde 404 en ambos casos). */
public class AccountNotAccessibleException extends RuntimeException {
    public AccountNotAccessibleException() {
        super("Cuenta de origen no válida");
    }
}
