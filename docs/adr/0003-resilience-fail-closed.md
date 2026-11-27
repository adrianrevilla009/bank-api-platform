# ADR 0003 — Resiliencia: plazos, reintentos acotados, circuit breaker y fallar cerrado

- Estado: aceptada

## Decisión
- Toda llamada saliente tiene plazo (gRPC 500 ms, REST 2 s).
- Reintentos máximo 3 con espera exponencial, solo en operaciones idempotentes.
- Circuit breaker y bulkhead por dependencia (Resilience4j), complementados por detección de anómalos en Istio.
- **Fallar cerrado en antifraude:** si no se puede consultar, el pago no se ejecuta (503 + `Retry-After`) en lugar de ejecutarse sin control.

## Consecuencias
- Disponibilidad del pago acotada por la del antifraude. Se acepta: ejecutar sin control es peor que rechazar y reintentar.
- Los errores de negocio (fondos insuficientes, cuenta no válida) no cuentan como fallo del servicio ni se reintentan.
