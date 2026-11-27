package com.bank.accounts.service;

public class InvalidCursorException extends RuntimeException {
    public InvalidCursorException() {
        super("Cursor no válido");
    }
}
