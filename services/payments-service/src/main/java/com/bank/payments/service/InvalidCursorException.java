package com.bank.payments.service;

public class InvalidCursorException extends RuntimeException {
    public InvalidCursorException() {
        super("Cursor no válido");
    }
}
