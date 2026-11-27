package com.bank.accounts.web;

import com.bank.accounts.service.AccountNotFoundException;
import com.bank.accounts.service.InsufficientFundsException;
import com.bank.accounts.service.InvalidCursorException;
import com.bank.common.web.Problems;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(AccountNotFoundException.class)
    ResponseEntity<ProblemDetail> notFound(AccountNotFoundException e) {
        return Problems.response(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "Recurso no encontrado",
                "La cuenta o la retención no existe.");
    }

    @ExceptionHandler(InsufficientFundsException.class)
    ResponseEntity<ProblemDetail> insufficient(InsufficientFundsException e) {
        return Problems.response(HttpStatus.UNPROCESSABLE_ENTITY, "INSUFFICIENT_FUNDS", "Fondos insuficientes",
                "El saldo disponible no cubre la retención solicitada.");
    }

    @ExceptionHandler(InvalidCursorException.class)
    ResponseEntity<ProblemDetail> cursor(InvalidCursorException e) {
        return Problems.response(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Petición no válida",
                "El cursor de paginación no es válido.");
    }
}
