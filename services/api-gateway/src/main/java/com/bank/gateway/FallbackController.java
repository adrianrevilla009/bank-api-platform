package com.bank.gateway;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Respuesta de último recurso cuando el circuito hacia un servicio está abierto: 503 con formato Problem Details. */
@RestController
public class FallbackController {

    @RequestMapping("/fallback")
    ResponseEntity<Map<String, Object>> fallback() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header("Retry-After", "5")
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(Map.of("type", "https://api.bank.example/problems/dependency-unavailable",
                        "title", "Servicio no disponible", "status", 503, "code", "DEPENDENCY_UNAVAILABLE",
                        "detail", "El servicio solicitado no responde. Inténtalo de nuevo en unos segundos."));
    }
}
