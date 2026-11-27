package com.bank.common.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Se registra sola en cada servicio que incluya esta librería (ver META-INF/spring). */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class BankWebAutoConfiguration {

    @Bean
    CorrelationIdFilter correlationIdFilter() {
        return new CorrelationIdFilter();
    }

    @Bean
    ProblemSecurityHandlers problemSecurityHandlers(ObjectMapper mapper) {
        return new ProblemSecurityHandlers(mapper);
    }

    @Bean
    ValidationProblemAdvice validationProblemAdvice() {
        return new ValidationProblemAdvice();
    }

    /** Traduce los errores de validación de entrada a problemas 400 con la lista de campos erróneos. */
    @RestControllerAdvice
    public static class ValidationProblemAdvice {

        @ExceptionHandler(MethodArgumentNotValidException.class)
        public ResponseEntity<ProblemDetail> onBody(MethodArgumentNotValidException ex) {
            List<java.util.Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
                    .map(e -> java.util.Map.of("field", e.getField(),
                            "message", String.valueOf(e.getDefaultMessage())))
                    .toList();
            return validation("La petición contiene campos no válidos.", errors);
        }

        @ExceptionHandler(ConstraintViolationException.class)
        public ResponseEntity<ProblemDetail> onParameters(ConstraintViolationException ex) {
            List<java.util.Map<String, String>> errors = ex.getConstraintViolations().stream()
                    .map(v -> java.util.Map.of("field", v.getPropertyPath().toString(), "message", v.getMessage()))
                    .toList();
            return validation("Los parámetros de la petición no son válidos.", errors);
        }

        @ExceptionHandler(HandlerMethodValidationException.class)
        public ResponseEntity<ProblemDetail> onMethodValidation(HandlerMethodValidationException ex) {
            return validation("Los parámetros de la petición no son válidos.", List.of());
        }

        @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
                MissingRequestHeaderException.class})
        public ResponseEntity<ProblemDetail> onMalformed(Exception ex) {
            return validation("La petición está mal formada o falta una cabecera obligatoria.", List.of());
        }

        private ResponseEntity<ProblemDetail> validation(String detail, List<java.util.Map<String, String>> errors) {
            ProblemDetail problem = Problems.of(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Petición no válida", detail);
            if (!errors.isEmpty()) {
                problem.setProperty("errors", errors);
            }
            return ResponseEntity.badRequest().contentType(MediaType.APPLICATION_PROBLEM_JSON).body(problem);
        }
    }
}
