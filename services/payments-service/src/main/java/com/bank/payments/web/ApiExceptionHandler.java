package com.bank.payments.web;

import com.bank.common.web.Problems;
import com.bank.payments.client.DownstreamUnavailableException;
import com.bank.payments.service.BusinessRuleException;
import com.bank.payments.service.IdempotencyConflictException;
import com.bank.payments.service.InvalidCursorException;
import com.bank.payments.service.PaymentNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(PaymentNotFoundException.class)
    ResponseEntity<ProblemDetail> notFound(PaymentNotFoundException e) {
        return Problems.response(HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND", "Recurso no encontrado",
                "El pago no existe.");
    }

    @ExceptionHandler(IdempotencyConflictException.class)
    ResponseEntity<ProblemDetail> conflict(IdempotencyConflictException e) {
        return Problems.response(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED", "Conflicto de idempotencia",
                e.getMessage());
    }

    @ExceptionHandler(BusinessRuleException.class)
    ResponseEntity<ProblemDetail> business(BusinessRuleException e) {
        return Problems.response(HttpStatus.UNPROCESSABLE_ENTITY, e.code(), "Regla de negocio incumplida",
                e.getMessage());
    }

    @ExceptionHandler(InvalidCursorException.class)
    ResponseEntity<ProblemDetail> cursor(InvalidCursorException e) {
        return Problems.response(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Petición no válida",
                "El cursor de paginación no es válido.");
    }

    /** Un servicio del que dependemos no responde: 503 con Retry-After para que el cliente reintente más tarde. */
    @ExceptionHandler(DownstreamUnavailableException.class)
    ResponseEntity<ProblemDetail> unavailable(DownstreamUnavailableException e) {
        ProblemDetail problem = Problems.of(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE",
                "Servicio no disponible", "No se puede procesar el pago ahora mismo. Inténtalo de nuevo en unos segundos.");
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).header("Retry-After", "5")
                .contentType(MediaType.APPLICATION_PROBLEM_JSON).body(problem);
    }
}
