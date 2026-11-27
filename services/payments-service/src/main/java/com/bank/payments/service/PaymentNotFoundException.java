package com.bank.payments.service;

public class PaymentNotFoundException extends RuntimeException {
    public PaymentNotFoundException() {
        super("Pago no encontrado");
    }
}
