package com.bank.payments.service;

/** Petición bien formada pero que incumple una regla de negocio: se traduce a 422 con un código estable. */
public class BusinessRuleException extends RuntimeException {
    private final String code;

    public BusinessRuleException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
