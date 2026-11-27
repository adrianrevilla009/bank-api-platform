# ADR 0001 — Diseño primero con el contrato (contract-first)

- Estado: aceptada

## Contexto
Varios equipos consumen las APIs. Si el contrato se deduce del código, cambia sin que nadie lo decida y los consumidores se enteran en producción.

## Decisión
El contrato (OpenAPI para REST, Avro y AsyncAPI para eventos, protobuf para gRPC) se escribe primero, vive en `contracts/` y se revisa en un pull request. El código del servidor implementa la interfaz generada desde el contrato (`openapi-generator`, modo `interfaceOnly`).

## Consecuencias
- Si el código se aparta del contrato, no compila.
- El contrato es la unidad de revisión de arquitectura: se revisa 1 archivo de contrato, no 20 de código.
- Coste: hay que mantener la generación en el build y los equipos deben escribir el contrato antes de programar.
